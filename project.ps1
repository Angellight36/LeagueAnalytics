#Requires -Version 7.4

param(
    [ValidateSet('build', 'run', 'test')]
    [string] $Task = 'build'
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
try {
    if ($projectJdkAvailable) {
        $env:JAVA_HOME = $projectJdkHome
    }

    Push-Location -LiteralPath $PSScriptRoot
    & $gradleWrapper --project-cache-dir (Join-Path $PSScriptRoot 'build/gradle-cache') --console=plain $Task
} finally {
    Pop-Location
    if ($projectJdkAvailable) {
        if ($javaHomeWasSet) {
            $env:JAVA_HOME = $previousJavaHome
        } else {
            Remove-Item -LiteralPath 'Env:JAVA_HOME' -ErrorAction SilentlyContinue
        }
    }
}
