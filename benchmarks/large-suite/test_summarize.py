#!/usr/bin/env python3
"""Check that the summary rejects incomplete and inconsistent experiments."""
import csv
import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

SCRIPT = Path(__file__).with_name("summarize.py")


class SummaryValidationTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.run = self.root / "run"
        self.run.mkdir()
        self.env = {
            "sizes": [100], "kinds": ["plain", "factory"], "repetitions": 3,
            "reports": True, "commit": "test-source", "jdk": "test-jdk",
            "jar_sha256": "a" * 64,
            "os": "test-os", "cpu": "test-cpu", "physical_ram_bytes": 1,
            "available_ram_kib_before": 1, "heap": "2g",
        }
        self.samples = [(100, kind, repeat) for kind in self.env["kinds"]
                        for repeat in range(1, 4)]

    def execute(self, samples=None, exit_code=0, failed=0, skipped=0,
                reports="true", result_scale=None, jar_identity="a" * 64,
                sample_overrides=None, memory_samples=None, published=True):
        sample_overrides = sample_overrides or {}
        samples = self.samples if samples is None else samples
        (self.run / "environment.json").write_text(json.dumps(self.env), encoding="utf-8")
        csv_name = "samples.csv" if published else "samples.csv.pending"
        with (self.run / csv_name).open("w", newline="", encoding="utf-8") as file:
            writer = csv.DictWriter(file, fieldnames=[
                "scale", "kind", "repetition", "exit_code", "peak_working_set_bytes",
                "stdout_file", "stderr_file", "jar_sha256", *sample_overrides])
            writer.writeheader()
            for index, (scale, kind, repeat) in enumerate(samples):
                name = f"sample-{index}"
                directory = self.run / name
                directory.mkdir()
                fields = {
                    "scale": scale if result_scale is None else result_scale,
                    "kind": kind, "reports": reports, "passed": scale,
                    "failed": failed, "skipped": skipped, "method_entries": scale,
                    "pre_context_ms": 1, "context_to_first_ms": 1, "pre_first_ms": 2,
                    "invocation_window_ms": 1, "post_last_ms": 1, "total_ms": 4,
                    "peak_heap_bytes": 1, "report_bytes": 1,
                }
                (directory / "result.txt").write_text(
                    ",".join(f"{key}={value}" for key, value in fields.items()), encoding="utf-8")
                writer.writerow({
                    "scale": scale, "kind": kind, "repetition": repeat,
                    "exit_code": exit_code,
                    "peak_working_set_bytes": 1 if memory_samples is None else memory_samples[index],
                    "stdout_file": name + ".stdout.txt", "stderr_file": name + ".stderr.txt",
                    "jar_sha256": jar_identity, **sample_overrides})
        return subprocess.run([sys.executable, str(SCRIPT), str(self.run), str(self.root / "summary")],
                              capture_output=True, text=True, encoding="utf-8")

    def rejected(self, *args, **kwargs):
        result = self.execute(*args, **kwargs)
        self.assertNotEqual(result.returncode, 0, result.stdout)
        self.assertFalse((self.root / "summary" / "baseline.md").exists())

    def test_complete_grid_is_accepted(self):
        result = self.execute()
        self.assertEqual(result.returncode, 0, result.stderr)
        with (self.root / "summary" / "raw.csv").open(newline="", encoding="utf-8") as file:
            self.assertEqual(len(list(csv.DictReader(file))), 6)

    def test_unpublished_grid_is_rejected_even_when_complete(self):
        result = self.execute(published=False)
        self.assertNotEqual(result.returncode, 0, result.stdout)
        self.assertIn("Experiment did not publish samples.csv", result.stderr)
        self.assertFalse((self.root / "summary").exists())

    def test_process_memory_median_excludes_unavailable_samples(self):
        mib = 2**20
        result = self.execute(memory_samples=[32 * mib, "", 64 * mib, "", 0, ""])
        self.assertEqual(result.returncode, 0, result.stderr)
        summary = (self.root / "summary" / "baseline.md").read_text(encoding="utf-8")
        workload_rows = {
            row.split("|")[2].strip(): row.split("|")[-3].strip()
            for row in summary.splitlines() if row.startswith("| 100 ")
        }
        self.assertEqual(workload_rows, {"plain": "48.0", "factory": "N/A"})
        with (self.root / "summary" / "raw.csv").open(newline="", encoding="utf-8") as file:
            peaks = [row["peak_working_set_bytes"] for row in csv.DictReader(file)]
        self.assertEqual(peaks, [str(32 * mib), "", str(64 * mib), "", "", ""])

    def test_negative_process_memory_is_rejected(self):
        self.rejected(memory_samples=[-1, "", "", "", "", ""])

    def test_extra_repetition_cannot_replace_a_missing_repetition(self):
        self.rejected([(100, "plain", i) for i in range(1, 5)] +
                      [(100, "factory", i) for i in range(1, 3)])

    def test_out_of_range_repetition_is_rejected(self):
        self.rejected([(100, "plain", i) for i in [1, 2, 4]] +
                      [(100, "factory", i) for i in range(1, 4)])

    def test_numeric_alias_cannot_hide_a_duplicate(self):
        self.rejected([(100, "plain", i) for i in ["1", "01", "3"]] +
                      [(100, "factory", i) for i in range(1, 4)])

    def test_duplicate_sample_is_rejected(self):
        self.rejected(self.samples[:-1] + [self.samples[0]])

    def test_missing_sample_is_rejected(self):
        self.rejected(self.samples[:-1])

    def test_unknown_workload_is_rejected(self):
        self.rejected(self.samples[:-1] + [(100, "unknown", 3)])

    def test_unknown_scale_is_rejected(self):
        self.rejected(self.samples[:-1] + [(200, "factory", 3)])

    def test_failed_process_is_rejected(self):
        self.rejected(exit_code=1)

    def test_failed_test_is_rejected(self):
        self.rejected(failed=1)

    def test_skipped_test_is_rejected(self):
        self.rejected(skipped=1)

    def test_report_mode_mismatch_is_rejected(self):
        self.rejected(reports="false")

    def test_scale_metadata_mismatch_is_rejected(self):
        self.rejected(result_scale=200)

    def test_empty_configuration_is_rejected(self):
        self.env["sizes"] = []
        self.rejected([])

    def test_duplicate_sizes_are_rejected(self):
        self.env["sizes"] = [100, 100]
        self.rejected()

    def test_duplicate_workloads_are_rejected(self):
        self.env["kinds"] = ["plain", "plain", "factory"]
        self.rejected()

    def test_csv_metadata_cannot_override_a_failed_measurement(self):
        self.rejected(failed=1, sample_overrides={"failed": 0})

    def test_missing_artifact_identity_is_rejected(self):
        self.rejected(jar_identity="")

    def test_different_artifact_identity_is_rejected(self):
        self.rejected(jar_identity="b" * 64)

    def test_invalid_artifact_identity_is_rejected(self):
        self.env["jar_sha256"] = "not-a-checksum"
        self.rejected(jar_identity="not-a-checksum")

    def test_zero_repetitions_are_rejected(self):
        self.env["repetitions"] = 0
        self.rejected([])

    def test_unknown_configured_workload_is_rejected(self):
        self.env["kinds"] = ["plain", "unknown"]
        self.rejected([(100, kind, i) for kind in self.env["kinds"] for i in range(1, 4)])


if __name__ == "__main__":
    unittest.main()
