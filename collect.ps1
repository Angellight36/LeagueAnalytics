param(
    [string]$RiotId
)

$ErrorActionPreference = 'Stop'
$keyPath = Join-Path $PSScriptRoot 'riot_api_key.txt'
$collector = Join-Path $PSScriptRoot 'riot_archive_windows.py'
$archive = Join-Path $PSScriptRoot 'riot_data'

if (-not (Test-Path -LiteralPath $keyPath -PathType Leaf)) {
    throw "Create $keyPath and paste your Riot API key into it."
}
if (-not (Test-Path -LiteralPath $collector -PathType Leaf)) {
    throw "Collector not found: $collector"
}

$key = (Get-Content -LiteralPath $keyPath -Raw).Trim()
if ($key -notmatch '^RGAPI-[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}$') {
    throw 'riot_api_key.txt must contain a valid Riot API key and nothing else.'
}

$python = (Get-Command python -CommandType Application -ErrorAction Stop | Select-Object -First 1).Source
$previousKey = [Environment]::GetEnvironmentVariable('RIOT_API_KEY', 'Process')
$collectorArgs = @($collector, '--output', $archive)
if ($RiotId) {
    $collectorArgs += @('--riot-id', $RiotId)
}

try {
    $env:RIOT_API_KEY = $key
    & $python @collectorArgs
    $result = $LASTEXITCODE
}
finally {
    [Environment]::SetEnvironmentVariable('RIOT_API_KEY', $previousKey, 'Process')
}
exit $result
