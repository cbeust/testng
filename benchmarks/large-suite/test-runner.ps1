$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'runner-functions.ps1')
$script:checks = 0

function Assert-Equal($Actual, $Expected, [string]$Name) {
  if ($Actual -ne $Expected) { throw "$Name expected=$Expected actual=$Actual" }
  $script:checks++
}
function Assert-Throws([scriptblock]$Action, [string]$Name) {
  $failed = $false
  try { $null = & $Action } catch { $failed = $true }
  if (-not $failed) { throw "$Name accepted invalid data." }
  $script:checks++
}
Add-Type @'
public class TestngBenchmarkProcessProbe {
  public bool HasExited { get; set; }
  public int Reads { get; private set; }
  private readonly string mode;
  public TestngBenchmarkProcessProbe(string mode) { this.mode = mode; }
  public void Refresh() {
    if (mode == "refresh-exit") {
      HasExited = true;
      throw new System.InvalidOperationException("Process ended during refresh.");
    }
    if (mode == "refresh-error") {
      throw new System.InvalidOperationException("Refresh failed while still running.");
    }
  }
  public long WorkingSet64 {
    get {
      Reads++;
      if (mode == "read-exit") {
        HasExited = true;
        throw new System.InvalidOperationException("Process ended during memory read.");
      }
      if (mode == "read-error") {
        throw new System.InvalidOperationException("Memory read failed while still running.");
      }
      return 123;
    }
  }
}
'@
function New-TestProcess([string]$Mode) {
  return New-Object TestngBenchmarkProcessProbe -ArgumentList $Mode
}

$running = New-TestProcess 'running'
Assert-Equal (Get-BenchmarkWorkingSet $running) 123 'Running process sample'
Assert-Equal $running.Reads 1 'Read memory once per sample'
Assert-Equal (Get-BenchmarkWorkingSet (New-TestProcess 'refresh-exit')) $null 'Exit during refresh'
Assert-Equal (Get-BenchmarkWorkingSet (New-TestProcess 'read-exit')) $null 'Exit during read'
Assert-Throws { Get-BenchmarkWorkingSet (New-TestProcess 'refresh-error') } 'Live refresh failure'
Assert-Throws { Get-BenchmarkWorkingSet (New-TestProcess 'read-error') } 'Live memory failure'

$temp = Join-Path ([IO.Path]::GetTempPath()) ('testng-benchmark-' + [Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory $temp | Out-Null
try {
  $jar = Join-Path $temp 'current-all.jar'
  $stale = Join-Path $temp '0-stale-all.jar'
  $dependency = Join-Path $temp 'resolved-dependency.jar'
  [IO.File]::WriteAllText($jar, 'current artifact')
  [IO.File]::WriteAllText($stale, 'stale artifact')
  [IO.File]::WriteAllText($dependency, 'resolved runtime dependency')
  $info = [ordered]@{
    archive_task = ':testng:mergedJar'; archive_file = $jar
    archive_sha256 = (Get-FileHash $jar -Algorithm SHA256).Hash
    runtime_classpath = @(
      @{ file = $jar; sha256 = (Get-FileHash $jar -Algorithm SHA256).Hash },
      @{ file = $dependency; sha256 = (Get-FileHash $dependency -Algorithm SHA256).Hash }
    )
  }
  $path = Join-Path $temp 'build-info.json'
  $info | ConvertTo-Json -Depth 6 | Set-Content -Encoding utf8 $path
  $read = Read-BenchmarkBuildInfo $path
  Assert-Equal $read.archive_file $jar 'Select declared artifact beside stale jar'
  Assert-Equal @($read.runtime_classpath).Count 2 'Use resolved dependency list'

  $info.archive_task = ':testng:other'
  $info | ConvertTo-Json -Depth 6 | Set-Content -Encoding utf8 $path
  Assert-Throws { Read-BenchmarkBuildInfo $path } 'Reject another archive task'
  $info.archive_task = ':testng:mergedJar'

  $info.runtime_classpath[0].file = $stale
  $info.runtime_classpath[0].sha256 = (Get-FileHash $stale -Algorithm SHA256).Hash
  $info | ConvertTo-Json -Depth 6 | Set-Content -Encoding utf8 $path
  Assert-Throws { Read-BenchmarkBuildInfo $path } 'Reject a different classpath artifact'
  $info.runtime_classpath[0].file = $jar
  $info.runtime_classpath[0].sha256 = (Get-FileHash $jar -Algorithm SHA256).Hash

  $info | ConvertTo-Json -Depth 6 | Set-Content -Encoding utf8 $path
  [IO.File]::WriteAllText($jar, 'changed artifact')
  Assert-Throws { Read-BenchmarkBuildInfo $path } 'Reject changed artifact'
  [IO.File]::WriteAllText($jar, 'current artifact')

  $samples = Join-Path $temp 'samples.csv'
  $pendingSamples = "$samples.pending"
  $sampleRows = "scale,kind,repetition`n100,plain,1`n"
  [IO.File]::WriteAllText($pendingSamples, $sampleRows)
  [IO.File]::WriteAllText($dependency, 'changed dependency')
  Assert-Throws { Publish-BenchmarkSamples $path $pendingSamples $samples } 'Reject changed dependency before publication'
  Assert-Equal (Test-Path -LiteralPath $samples) $false 'Keep rejected samples unpublished'
  Assert-Equal ([IO.File]::ReadAllText($pendingSamples)) $sampleRows 'Keep pending samples for diagnosis'

  [IO.File]::WriteAllText($dependency, 'resolved runtime dependency')
  Publish-BenchmarkSamples $path $pendingSamples $samples
  Assert-Equal ([IO.File]::ReadAllText($samples)) $sampleRows 'Publish validated samples'
  Assert-Equal (Test-Path -LiteralPath $pendingSamples) $false 'Remove pending filename after publication'
} finally {
  Remove-Item -Recurse -Force -LiteralPath $temp
}
Write-Host "PASS: $script:checks runner validation checks."
