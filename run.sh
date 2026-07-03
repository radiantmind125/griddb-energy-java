#!/usr/bin/env bash
# Loads .env and runs a main class. Requires Java 17+ and Maven on PATH.
#   bash run.sh LoadData      # load the CSV into GridDB (run once)
#   bash run.sh               # EnergyCharts (default): generate the charts
set -euo pipefail
cd "$(dirname "$0")"

if [ -f .env ]; then
  while IFS= read -r line || [ -n "$line" ]; do
    line="${line%$'\r'}"
    case "$line" in ''|\#*) continue ;; esac
    export "${line%%=*}=${line#*=}"
  done < .env
fi

mvn -q compile exec:java -Dexec.mainClass="com.example.energy.${1:-EnergyCharts}"
