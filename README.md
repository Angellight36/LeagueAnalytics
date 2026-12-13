# League of Legends Analytics Engine

A Java project for personalized post-game analysis. The aim is to study players, champions, builds, matchups, playstyles, and historical performance, then use Riot timelines to reconstruct how games developed. Structured tools for external agents and any policy-compliant live features are later work.

The application summary and compressed match ingestion have JUnit coverage. The Jackson test verifies parsing and serialization when input comes directly from a GZIPInputStream.

## Build, run, and test

Use JDK 25 and PowerShell 7.4 or newer. The Gradle Wrapper selects Gradle 9.9.4, compiles for Java 25, and runs the JUnit tests. The first command downloads the Gradle distribution and declared dependencies.

```powershell
.\project.ps1 build
.\project.ps1 run
.\project.ps1 test
```

Run the commands from this folder in PowerShell. The script uses the JDK in `.jdk/` when present or the JDK selected by `JAVA_HOME`. On a fresh checkout, set `JAVA_HOME` to a JDK 25 installation. A Windows ZIP is available from [Eclipse Temurin 25](https://adoptium.net/temurin/releases/?os=windows&arch=x64&package=jdk&version=25). The Gradle Wrapper scripts also support direct use with `gradlew.bat` on Windows and `./gradlew` on macOS and Linux.

The local VS Code workspace settings select the project JDK and include both source folders.

The application loads direct `*.json.gz` match files from `riot_data/matches` by default. It prints archive totals and the number of rejected files. To look up a Riot ID using the default archive, run:

```powershell
.\gradlew.bat run --args="--player Angellight36#DARK"
```

For a different archive, pass its path first and the Riot ID second:

```powershell
.\gradlew.bat run --args="C:\path\to\match-archive Angellight36#DARK"
```

Player summaries include all recorded participations for queue and champion counts, K/D/A, and gold totals. Win/loss and win rate use only completed CLASSIC, ARAM, URF, and SWIFTPLAY records with a team ID, no placement, and a recorded win value. Arena placements, aborted records, and other inapplicable records are listed separately. If a PUUID is reused for multiple participant rows in one match, the application reports that identity ambiguity and skips its aggregate summary.

The Java loader explicitly maps shared match metadata and the initial participant attributes from Riot's match JSON. Timeline files and Data Dragon metadata are not loaded yet.

## HTTP object explorer

Start the read-only explorer on `127.0.0.1:8080` after loading the default match archive:

```powershell
.\gradlew.bat run --args="server"
```

Use `Ctrl+C` to stop it. A different archive and port can be selected explicitly:

```powershell
.\gradlew.bat run --args="server --archive C:\path\to\match-archive --port 8081"
```

HTML routes are `/`, `/players`, `/players/{puuid}`, `/matches`, `/matches/{matchId}`, and `/matches/{matchId}/participants/{participantId}`. Search the player directory with `?q=` using a Riot ID or PUUID. Collections accept `?page=` and `?pageSize=`; the default page size is 25 and the maximum is 100. Equivalent read-only JSON routes use the same paths under `/api/`.

The explorer keeps the loaded `MatchDataset` for its lifetime. It renders relationships as links to canonical domain objects, inspects only public zero-argument accessors on the recognized model classes and record components, and treats unrecognized JVM values as opaque. It binds to the loopback address and exposes no mutation route.

```text
src/main/java/           Application sources
src/test/java/           Java tests
build/                   Compiled classes, reports, and Gradle cache
gradlew, gradlew.bat      Gradle Wrapper entry points
gradle/wrapper/           Pinned Gradle distribution
build.gradle             Gradle Groovy build and dependency configuration
settings.gradle          Gradle project name
project.ps1              Build, run, and test entry points
riot_archive_windows.py  Existing Python collector
riot_data/
  accounts/
  matches/
  timelines/
```

## Riot archive

Match and timeline files contain the original Riot API JSON responses compressed with GZIP. The archive is shared across tracked accounts. Match IDs identify and deduplicate matches, and PUUIDs identify players. Keep the raw archive as the source of truth so any future derived data, indexes, and caches can be rebuilt.

Jackson Databind 3.3.0 is the only application runtime dependency. JUnit Jupiter is used for tests only. VS Code imports the Gradle project and dependencies through the Wrapper. Git ignores the archive, the local JDK, build output, and common credential files. The existing Python collector reads `RIOT_API_KEY` from its environment or prompts for it. The Java build and tests run without an API key or the archive.
