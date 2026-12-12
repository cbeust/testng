function Get-BenchmarkWorkingSet {
  param([Parameter(Mandatory = $true)]$Process)
  try {
    $Process.Refresh()
    $working = $Process.WorkingSet64
  } catch {
    if ($Process.HasExited) { return $null }
    throw
  }
  if ($null -eq $working) {
    if ($Process.HasExited) { return $null }
    throw 'Process memory is unavailable while the process is still running.'
  }
  return [long]$working
}

function Read-BenchmarkBuildInfo {
  param([Parameter(Mandatory = $true)][string]$Path)
  $info = Get-Content -Raw -Encoding UTF8 -LiteralPath $Path | ConvertFrom-Json
  if ($info.archive_task -ne ':testng:mergedJar') {
    throw 'Build information does not identify the TestNG mergedJar task.'
  }
  $jar = Get-Item -LiteralPath $info.archive_file
  if ((Get-FileHash -LiteralPath $jar.FullName -Algorithm SHA256).Hash -ne $info.archive_sha256) {
    throw 'The merged jar changed after Gradle wrote its build information.'
  }
  $classpath = @($info.runtime_classpath)
  if ($classpath.Count -eq 0 -or $classpath[0].file -ne $jar.FullName) {
    throw 'The runtime classpath must start with the resolved merged jar.'
  }
  foreach ($entry in $classpath) {
    if ((Get-FileHash -LiteralPath $entry.file -Algorithm SHA256).Hash -ne $entry.sha256) {
      throw "Runtime dependency changed: $($entry.file)"
    }
  }
  return $info
}

function Publish-BenchmarkSamples {
  param(
    [Parameter(Mandatory = $true)][string]$BuildInfoPath,
    [Parameter(Mandatory = $true)][string]$PendingPath,
    [Parameter(Mandatory = $true)][string]$Path
  )
  $null = Read-BenchmarkBuildInfo -Path $BuildInfoPath
  [IO.File]::Move($PendingPath, $Path)
}
