#!/usr/bin/env python3
"""Measures every app in every variant. Run benchmark/build-jars.sh first.

Writes benchmark/results/results.json. Needs only Python 3 and a JDK.
"""
import json, os, platform, random, re, shutil, signal, subprocess, sys, time, urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
JARS = ROOT / "build/benchmark-jars"
WORK = ROOT / "build/benchmark-work"
OUT = ROOT / "benchmark/results/results.json"
APPS = ["shipment-manifestation", "order-processor", "event-file-exporter", "zip-operator-export", "omni-change-bruzer"]
SECURED = {"order-processor", "event-file-exporter"}
VARIANTS = ["none", "swagger", "apivision"]
PORT = 18200
BASE = f"http://localhost:{PORT}"
PASSWORD = "test-only-password-123"   # a throwaway password for these local runs
JVM = ["-Xmx512m", "-XX:+UseG1GC"]
STARTUP_RUNS, LOAD_RUNS = 7, 3
THREADS, WARMUP, MEASURE = 16, 10, 15
ENV = dict(os.environ, APP_PASSWORD=PASSWORD, COOKIE_SECURE="false")


def run(*cmd, **kw):
    return subprocess.run(cmd, check=True, capture_output=True, text=True, **kw).stdout


def probe(app):
    return {"order-processor": "/auth/csrf", "event-file-exporter": "/auth/csrf",
            "shipment-manifestation": "/api/shipments/1", "zip-operator-export": "/graphql?query=%7Bstats%7Barchives%7D%7D",
            "omni-change-bruzer": "/services/changes.wsdl"}[app]


class Server:
    def __init__(self, app, jar, java="java"):
        WORK.mkdir(parents=True, exist_ok=True)
        self.log = WORK / "server.log"
        self.app = app
        try:
            urllib.request.urlopen(BASE, timeout=1)
            sys.exit(f"Port {PORT} is already in use")
        except urllib.error.HTTPError:
            sys.exit(f"Port {PORT} is already in use")
        except OSError:
            pass
        started = time.monotonic()
        self.process = subprocess.Popen([java, *JVM, "-jar", str(jar), f"--server.port={PORT}"],
                                        stdout=self.log.open("w"), stderr=subprocess.STDOUT, env=ENV)
        # Zip only answers POST, so any HTTP status counts as "serving".
        while True:
            if self.process.poll() is not None or time.monotonic() - started > 60:
                sys.exit(f"{jar} did not start:\n{self.log.read_text()[-3000:]}")
            try:
                urllib.request.urlopen(BASE + probe(app), timeout=2).read()
                break
            except urllib.error.HTTPError:
                break
            except OSError:
                time.sleep(0.01)
        self.first_response = time.monotonic() - started
        self.spring = None
        for _ in range(100):
            found = re.search(r"Started \w+ in ([\d.]+) seconds", self.log.read_text())
            if found:
                self.spring = float(found.group(1))
                break
            time.sleep(0.02)

    def rss_mb(self):
        return int(run("ps", "-o", "rss=", "-p", str(self.process.pid)).strip()) / 1024

    def memory(self):
        """Resident size as it is, then heap, metaspace and classes after a full collection."""
        rss = self.rss_mb()
        pid = str(self.process.pid)
        run("jcmd", pid, "GC.run")
        time.sleep(1)
        heap = run("jcmd", pid, "GC.heap_info")
        used = int(re.search(r"heap\s+total.*?used (\d+)K", heap).group(1))
        meta = int(re.search(r"Metaspace\s+used (\d+)K", run("jcmd", pid, "VM.metaspace", "basic")).group(1))
        classes = run("jstat", "-class", pid).split("\n")[1].split()[0]
        return {"rss_mb": rss, "heap_used_mb": used / 1024, "metaspace_mb": meta / 1024, "classes": int(classes)}

    def stop(self):
        self.process.send_signal(signal.SIGTERM)
        try:
            self.process.wait(20)
        except subprocess.TimeoutExpired:
            self.process.kill()
            self.process.wait()


def session(app):
    """An opener that is logged in where the app needs it."""
    import http.cookiejar, urllib.parse
    opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))
    if app in SECURED:
        token = json.load(opener.open(BASE + "/auth/csrf"))
        form = urllib.parse.urlencode({"username": "admin", "password": PASSWORD}).encode()
        try:
            opener.open(urllib.request.Request(BASE + "/login", form, {token["header"]: token["token"]}))
        except urllib.error.HTTPError as error:
            if error.code != 404:   # a successful log in redirects to "/", which has no page
                raise
    return opener


def fetch(opener, path):
    started = time.monotonic()
    try:
        body = opener.open(BASE + path, timeout=20).read()
    except urllib.error.HTTPError as error:
        raise RuntimeError(f"{path}: HTTP {error.code}")
    return (time.monotonic() - started) * 1000, len(body)


def open_docs(app, variant):
    """What a first visit to the docs asks of the server: the page, its assets and the API description."""
    if variant == "none":
        return None
    opener = session(app)
    if variant == "swagger":
        paths = ["/swagger-ui/index.html", "/swagger-ui/swagger-ui.css", "/swagger-ui/index.css",
                 "/swagger-ui/swagger-ui-bundle.js", "/swagger-ui/swagger-ui-standalone-preset.js",
                 "/swagger-ui/swagger-initializer.js", "/v3/api-docs/swagger-config"]
    else:
        names = ["index.html", "apivision.css", "app.js", "auth.js", "body.js", "graphql.js", "soap.js",
                 "spec.js", "ui.js", "config.json"]
        paths = [f"/apivision/{n}" for n in names]
    paths.append("/v3/api-docs")
    total_ms, total_bytes, spec_ms = 0, 0, 0
    for path in paths:
        ms, size = fetch(opener, path)
        total_ms += ms
        total_bytes += size
        if path == "/v3/api-docs":
            spec_ms = ms
    return {"server_ms": total_ms, "bytes": total_bytes, "requests": len(paths), "first_spec_ms": spec_ms}


def load_run(app, variant):
    server = Server(app, JARS / f"{app}-{variant}.jar")
    try:
        time.sleep(5)
        idle = server.memory()
        docs = open_docs(app, variant)
        after_docs = server.memory()
        args = ["java", str(ROOT / "benchmark/LoadGen.java"), app, BASE, str(THREADS), str(WARMUP), str(MEASURE)]
        if app in SECURED:
            args.append(PASSWORD)
        client = subprocess.Popen(args, stdout=subprocess.PIPE, text=True)
        peak = 0
        while client.poll() is None:
            peak = max(peak, server.rss_mb())
            time.sleep(0.5)
        if client.returncode:
            sys.exit("load generator failed")
        load = json.loads(client.stdout.read())
        load["peak_rss_mb"] = peak
        return {"idle": idle, "docs": docs, "after_docs": after_docs, "load": load, "after_load": server.memory()}
    finally:
        server.stop()


def size_of(path):
    return sum(f.stat().st_size for f in Path(path).rglob("*") if f.is_file() and not f.is_symlink())


def footprint(app, variant):
    """Disk space: the jar, and the smallest runtime jlink can make for it (checked by booting on it)."""
    jar = JARS / f"{app}-{variant}.jar"
    where = WORK / f"{app}-{variant}"
    shutil.rmtree(where, ignore_errors=True)
    where.mkdir(parents=True)
    run("java", "-Djarmode=tools", "-jar", str(jar), "extract", "--destination", str(where / "app"))
    libs = list((where / "app/lib").glob("*.jar"))
    main = where / "app" / jar.name
    modules = run("jdeps", "--ignore-missing-deps", "--multi-release", "25", "--print-module-deps", "--recursive",
                  "--class-path", os.pathsep.join(map(str, libs)), str(main), *map(str, libs)).strip().split("\n")[-1]
    # Loaded by reflection, so jdeps cannot see them.
    modules = sorted(set(modules.split(",")) | {"java.naming", "java.management", "jdk.unsupported"})
    runtime = where / "jre"
    run("jlink", "--add-modules", ",".join(modules), "--strip-debug", "--no-man-pages", "--no-header-files",
        "--compress", "zip-6", "--output", str(runtime))
    server = Server(app, jar, str(runtime / "bin/java"))
    server.stop()
    return {"jar_mb": jar.stat().st_size / 1e6, "jre_mb": size_of(runtime) / 1e6, "modules": modules}


def main():
    results = {"machine": {"cpu": run("sysctl", "-n", "machdep.cpu.brand_string").strip(),
                           "cores": os.cpu_count(), "ram_gb": int(run("sysctl", "-n", "hw.memsize")) // 2**30,
                           "os": "macOS " + platform.mac_ver()[0],
                           "java": subprocess.run(["java", "-version"], capture_output=True, text=True).stderr.split("\n")[0]},
               "settings": {"jvm": " ".join(JVM), "startup_runs": STARTUP_RUNS, "load_runs": LOAD_RUNS,
                            "threads": THREADS, "warmup_s": WARMUP, "measure_s": MEASURE},
               "apps": {a: {v: {"startup": [], "runs": []} for v in VARIANTS} for a in APPS}}
    OUT.parent.mkdir(parents=True, exist_ok=True)
    save = lambda: OUT.write_text(json.dumps(results, indent=1))
    for app in APPS:
        for variant in VARIANTS:
            results["apps"][app][variant]["disk"] = footprint(app, variant)
            print("disk", app, variant, flush=True)
    save()
    # Variants take turns, in a shuffled order, so drift in the machine does not favour one.
    random.seed(7)
    for rep in range(STARTUP_RUNS):
        for app in APPS:
            for variant in random.sample(VARIANTS, 3):
                server = Server(app, JARS / f"{app}-{variant}.jar")
                results["apps"][app][variant]["startup"].append(
                    {"spring_s": server.spring, "first_response_s": server.first_response})
                server.stop()
        print("startup round", rep + 1, flush=True)
        save()
    for rep in range(LOAD_RUNS):
        for app in APPS:
            for variant in random.sample(VARIANTS, 3):
                results["apps"][app][variant]["runs"].append(load_run(app, variant))
                load = results["apps"][app][variant]["runs"][-1]["load"]
                print("load", rep + 1, app, variant, load, flush=True)
                save()
    print("done")


if __name__ == "__main__":
    main()
