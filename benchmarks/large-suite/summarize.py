#!/usr/bin/env python3
"""Verify and summarize a run directory produced by run.ps1."""
import csv
import json
import re
import statistics
import sys
from pathlib import Path

FIELDS = ("scale", "kind", "reports", "passed", "failed", "skipped",
          "method_entries", "pre_context_ms", "context_to_first_ms", "pre_first_ms",
          "invocation_window_ms", "post_last_ms", "total_ms",
          "peak_heap_bytes", "report_bytes", "peak_working_set_bytes", "repetition", "jar_sha256")


def main():
    if len(sys.argv) != 3:
        raise SystemExit("usage: summarize.py RESULTS_DIR OUTPUT_DIR")
    run = Path(sys.argv[1])
    output = Path(sys.argv[2])
    samples_csv = run / "samples.csv"
    if not samples_csv.is_file():
        raise ValueError("Experiment did not publish samples.csv")
    env = json.loads((run / "environment.json").read_text(encoding="utf-8-sig"))
    jar_sha256 = env.get("jar_sha256", "")
    if not isinstance(jar_sha256, str) or not re.fullmatch(r"[a-fA-F0-9]{64}", jar_sha256):
        raise ValueError("Missing or invalid measured jar SHA-256")
    rows = []
    with samples_csv.open(newline="", encoding="utf-8-sig") as file:
        for sample in csv.DictReader(file):
            if sample.get("jar_sha256", "").lower() != jar_sha256.lower():
                raise ValueError(f"Measured jar identity mismatch: {sample}")
            if int(sample["exit_code"]) != 0:
                raise ValueError(f"Failed run: {sample}")
            name = sample["stdout_file"].removesuffix(".stdout.txt")
            result = (run / name / "result.txt").read_text(encoding="utf-8").strip()
            fields = dict(piece.split("=", 1) for piece in result.split(","))
            if fields["scale"] != sample["scale"] or fields["kind"] != sample["kind"] or fields["reports"].lower() != str(env["reports"]).lower():
                raise ValueError(f"Sample metadata mismatch: {name}")
            row = {**sample, **fields}
            row["jar_sha256"] = sample["jar_sha256"]
            row["repetition"] = sample["repetition"]
            peak = sample["peak_working_set_bytes"]
            if peak and not re.fullmatch(r"[0-9]+", peak):
                raise ValueError(f"Invalid process memory sample: {name}")
            row["peak_working_set_bytes"] = int(peak or 0) or None
            if int(row["passed"]) != int(row["scale"]) or int(row["failed"]) or int(row["skipped"]):
                raise ValueError(f"Incorrect test count: {name}")
            rows.append(row)
    sizes = env["sizes"]
    kinds = env["kinds"]
    repetitions = env["repetitions"]
    if (not sizes or any(type(size) is not int or not 1 <= size <= 100_000 for size in sizes)
            or len(set(sizes)) != len(sizes)
            or not kinds or any(kind not in {"plain", "factory", "data"} for kind in kinds)
            or len(set(kinds)) != len(kinds)
            or type(repetitions) is not int or repetitions < 1):
        raise ValueError("Invalid scale, workload, or repetition configuration")
    expected = {(scale, kind, repeat) for scale in sizes for kind in kinds
                for repeat in range(1, repetitions + 1)}
    actual = {(int(row["scale"]), row["kind"], int(row["repetition"])) for row in rows}
    if actual != expected or len(rows) != len(expected):
        missing = sorted(expected - actual)
        extra = sorted(actual - expected)
        raise ValueError(
            f"Incomplete run: {len(rows)} of {len(expected)}; missing={missing}; extra={extra}")
    output.mkdir(parents=True, exist_ok=True)
    with (output / "raw.csv").open("w", newline="", encoding="utf-8") as file:
        writer = csv.DictWriter(file, fieldnames=FIELDS, extrasaction="ignore")
        writer.writeheader()
        writer.writerows(rows)
    (output / "environment.json").write_text(json.dumps(env, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    lines = ["# TestNG #3656 baseline", "",
             f"Local commit at measurement: `{env['commit']}`. JDK: `{env['jdk']}` ({env.get('jdk_vendor', 'vendor not recorded')}). "
             f"OS: {env['os']}. CPU: `{env['cpu']}`.",
             f"RAM: {int(env['physical_ram_bytes']) / 2**30:.2f} GiB; "
             f"available before run: {int(env['available_ram_kib_before']) / 2**20:.2f} GiB. "
             f"Heap limit: {env['heap']}. Reports: {env['reports']}. "
             f"Repetitions: {env['repetitions']}.", "",
             "All invocations passed. Each cell below gives the median across repeats. "
             "Ranges and individual measurements are in raw.csv. "
             "Process memory medians use the available samples. N/A means no sample was available.", "",
             "| Tests | Workload | Method entries | Total ms | Total range ms | To context start ms | "
             "Context to first ms | Invocation window ms | After last ms | "
             "Peak heap MiB | Peak process MiB | Reports MiB |",
             "|---:|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|"]
    for scale, kind in sorted({(int(r["scale"]), r["kind"]) for r in rows}):
        subset = [r for r in rows if int(r["scale"]) == scale and r["kind"] == kind]
        def med(key):
            return statistics.median(float(r[key]) for r in subset)
        total_range = [float(r["total_ms"]) for r in subset]
        process_peaks = [r["peak_working_set_bytes"] for r in subset
                         if r["peak_working_set_bytes"] is not None]
        process_median = f"{statistics.median(process_peaks) / 2**20:.1f}" if process_peaks else "N/A"
        lines.append(f"| {scale:,} | {kind} | {med('method_entries'):.0f} | "
                     f"{med('total_ms'):.1f} | {min(total_range):.1f}–{max(total_range):.1f} | "
                     f"{med('pre_context_ms'):.1f} | "
                     f"{med('context_to_first_ms'):.1f} | "
                     f"{med('invocation_window_ms'):.1f} | "
                     f"{med('post_last_ms'):.1f} | {med('peak_heap_bytes') / 2**20:.1f} | "
                     f"{process_median} | "
                     f"{med('report_bytes') / 2**20:.1f} |")
    if env.get("metadata_enriched_after_run"):
        lines.extend(["", "JDK vendor, benchmark checksum, Gradle distribution, JVM flags, "
                      "warmup count, parallelism, and the ASCII Windows build identifier "
                      "were added to environment.json after the run from the unchanged "
                      "JDK and runner configuration."])
    lines.extend(["", "The local commit shown above was recorded during measurement and may "
                  "differ from the published commit. The benchmark source and TestNG jar "
                  "SHA-256 values in environment.json identify the measured files."])
    lines.extend(["", "To context start includes TestNG setup and discovery; it is not "
                  "a pure discovery measurement. Context to first includes test setup. "
                  "After last invocation includes report generation. "
                  "Peak values are sampled and can miss brief spikes. These are local "
                  "baseline results, not a cross-machine performance claim.", ""])
    (output / "baseline.md").write_text("\n".join(lines), encoding="utf-8")
    print(f"Verified {len(rows)} runs. Wrote {output}")


if __name__ == "__main__":
    main()
