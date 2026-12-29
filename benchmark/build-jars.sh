#!/bin/bash
# Builds every app in all three variants into benchmark/jars.
set -euo pipefail
cd "$(dirname "$0")/.."
APPS=(shipment-manifestation order-processor event-file-exporter zip-operator-export omni-change-bruzer)
mkdir -p build/benchmark-jars
./gradlew :apivision:publish --console=plain -q
for v in none swagger apivision; do
  tasks=(); for a in "${APPS[@]}"; do tasks+=(":apps:$a:bootJar"); done
  ./gradlew -Pdocs="$v" "${tasks[@]}" --console=plain -q
  for a in "${APPS[@]}"; do
    s=""; [ "$v" != none ] && s="-$v"
    cp "apps/$a/build/libs/$a$s.jar" "build/benchmark-jars/$a-$v.jar"
  done
done
