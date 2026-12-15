#Requires -Version 7.4

param(
    [ValidateSet('build', 'run', 'test', 'server')]
    [string] $Task = 'build',
    [ValidateRange(0, 65535)]
    [int] $Port = 8080,
    [Alias('Archive')]
    [string] $ArchiveDirectory,
    [Alias('Timelines')]
    [string] $TimelineDirectory
)

$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $true

$projectJdkHome = Join-Path $PSScriptRoot '.jdk'
$projectJdkAvailable = $false
foreach ($javaExecutable in 'bin/java', 'bin/java.exe') {
    if (Test-Path -LiteralPath (Join-Path $projectJdkHome $javaExecutable) -PathType Leaf) {
        $projectJdkAvailable = $true
        break
    }
}

$windowsWrapper = Join-Path $PSScriptRoot 'gradlew.bat'
$unixWrapper = Join-Path $PSScriptRoot 'gradlew'
if ($IsWindows) {
    $gradleWrapper = $windowsWrapper
} else {
    $gradleWrapper = $unixWrapper
}

if (-not (Test-Path -LiteralPath $gradleWrapper -PathType Leaf)) {
    throw "Gradle Wrapper script not found: $gradleWrapper"
}

$javaHomeWasSet = Test-Path -LiteralPath 'Env:JAVA_HOME'
$previousJavaHome = $env:JAVA_HOME
$previousNativeArgumentPassing = $PSNativeCommandArgumentPassing

if ($Task -eq 'server' -and -not $projectJdkAvailable) {
    throw "The project JDK was not found under '$projectJdkHome'. Install Java 25 there before starting the server."
}

if ($Task -ne 'server' -and ($PSBoundParameters.ContainsKey('Port') -or $PSBoundParameters.ContainsKey('ArchiveDirectory') -or $PSBoundParameters.ContainsKey('TimelineDirectory'))) {
    throw 'The -Port, -ArchiveDirectory, and -TimelineDirectory parameters are only available with the server task.'
}

$locationPushed = $false
try {
    if ($projectJdkAvailable) {
        $env:JAVA_HOME = $projectJdkHome
    }

    $gradleTaskArguments = @($Task)
    if ($Task -eq 'server') {
        $applicationArguments = @('server')
        if ($PSBoundParameters.ContainsKey('ArchiveDirectory')) {
            if ([string]::IsNullOrWhiteSpace($ArchiveDirectory)) {
                throw 'The -ArchiveDirectory value cannot be empty.'
            }
            $escapedArchiveDirectory = $ArchiveDirectory.Replace("'", "\'")
            $quotedArchiveDirectory = "'" + $escapedArchiveDirectory + "'"
            $applicationArguments += @('--archive', $quotedArchiveDirectory)
        }
        if ($PSBoundParameters.ContainsKey('TimelineDirectory')) {
            if ([string]::IsNullOrWhiteSpace($TimelineDirectory)) {
                throw 'The -TimelineDirectory value cannot be empty.'
            }
            $escapedTimelineDirectory = $TimelineDirectory.Replace("'", "\'")
            $quotedTimelineDirectory = "'" + $escapedTimelineDirectory + "'"
            $applicationArguments += @('--timelines', $quotedTimelineDirectory)
        }
        $applicationArguments += @('--port', $Port.ToString([Globalization.CultureInfo]::InvariantCulture))
        $gradleRunArguments = '--args=' + ($applicationArguments -join ' ')
        $gradleTaskArguments = @('run', $gradleRunArguments)
    }

    Push-Location -LiteralPath $PSScriptRoot
    $locationPushed = $true
    if ($Task -eq 'server') {
        $PSNativeCommandArgumentPassing = 'Standard'
    }
    & $gradleWrapper --project-cache-dir (Join-Path $PSScriptRoot 'build/gradle-cache') --console=plain @gradleTaskArguments
} finally {
    $PSNativeCommandArgumentPassing = $previousNativeArgumentPassing
    if ($locationPushed) {
        Pop-Location
    }
    if ($projectJdkAvailable) {
        if ($javaHomeWasSet) {
            $env:JAVA_HOME = $previousJavaHome
        } else {
            Remove-Item -LiteralPath 'Env:JAVA_HOME' -ErrorAction SilentlyContinue
        }
    }
}
