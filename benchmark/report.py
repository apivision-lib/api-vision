#!/usr/bin/env python3
"""Turns results/*.json into SVG charts and into the tables of ../BENCHMARK.md. Standard library only."""
import json, re
from pathlib import Path
from statistics import median
from xml.sax.saxutils import escape

HERE = Path(__file__).resolve().parent
DATA = json.loads((HERE / "results/results.json").read_text())
CHARTS = HERE / "charts"
SVGS, TABLES = {}, {}
APPS = list(DATA["apps"])
VARIANTS = ["none", "swagger", "apivision"]
NAMES = {"none": "No docs UI", "swagger": "Swagger UI", "apivision": "API Vision"}
THEMES = {
    "light": {"surface": "#ffffff", "ink": "#17191b", "mute": "#5c6166", "grid": "#e6e8ea",
              "series": ["#257de0", "#f47230", "#00b894"]},
    "dark": {"surface": "#191919", "ink": "#efefef", "mute": "#9c9c9c", "grid": "#303030",
             "series": ["#338ced", "#e76624", "#00a888"]},
}


def values(app, variant, pick):
    entry = DATA["apps"][app][variant]
    return pick(entry)


def startup(field):
    return lambda e: [r[field] for r in e["startup"]]


def runs(*path):
    def pick(entry):
        out = []
        for run in entry["runs"]:
            for key in path:
                run = run[key]
            out.append(run)
        return out
    return pick


def disk(key):
    return lambda e: [e["disk"][key]]


def fmt(value, digits):
    return f"{value:,.{digits}f}"


def chart(name, title, note, rows, series, digits, unit, theme):
    """Grouped horizontal bars: rows of (label, [samples per series]). A thin line marks min to max."""
    t = THEMES[theme]
    left, right, width, bar, gap, group = 190, 80, 860, 14, 2, 18
    block = len(series) * (bar + gap) + group
    top = 92
    height = top + len(rows) * block + 28
    high = max(max(s) for _, row in rows for s in row) * 1.02
    x = lambda v: left + (width - left - right) * v / high
    out = [f'<svg xmlns="http://www.w3.org/2000/svg" width="{width}" height="{height}" viewBox="0 0 {width} {height}" '
           f'font-family="system-ui,-apple-system,Segoe UI,sans-serif" role="img" aria-label="{escape(title)}">',
           f'<rect width="{width}" height="{height}" rx="8" fill="{t["surface"]}"/>',
           f'<text x="20" y="30" font-size="16" font-weight="600" fill="{t["ink"]}">{escape(title)}</text>',
           f'<text x="20" y="50" font-size="12" fill="{t["mute"]}">{escape(note)}</text>']
    at = 20
    for i, label in enumerate(series):
        out.append(f'<rect x="{at}" y="64" width="10" height="10" rx="2" fill="{t["series"][i]}"/>'
                   f'<text x="{at + 16}" y="73" font-size="12" fill="{t["ink"]}">{escape(label)}</text>')
        at += 36 + 7 * len(label)
    step = 10 ** (len(str(int(high))) - 1)
    while high / step < 4:
        step /= 2
    tick = 0
    while tick <= high:
        out.append(f'<line x1="{x(tick):.1f}" x2="{x(tick):.1f}" y1="{top - 8}" y2="{height - 26}" stroke="{t["grid"]}"/>'
                   f'<text x="{x(tick):.1f}" y="{height - 10}" font-size="11" text-anchor="middle" '
                   f'fill="{t["mute"]}">{fmt(tick, 0 if step >= 1 else 1 if abs(step * 10 - round(step * 10)) < 1e-9 else 2)}</text>')
        tick += step
    for r, (label, row) in enumerate(rows):
        y = top + r * block
        out.append(f'<text x="{left - 10}" y="{y + (block - group) / 2 + 4:.1f}" font-size="12" text-anchor="end" '
                   f'fill="{t["ink"]}">{escape(label)}</text>')
        for i, samples in enumerate(row):
            yy, mid = y + i * (bar + gap), median(samples)
            end = max(x(mid), left + 4)
            out.append(f'<path d="M{left} {yy}H{end - 4:.1f}Q{end:.1f} {yy} {end:.1f} {yy + 4}V{yy + bar - 4}'
                       f'Q{end:.1f} {yy + bar} {end - 4:.1f} {yy + bar}H{left}Z" fill="{t["series"][i]}">'
                       f'<title>{escape(label)}, {escape(series[i])}: {fmt(mid, digits)} {unit} '
                       f'(min {fmt(min(samples), digits)}, max {fmt(max(samples), digits)})</title></path>')
            if len(samples) > 1:
                out.append(f'<line x1="{x(min(samples)):.1f}" x2="{x(max(samples)):.1f}" y1="{yy + bar / 2}" '
                           f'y2="{yy + bar / 2}" stroke="{t["ink"]}" stroke-width="1" opacity=".55"/>')
            out.append(f'<text x="{x(max(samples)) + 6:.1f}" y="{yy + bar - 3}" font-size="11" '
                       f'fill="{t["mute"]}">{fmt(mid, digits)}</text>')
    out.append("</svg>")
    svg = "\n".join(out)
    suffix = "" if theme == "light" else "-dark"
    (CHARTS / f"{name}{suffix}.svg").write_text(svg)
    SVGS[name, theme] = svg


METRICS = [
    # name, title, note, picker, digits, unit
    ("startup", "Startup time until the first response (s)", "Median of 7 cold JVM starts. Lower is better.",
     startup("first_response_s"), 2, "s"),
    ("memory-idle", "Memory after start, idle (resident MB)", "Median of 3 runs. Lower is better.",
     runs("idle", "rss_mb"), 0, "MB"),
    ("memory-docs", "Heap in use after one visit to the docs (MB)", "After a full GC, median of 3 runs. Lower is better.",
     runs("after_docs", "heap_used_mb"), 1, "MB"),
    ("memory-peak", "Peak memory under load (resident MB)", "16 concurrent clients, median of 3 runs. Lower is better.",
     runs("load", "peak_rss_mb"), 0, "MB"),
    ("metaspace", "Class metadata after load (Metaspace MB)", "Median of 3 runs. Lower is better.",
     runs("after_load", "metaspace_mb"), 1, "MB"),
    ("throughput", "Throughput under load (requests per second)",
     "16 concurrent clients, 15 s after 10 s warm-up, median of 3 runs. Higher is better.", runs("load", "rps"), 0, "req/s"),
    ("latency", "95th percentile latency under load (ms)", "Median of 3 runs. Lower is better.",
     runs("load", "p95"), 2, "ms"),
    ("jar-size", "Application jar size (MB)", "Executable Spring Boot jar. Lower is better.", disk("jar_mb"), 1, "MB"),
]


def table(picker, digits):
    lines = ["| Application | No docs UI | Swagger UI | API Vision |", "|---|---:|---:|---:|"]
    for app in APPS:
        cells = [fmt(median(values(app, v, picker)), digits) for v in VARIANTS]
        lines.append(f"| {app} | " + " | ".join(cells) + " |")
    return "\n".join(lines)


def picture(name, alt):
    return (f'<picture>\n  <source media="(prefers-color-scheme: dark)" srcset="benchmark/charts/{name}-dark.svg">\n'
            f'  <img alt="{alt}" src="benchmark/charts/{name}.svg">\n</picture>')


def main():
    CHARTS.mkdir(exist_ok=True)
    blocks = {}
    for name, title, note, picker, digits, unit in METRICS:
        rows = [(app, [values(app, v, picker) for v in VARIANTS]) for app in APPS]
        for theme in THEMES:
            chart(name, title, note, rows, [NAMES[v] for v in VARIANTS], digits, unit, theme)
        TABLES[name] = table(picker, digits)
        blocks[name] = picture(name, title) + "\n\n" + TABLES[name]

    docs = lambda key: (lambda e: [r["docs"][key] for r in e["runs"]])
    for name, title, note, key, scale, digits, unit in [
            ("docs-bytes", "Downloaded on a first visit to the docs (KB)",
             "UI files and the API description, uncompressed. Lower is better.", "bytes", 1 / 1000, 0, "KB"),
            ("docs-spec", "First build of the API description (ms)",
             "First request of /v3/api-docs, median of 3 runs. Lower is better.", "first_spec_ms", 1, 0, "ms")]:
        picker = lambda v, key=key, scale=scale: (lambda e: [r["docs"][key] * scale for r in e["runs"]])
        rows = [(app, [picker(v)(DATA["apps"][app][v]) for v in VARIANTS[1:]]) for app in APPS]
        for theme in THEMES:
            t = dict(THEMES[theme])
            # Keep each variant's colour when the baseline has no bar.
            THEMES[theme] = dict(t, series=t["series"][1:])
            chart(name, title, note, rows, [NAMES[v] for v in VARIANTS[1:]], digits, unit, theme)
            THEMES[theme] = t
        lines = ["| Application | Swagger UI | API Vision |", "|---|---:|---:|"]
        lines += [f"| {app} | " + " | ".join(fmt(median(s), digits) for s in row) + " |" for app, row in rows]
        TABLES[name] = "\n".join(lines)
        blocks[name] = picture(name, title) + "\n\n" + TABLES[name]

    report = HERE.parent / "BENCHMARK.md"
    text = report.read_text()
    for name, body in blocks.items():
        pattern = re.compile(rf"(<!-- {name} -->).*?(<!-- /{name} -->)", re.S)
        text, found = pattern.subn(lambda m: f"{m.group(1)}\n{body}\n{m.group(2)}", text)
        if not found:
            print("no place in BENCHMARK.md for", name)
    report.write_text(text)
    html_page()


def html_table(markdown):
    rows = [[c.strip() for c in line.strip("|").split("|")] for line in markdown.split("\n")]
    head, body = rows[0], rows[2:]
    cells = lambda tag, row: "".join(f"<{tag}>{escape(c)}</{tag}>" for c in row)
    return (f'<details><summary>Show the numbers</summary><div class="scroll"><table><thead><tr>{cells("th", head)}'
            f'</tr></thead><tbody>' + "".join(f"<tr>{cells('td', r)}</tr>" for r in body)
            + "</tbody></table></div></details>")


def html_page():
    """report.template.html holds the words; {{name}} becomes that chart and its table."""
    def block(match):
        name = match.group(1)
        return ('<figure>' + "".join(f'<div class="{theme}">{SVGS[name, theme]}</div>' for theme in THEMES)
                + html_table(TABLES[name]) + '</figure>')

    page = (HERE / "report.template.html").read_text()
    (HERE / "report.html").write_text(re.sub(r"\{\{([a-z-]+)\}\}", block, page))


if __name__ == "__main__":
    main()
