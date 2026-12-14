"""Prints the results of a benchmark run as a table. Usage: bench_report.py FOLDER"""
import json
import sys
from pathlib import Path

for file in Path(sys.argv[1]).rglob("*benchmarkData.json"):
    for bench in json.loads(file.read_text())["benchmarks"]:
        for name, m in (bench["metrics"] | bench.get("sampledMetrics", {})).items():
            values = {k: v for k, v in m.items() if k in ("minimum", "median", "maximum", "P50", "P90", "P95", "P99")}
            print(f"{bench['name']:12} {name:24}", "  ".join(f"{k} {v:.1f}" for k, v in values.items()))
