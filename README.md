# League of Legends Analytics Engine

A Java project for personalized post-game analysis. The aim is to study players, champions, builds, matchups, playstyles, and historical performance, then use Riot timelines to reconstruct how games developed. Structured tools for external agents and any policy-compliant live features are later work.

The current application prints a startup message. A smoke test exercises the same entry point.

## Build, run, and test

Use JDK 25 and PowerShell 7.4 or newer. The build targets Java 25 and uses the JDK for compilation and testing.

```powershell
.\project.ps1 build
.\project.ps1 run
.\project.ps1 test
```

Run the commands from this folder in PowerShell. The script uses the JDK in `.jdk/` when present, then checks `JAVA_HOME`, then uses the Java tools on `PATH`. On a fresh checkout, set `JAVA_HOME` to a JDK 25 installation or extract a JDK into `.jdk/` with its `bin` directory directly inside. A Windows ZIP is available from [Eclipse Temurin 25](https://adoptium.net/temurin/releases/?os=windows&arch=x64&package=jdk&version=25).

The local VS Code workspace settings select the project JDK and include both source folders.

```text
src/main/java/           Application sources
src/test/java/           Java smoke test
build/                   Generated class files
project.ps1              Build, run, and test commands
riot_archive_windows.py  Existing Python collector
riot_data/
  accounts/
  matches/
  timelines/
```

## Riot archive

Match and timeline files contain the original Riot API JSON responses compressed with GZIP. The archive is shared across tracked accounts. Match IDs identify and deduplicate matches, and PUUIDs identify players. Keep the raw archive as the source of truth so any future derived data, indexes, and caches can be rebuilt.

Git ignores the archive, the local JDK, build output, and common credential files. The existing Python collector reads `RIOT_API_KEY` from its environment or prompts for it. The Java build and smoke test run without an API key or the archive.
