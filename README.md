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

Run the commands from this folder in PowerShell. The script uses the JDK in `.jdk/` when present or the JDK selected by `JAVA_HOME`. Server startup requires the project-local `.jdk/` installation and sets `JAVA_HOME` only for the Gradle process; it does not change system or user environment variables. Other script tasks can use `JAVA_HOME` when `.jdk/` is absent. A Windows ZIP is available from [Eclipse Temurin 25](https://adoptium.net/temurin/releases/?os=windows&arch=x64&package=jdk&version=25). Direct Gradle Wrapper use also requires Gradle to be able to find a compatible JDK.

For shorter commands in the current PowerShell session, dot-source the optional command helpers:

```powershell
. .\commands.ps1
build
test
run
server
server -Port 8081
```

The helpers remain available until that PowerShell session closes. `server` also accepts `-ArchiveDirectory` (or `-Archive`) as supported by `project.ps1`.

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

The Java loader explicitly maps shared match metadata and participant attributes from Riot's match JSON. Persistent players are canonicalized by PUUID. Riot's literal `BOT` PUUID is preserved on each participant but receives a match-local identity scoped by match ID and participant ID, so bot participations do not form cross-match player relationships or appear in persistent-player summaries. The loader reports persistent player counts separately from BOT participation counts. It loads timelines separately and attaches each valid timeline to its already registered match.

## Data Dragon archive

The application reads compressed definition files from `riot_data/datadragon`. It uses `versions.json.gz` to order published versions and `patch_map.json.gz` for exact Riot game-version mappings. Only version directories present locally are loaded; missing patch targets remain unresolved rather than being replaced with a nearby version. The loader does not download or modify archive files.

Each loaded `GameVersion` contains champion, item, and rune definitions. Numeric IDs identify canonical entities across versions; each version has its own definition object. Optional attributes preserve absent values separately from present empty strings, empty collections, and numeric zero. Item component and upgrade IDs retain source order and repetition, and their definitions resolve only within the same version.

Matches resolve their original Riot game-version string only through the archived patch map. Participants expose the champion definition, seven final inventory-slot definitions, and selected rune definitions from that exact Data Dragon version. Empty or unavailable definitions remain empty; no nearest-version fallback is used. Rune styles, selection values, stat shards, and explicit zero rune IDs are retained from match data.

The application reports loaded version names, identity and definition counts, unresolved references, rejected files, and Data Dragon loading time. `champion.json.gz`, `item.json.gz`, and `runesReforged.json.gz` are read from each version's `en_US` directory.

## Timeline archive

The application reads `riot_data/timelines/*.json.gz` after registering matches. `MatchDataset` validates the match ID, game ID, end-of-game result, participant IDs, and any participant PUUIDs before attaching a single timeline. Timeline metadata PUUIDs are kept as their own source list; Riot's archive includes aborted matches with metadata PUUIDs but no gameplay participants, and bot matches where the metadata list omits bot IDs.

`MatchTimeline` owns its match link, participant references, source metadata, and ordered frames. Frames preserve elapsed milliseconds, optional participant-frame maps, and optional event lists. Participant snapshots link to the canonical `Participant` for that match. Events retain their type, elapsed and real timestamps, and all source fields in recursively immutable Java values, including nested arrays, objects, nulls, zeroes, and unfamiliar fields. Positive event actor IDs link to canonical participants when present in that match; zero IDs and unresolved references remain visible in the original fields, and the loader reports unresolved positive IDs. A zero frame interval and a null participant-frame map on an aborted timeline are preserved as supplied.

For a custom match archive, the application looks for a sibling directory named `timelines`. Set `--timelines <directory>` to choose another location. If the timeline directory is unavailable, the application reports that no timelines were loaded. The timeline report includes files, frames, participant frames, events, unresolved positive actor references, rejected files, and elapsed time.

## HTTP object explorer

Start the read-only explorer on `127.0.0.1:8080` after loading the default match archive. `project.ps1` selects the local Java 25 installation so this works from a regular PowerShell session without a preconfigured Java environment:

```powershell
.\project.ps1 server
```

Use `Ctrl+C` to stop it. A different archive and port can be selected explicitly. Paths containing spaces are supported:

```powershell
.\project.ps1 server -ArchiveDirectory "C:\path\to\match archive" -Port 8081
```

HTML routes include `/`, `/players`, `/players/{puuid}`, `/bot-identities/{matchId}/{participantId}`, `/matches`, `/matches/{matchId}`, `/matches/{matchId}/participants/{participantId}`, `/matches/{matchId}/timeline`, `/matches/{matchId}/timeline/frames/{index}`, `/datadragon`, `/datadragon/versions/{version}`, `/champions/{id}`, `/champions/{id}/definitions/{version}`, `/items/{id}`, `/items/{id}/definitions/{version}`, `/runes/{id}`, and `/runes/{id}/definitions/{version}`. The `/champions`, `/items`, `/runes`, and `/datadragon/versions` routes list their respective collections. Bot identity routes are scoped by match and participant ID; the persistent player directory excludes them. The explorer links canonical identities, version-specific definitions, timeline frames, participant snapshots, and same-version item recipes without recursively serializing domain objects. Search the player directory with `?q=` using a Riot ID or PUUID. Collections accept `?page=` and `?pageSize=`; the default page size is 25 and the maximum is 100. Equivalent read-only JSON routes use the same paths under `/api/`.

The explorer keeps the loaded `MatchDataset` for its lifetime. It renders relationships as links to canonical domain objects, inspects only public zero-argument accessors on the recognized model classes and record components, and treats unrecognized JVM values as opaque. It binds to the loopback address and exposes no mutation route.

Dedicated HTML pages present players, matches, participants, timelines, and Data Dragon identities and definitions with readable labels, breadcrumbs, and named references. Match participants are grouped by recorded team or subteam, which lets Arena placement results remain distinct from wins and losses. Player histories and timeline frames are paginated. Data Dragon version pages list their exact champion, item, and rune definitions; item recipe links stay on that definition's version and preserve repeated components. The display follows the browser's light or dark theme preference, and the detailed inspector remains available in a collapsed section on each dedicated page. The JSON API uses the same canonical routes and object relationships as before.

Data Dragon descriptions retain a small allowlist of formatting tags; source attributes and unsupported markup are escaped. The explorer does not load external assets or services. The current local archive contains compressed JSON but no champion, item, or rune image assets, so pages remain complete without icons.

```text
src/main/java/           Application sources
src/test/java/           Java tests
build/                   Compiled classes, reports, and Gradle cache
gradlew, gradlew.bat      Gradle Wrapper entry points
gradle/wrapper/           Pinned Gradle distribution
build.gradle             Gradle Groovy build and dependency configuration
settings.gradle          Gradle project name
project.ps1              Build, run, test, and server entry points
commands.ps1             Optional current-session PowerShell functions
riot_archive_windows.py  Existing Python collector
riot_data/
  accounts/
  matches/
  timelines/
  datadragon/
```

## Riot archive

Match and timeline files contain the original Riot API JSON responses compressed with GZIP. The archive is shared across tracked accounts. Match IDs identify and deduplicate matches, and PUUIDs identify persistent players; the literal `BOT` PUUID is scoped to each match participation. Keep the raw archive as the source of truth so any future derived data, indexes, and caches can be rebuilt.

Jackson Databind 3.3.0 is the only application runtime dependency. JUnit Jupiter is used for tests only. VS Code imports the Gradle project and dependencies through the Wrapper. Git ignores the archive, the local JDK, build output, and common credential files. The existing Python collector reads `RIOT_API_KEY` from its environment or prompts for it. The Java build and tests run without an API key or the archive.
