# Large-suite performance baseline (TestNG #3656)

This benchmark measures TestNG overhead at 100, 1,000, 10,000, and 100,000 test invocations.
It runs repeated tests, factory instances, and data-provider rows.
It does not call an application or a network service.
Each sample starts a new Java Virtual Machine (JVM).

## Requirements

Use Windows PowerShell 5.1 or later, JDK 25, and Python 3.9 or later.
Allow at least 2 GiB for the test JVM.
A report for 100,000 invocations can exceed 200 MiB per sample.
Keep enough disk space for the raw reports.

## Run

Start from the repository root:

```powershell
$env:JAVA_HOME = 'C:\path\to\jdk-25'
.\benchmarks\large-suite\run.ps1 -Sizes 100,1000,10000,100000 -Kinds plain,factory,data -Repetitions 3 -Reports
$run = 'C:\path\to\the\printed\results-directory'
python .\benchmarks\large-suite\summarize.py $run (Join-Path $run 'summary')
```

The runner prints RESULTS_DIR.
Its default parent is %LOCALAPPDATA%\TestNG\large-suite-results.
A timestamp and a random identifier keep separate runs apart.
Pass -ResultsRoot to change the parent directory.
A relative -ResultsRoot starts from the directory that calls the runner.

For a smoke check, use -Sizes 100 -Kinds plain,factory,data -Repetitions 1 -Reports.
Use the same report mode when comparing revisions.
The runner accepts -GradleArguments to change its Gradle options.

To refresh the tracked baseline, run the full grid with reports from a clean checkout.
Review the new summary and its environment metadata.
Copy its baseline.md, raw.csv, and environment.json to the baseline directory when publishing the new reference.

## Build identity and dependencies

The Gradle helper runs :testng:mergedJar and reads that task's `archiveFile`.
It reads the runtime classpath from Gradle.
It does not select a jar by a filename pattern or search a fixed dependency cache.
GRADLE_USER_HOME and dependency versions follow the build configuration.

The local build-info.json stores resolved paths and SHA-256 checksums.
The runner checks the jar before and after each sample.
It checks the runtime dependencies before and after the experiment.
A changed file stops the experiment.

The environment.json file records:

- The source commit and whether the checkout has changes.
- The archive task, jar filename, and jar SHA-256.
- The resolved dependency filenames and SHA-256 checksums.
- The benchmark, runner, and build-helper checksums.
- The JDK, Gradle distribution, operating system, CPU, and available memory.
- The heap limit, JVM flags, report mode, and requested sample grid.

The samples.csv file binds each sample to the measured jar checksum.
The runner publishes it after the final dependency check.
The summary requires the published file.
The summary rejects missing, extra, and duplicate sample identities.
It also rejects failed processes, wrong invocation counts, report-mode changes, and inconsistent jar identities.
An extra repeat of one workload cannot replace a missing repeat of another.

The published environment lists filenames rather than local cache paths.
The full local paths remain in build-info.json.

## Workloads

| Kind | Invocation source | Method entries at 100,000 |
| --- | --- | ---: |
| plain | One test method with invocationCount | 1 |
| factory | One factory creates test instances | 100,000 |
| data | One data provider streams rows | 1 |

A scale counts executed method invocations, not Java source classes.
The test bodies do no application work.
The runner requires the requested number of passes, zero failures, and zero skips.

## Metrics

Times use milliseconds.
`total_ms` measures TestNG.run().
`pre_context_ms` includes initialization and method discovery.
It does not isolate discovery.
`context_to_first_ms` measures the remaining setup before the first invocation.
`invocation_window_ms` spans the first beforeInvocation to the last afterInvocation.
`post_last_ms` includes teardown and report generation.

`peak_heap_bytes` samples the JVM heap every 20 ms.
`peak_working_set_bytes` samples process memory every 25 ms.
Sampling can miss short spikes.
An exited process ends sampling.
An empty process memory measurement means the sampler obtained no positive value.
The summary excludes these measurements from the process memory median.
An unexpected memory-read failure stops the experiment.

`report_bytes` counts report files before result.txt is written.
The baseline reports per-cell medians and ranges.
raw.csv retains the individual samples.
The experiment has no warmup samples.
Compare revisions on the same hardware under similar load.

## Validate changes

Run the focused checks from the repository root:

```powershell
python -m unittest discover -s benchmarks/large-suite -p test_summarize.py -v
.\benchmarks\large-suite\test-runner.ps1
```

The Python checks exercise complete, incomplete, duplicate, and inconsistent experiments.
The PowerShell checks exercise artifact identity, sample publication, and process exits.
The workflow runs the benchmark from outside the repository with a relative results path.
It also checks Gradle resolution beside a stale jar and with a separate Gradle user home.

Keep the complete local result directory when investigating a measurement.
The repository's regular build and contribution checks still apply.
