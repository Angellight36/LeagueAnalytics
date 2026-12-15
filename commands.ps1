#Requires -Version 7.4

$LeagueAnalyticsLauncherPath = Join-Path $PSScriptRoot 'project.ps1'

function build {
    & $LeagueAnalyticsLauncherPath build
}

function test {
    & $LeagueAnalyticsLauncherPath test
}

function run {
    & $LeagueAnalyticsLauncherPath run
}

function server {
    & $LeagueAnalyticsLauncherPath server @args
}
