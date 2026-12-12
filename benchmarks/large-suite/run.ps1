param(
  [ValidateNotNullOrEmpty()][ValidateRange(1, 100000)][int[]]$Sizes = @(100, 1000, 10000, 100000),
  [ValidateNotNullOrEmpty()][ValidateSet('plain', 'factory', 'data')][string[]]$Kinds = @('plain', 'factory', 'data'),
  [ValidateRange(1, 2147483647)][int]$Repetitions = 3,
  [switch]$Reports,
  [ValidatePattern('^[1-9][0-9]*[kKmMgG]?$')][string]$Heap = '2g',
  [ValidateRange(1, 2147483647)][int]$TimeoutSeconds = 600,
  [string]$ResultsRoot = (Join-Path $env:LOCALAPPDATA 'TestNG\large-suite-results'),
  [string[]]$GradleArguments = @('--no-daemon', '--no-parallel', '--max-workers=2')
)
$ErrorActionPreference = 'Stop'
$Kinds = @($Kinds | ForEach-Object { $_.ToLowerInvariant() })
. (Join-Path $PSScriptRoot 'runner-functions.ps1')
if (@($Sizes | Select-Object -Unique).Count -ne $Sizes.Count -or
    @($Kinds | Select-Object -Unique).Count -ne $Kinds.Count) {
  throw 'Sizes and Kinds must not contain duplicates.'
}
$root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$ResultsRoot = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($ResultsRoot)
$jdk = $env:JAVA_HOME
if (-not $jdk -or -not (Test-Path (Join-Path $jdk 'bin\java.exe'))) {
  throw 'Set JAVA_HOME to a JDK 25 installation before running the benchmark.'
}
$env:Path = (Join-Path $jdk 'bin') + ';' + $env:Path
Push-Location $root
try {
  $stamp = (Get-Date -Format 'yyyyMMdd-HHmmss') + '-' + [Guid]::NewGuid().ToString('N').Substring(0, 8)
  $runRoot = Join-Path $ResultsRoot $stamp
  [IO.Directory]::CreateDirectory($runRoot) | Out-Null
  $buildInfoPath = Join-Path $runRoot 'build-info.json'
  $init = Join-Path $PSScriptRoot 'build-info.init.gradle'
  & .\gradlew.bat @GradleArguments --console=plain --init-script $init "-PlargeSuiteBuildInfo=$buildInfoPath" :testng:writeLargeSuiteBuildInfo
  if ($LASTEXITCODE -ne 0) { throw 'TestNG build failed' }
  $build = Read-BenchmarkBuildInfo -Path $buildInfoPath
  $jar = Get-Item -LiteralPath $build.archive_file
  $compiled = Join-Path $runRoot 'classes'
  $classpath = $compiled + ';' + (($build.runtime_classpath | ForEach-Object { $_.file }) -join ';')
  New-Item -ItemType Directory $compiled | Out-Null
  & (Join-Path $jdk 'bin\javac.exe') -cp $jar.FullName -d $compiled (Join-Path $PSScriptRoot 'LargeSuiteBenchmark.java')
  if ($LASTEXITCODE -ne 0) { throw 'Benchmark compilation failed' }
  $commit = (git rev-parse HEAD).Trim()
  if ($LASTEXITCODE -ne 0) { throw 'Cannot identify the source commit.' }
  $dirty = @(git status --porcelain --untracked-files=normal)
  if ($LASTEXITCODE -ne 0) { throw 'Cannot identify source changes.' }
  $os = Get-CimInstance Win32_OperatingSystem
  $cpu = Get-CimInstance Win32_Processor | Select-Object -First 1
  $environment = [ordered]@{
    commit = $commit; source_dirty = ($dirty.Count -gt 0)
    source_changes = $dirty; archive_task = $build.archive_task
    jar_file = $jar.Name; jar_sha256 = $build.archive_sha256
    runtime_dependencies = @($build.runtime_classpath | ForEach-Object {
      [ordered]@{ file = [IO.Path]::GetFileName($_.file); sha256 = $_.sha256 }
    })
    jdk = ((Get-Content (Join-Path $jdk 'release') | Select-String '^JAVA_VERSION=' | Select-Object -First 1).ToString())
    jdk_vendor = ((Get-Content (Join-Path $jdk 'release') | Select-String '^IMPLEMENTOR=' | Select-Object -First 1).ToString())
    benchmark_sha256 = (Get-FileHash (Join-Path $PSScriptRoot 'LargeSuiteBenchmark.java') -Algorithm SHA256).Hash
    runner_sha256 = (Get-FileHash (Join-Path $PSScriptRoot 'run.ps1') -Algorithm SHA256).Hash
    build_resolver_sha256 = (Get-FileHash $init -Algorithm SHA256).Hash
    gradle_distribution = ((Get-Content (Join-Path $root 'gradle\wrapper\gradle-wrapper.properties') | Select-String '^distributionUrl=' | Select-Object -First 1).ToString())
    os = [System.Environment]::OSVersion.VersionString; cpu = $cpu.Name.Trim(); logical_processors = $env:NUMBER_OF_PROCESSORS
    physical_ram_bytes = (Get-CimInstance Win32_ComputerSystem).TotalPhysicalMemory
    available_ram_kib_before = $os.FreePhysicalMemory
    heap = $Heap; jvm_flags = "-Xms256m -Xmx$Heap -XX:+UseG1GC"
    sizes = @($Sizes); kinds = @($Kinds); repetitions = $Repetitions; warmups = 0
    reports = [bool]$Reports; parallelism = 1; timeout_seconds = $TimeoutSeconds
    sampling_ms = 25; description = 'Deterministic invocation counts, not distinct classes'
  }
  $environment | ConvertTo-Json -Depth 6 | Set-Content -Encoding utf8 (Join-Path $runRoot 'environment.json')
  $samples = Join-Path $runRoot 'samples.csv'
  $pendingSamples = "$samples.pending"
  'scale,kind,repetition,exit_code,peak_working_set_bytes,stdout_file,stderr_file,jar_sha256' |
    Set-Content -Encoding ascii -LiteralPath $pendingSamples
  foreach ($n in $Sizes) {
    foreach ($kind in $Kinds) {
      for ($i = 1; $i -le $Repetitions; $i++) {
        if ((Get-FileHash -LiteralPath $jar.FullName -Algorithm SHA256).Hash -ne $build.archive_sha256) {
          throw 'The benchmark jar changed between samples.'
        }
        $name = "$kind-$n-$i"
        $out = Join-Path $runRoot $name
        $stdout = Join-Path $runRoot "$name.stdout.txt"
        $stderr = Join-Path $runRoot "$name.stderr.txt"
        $psi = New-Object System.Diagnostics.ProcessStartInfo
        $psi.FileName = Join-Path $jdk 'bin\java.exe'
        $psi.WorkingDirectory = $root
        $psi.Arguments = '-Xms256m -Xmx' + $Heap + ' -XX:+UseG1GC -cp "' + $classpath + '" LargeSuiteBenchmark ' + $n + ' ' + $kind + ' "' + $out + '" ' + ([bool]$Reports).ToString().ToLowerInvariant()
        $psi.UseShellExecute = $false
        $psi.RedirectStandardOutput = $true
        $psi.RedirectStandardError = $true
        $process = [System.Diagnostics.Process]::Start($psi)
        try {
          $stdoutRead = $process.StandardOutput.ReadToEndAsync()
          $stderrRead = $process.StandardError.ReadToEndAsync()
          $peak = $null
          $clock = [System.Diagnostics.Stopwatch]::StartNew()
          while (-not $process.HasExited) {
            if ($clock.Elapsed.TotalSeconds -gt $TimeoutSeconds) {
              $process.Kill()
              $process.WaitForExit()
              throw "Benchmark timed out after $TimeoutSeconds seconds: $name"
            }
            $working = Get-BenchmarkWorkingSet -Process $process
            if ($null -eq $working) { break }
            if ($working -gt 0 -and ($null -eq $peak -or $working -gt $peak)) { $peak = $working }
            Start-Sleep -Milliseconds 25
          }
          $process.WaitForExit()
          $stdoutRead.GetAwaiter().GetResult() | Set-Content -Encoding utf8 $stdout
          $stderrRead.GetAwaiter().GetResult() | Set-Content -Encoding utf8 $stderr
          $exitCode = $process.ExitCode
        } finally {
          try {
            if (-not $process.HasExited) {
              $process.Kill()
              $process.WaitForExit()
            }
          } finally { $process.Dispose() }
        }
        if ((Get-FileHash -LiteralPath $jar.FullName -Algorithm SHA256).Hash -ne $build.archive_sha256) {
          throw 'The benchmark jar changed during a sample.'
        }
        "$n,$kind,$i,$exitCode,$peak,$name.stdout.txt,$name.stderr.txt,$($build.archive_sha256)" |
          Add-Content -Encoding ascii -LiteralPath $pendingSamples
        $displayPeak = if ($null -eq $peak) { 'unavailable' } else { $peak }
        Write-Host "$name exit=$exitCode peak_ws=$displayPeak"
        if ($exitCode -ne 0) { throw "Benchmark failed: $name. Inspect $stderr" }
      }
    }
  }
  Publish-BenchmarkSamples -BuildInfoPath $buildInfoPath -PendingPath $pendingSamples -Path $samples
  Write-Host "Results: $runRoot"
} finally { Pop-Location }
