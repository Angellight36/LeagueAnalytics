# Agent guidelines

## Architecture and scope

- Build for personalized post-game analysis first. Discuss major design choices before implementing them, including JSON ingestion, derived storage, agent interfaces, and policy-compliant live features.
- Prefer Java 25 and Gradle with the Groovy DSL. Declare dependencies in `build.gradle` and let the Gradle Wrapper select the project build version. Jackson Databind is the only approved application runtime dependency. Discuss additions before introducing any other runtime dependency.
- Prefer the Java standard library. Implement small mechanisms directly when practical. Add a dependency when it solves a concrete problem and the tradeoff is understood.
- Favor clear, small changes that fit the existing project. Preserve the raw GZIP-compressed Riot JSON archive and keep derived data rebuildable from it. Use match IDs for match identity and PUUIDs for player identity.
- Use the `com.angellight.leagueanalytics` package prefix. Put application code under `src/main/java` and tests under `src/test/java`.

## Code and verification

- Use LF line endings for text files on Windows, Linux, and macOS. Git enforces this through `.gitattributes`.
- Give public classes short Javadocs describing their responsibility. Document methods when their public contract, state changes, or lifecycle need explanation.
- Add focused tests for meaningful behavior and likely regressions. Run `.\project.ps1 test` to verify the project and `.\project.ps1 run` when changing startup behavior.
- Keep the root TODO list short and aligned with significant open work. Use clickable absolute filesystem links when referring to workspace files in chat.

### Technical debt

Prefer resolving identified correctness issues, architectural inconsistencies, and unnecessary implementation complexity when they are discovered.

Do not knowingly defer small, well-understood fixes merely because the current dataset or application scale makes their consequences insignificant.

Distinguish preventative maintenance from speculative optimization. Avoid engineering solutions for problems that have not been established, but address known problems before building additional functionality on top of them.