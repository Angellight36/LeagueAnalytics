# Agent guidelines

## Architecture and scope

- Build for personalized post-game analysis first. Discuss major design choices before implementing them, including JSON ingestion, derived storage, agent interfaces, and policy-compliant live features.
- Prefer Java 25 and the standard library. Implement small mechanisms directly when practical. Add a dependency when it solves a concrete problem and the tradeoff is understood.
- Favor clear, small changes that fit the existing project. Preserve the raw GZIP-compressed Riot JSON archive and keep derived data rebuildable from it. Use match IDs for match identity and PUUIDs for player identity.
- Use the `com.angellight.leagueanalytics` package prefix. Put application code under `src/main/java` and tests under `src/test/java`.

## Code and verification

- Use LF line endings for text files on Windows, Linux, and macOS. Git enforces this through `.gitattributes`.
- Give public classes short Javadocs describing their responsibility. Document methods when their public contract, state changes, or lifecycle need explanation.
- Add focused tests for meaningful behavior and likely regressions. Run `.\project.ps1 test` to verify the project and `.\project.ps1 run` when changing startup behavior.
- Keep the root TODO list short and aligned with significant open work. Use clickable absolute filesystem links when referring to workspace files in chat.
