#Requires -Version 7.4

param(
    [ValidateSet('build', 'run', 'test')]
    [string] $Task = 'build'
)

$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $true

$jdkHome = Join-Path $PSScriptRoot '.jdk'
if (-not (Test-Path -LiteralPath $jdkHome -PathType Container)) {
    $jdkHome = $env:JAVA_HOME
}

$javac = 'javac'
$java = 'java'
if ($jdkHome) {
    $javac = Join-Path $jdkHome 'bin/javac'
    $java = Join-Path $jdkHome 'bin/java'
}

$buildDirectory = Join-Path $PSScriptRoot 'build'
$buildItem = New-Item -Path $buildDirectory -ItemType Directory -Force
if ($buildItem.Attributes -band [IO.FileAttributes]::ReparsePoint) {
    throw "The build directory must be inside the project: $buildDirectory"
}

function Compile-JavaSources {
    param(
        [string] $SourceDirectory,
        [string] $OutputDirectory,
        [string] $Classpath
    )

    $sources = @(
        Get-ChildItem -LiteralPath $SourceDirectory -Filter '*.java' -File -Recurse |
            Select-Object -ExpandProperty FullName
    )

    if (Test-Path -LiteralPath $OutputDirectory) {
        $output = Get-Item -LiteralPath $OutputDirectory -Force
        if ($output.Parent.FullName -ne $buildItem.FullName -or $output.Attributes -band [IO.FileAttributes]::ReparsePoint) {
            throw "Unexpected compiler output directory: $OutputDirectory"
        }
        Remove-Item -LiteralPath $output.FullName -Recurse -Force
    }

    New-Item -Path $OutputDirectory -ItemType Directory | Out-Null
    & $javac --release 25 -encoding UTF-8 -classpath $Classpath -d $OutputDirectory @sources
}

$mainClasses = Join-Path $buildDirectory 'classes'
$testClasses = Join-Path $buildDirectory 'test-classes'
Compile-JavaSources (Join-Path $PSScriptRoot 'src/main/java') $mainClasses $mainClasses

switch ($Task) {
    'run' {
        & $java -classpath $mainClasses com.angellight.leagueanalytics.LeagueAnalytics
    }
    'test' {
        Compile-JavaSources (Join-Path $PSScriptRoot 'src/test/java') $testClasses $mainClasses
        $classpath = $mainClasses, $testClasses -join [IO.Path]::PathSeparator
        & $java -classpath $classpath com.angellight.leagueanalytics.LeagueAnalyticsSmokeTest
    }
}
