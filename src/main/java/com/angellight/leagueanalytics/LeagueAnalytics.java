package com.angellight.leagueanalytics;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

import com.angellight.leagueanalytics.archive.DataDragonArchiveLoader;
import com.angellight.leagueanalytics.archive.MatchArchiveLoader;
import com.angellight.leagueanalytics.archive.MatchArchiveLoader.LoadReport;
import com.angellight.leagueanalytics.archive.MatchArchiveLoader.RejectedFile;
import com.angellight.leagueanalytics.archive.TimelineArchiveLoader;
import com.angellight.leagueanalytics.http.ObjectExplorerServer;
import com.angellight.leagueanalytics.model.DataDragonDataset;
import com.angellight.leagueanalytics.model.ItemDefinition;
import com.angellight.leagueanalytics.model.Match;
import com.angellight.leagueanalytics.model.MatchDataset;
import com.angellight.leagueanalytics.model.Participant;
import com.angellight.leagueanalytics.model.Player;
import com.angellight.leagueanalytics.model.RuneDefinition;

/** Runs archive summaries or hosts the read-only local object explorer. */
public final class LeagueAnalytics {
    private static final Path DEFAULT_ARCHIVE = Path.of("riot_data", "matches");
    private static final Path DEFAULT_TIMELINES_ARCHIVE = Path.of("riot_data", "timelines");
    private static final Path DEFAULT_DATADRAGON_ARCHIVE = Path.of("riot_data", "datadragon");
    private static final int DEFAULT_HTTP_PORT = 8080;
    private static final Set<String> CONVENTIONAL_GAME_MODES = Set.of("CLASSIC", "ARAM", "URF", "SWIFTPLAY");

    private LeagueAnalytics() {
    }

    /**
     * Loads the archive for a summary or accepts {@code server [--archive path] [--port port]}.
     * Summary mode also accepts {@code [archive-directory] [Riot-ID]} or {@code --player Riot-ID}.
     */
    public static void main(String[] args) throws IOException {
        if (args.length > 0 && args[0].equals("server")) {
            runServer(parseServerArguments(args), loadDataDragon());
            return;
        }

        LaunchOptions options = parseArguments(args);
        DataDragonDataset dataDragonDataset = loadDataDragon();
        MatchDataset dataset = new MatchDataset(dataDragonDataset);
        LoadReport report = new MatchArchiveLoader().load(options.archiveDirectory(), dataset);
        TimelineArchiveLoader.LoadReport timelineReport = loadTimelines(options.timelineDirectory(), dataset);

        printArchiveSummary(dataset, report);
        printTimelineSummary(timelineReport);
        if (options.riotId().isPresent()) {
            printPlayerSummary(dataset, options.riotId().orElseThrow());
        }
    }

    private static void runServer(ServerOptions options, DataDragonDataset dataDragonDataset) throws IOException {
        MatchDataset dataset = new MatchDataset(dataDragonDataset);
        LoadReport report = new MatchArchiveLoader().load(options.archiveDirectory(), dataset);
        TimelineArchiveLoader.LoadReport timelineReport = loadTimelines(options.timelineDirectory(), dataset);
        printArchiveSummary(dataset, report);
        printTimelineSummary(timelineReport);

        ObjectExplorerServer server = new ObjectExplorerServer(dataset, dataDragonDataset, options.port());
        server.start();
        System.out.println("Object explorer listening at http://127.0.0.1:" + server.port() + "/");
        System.out.println("JSON API available under http://127.0.0.1:" + server.port() + "/api/");
        System.out.println("Press Ctrl+C to stop the server.");
    }

    private static DataDragonDataset loadDataDragon() throws IOException {
        DataDragonArchiveLoader.LoadResult result = new DataDragonArchiveLoader().load(DEFAULT_DATADRAGON_ARCHIVE);
        DataDragonArchiveLoader.LoadReport report = result.report();
        System.out.println("Data Dragon files discovered: " + report.filesDiscovered());
        System.out.println("Data Dragon versions loaded: " + report.loadedVersions().size());
        System.out.println("Loaded versions: " + String.join(", ", report.loadedVersions()));
        System.out.println("Champion identities / definitions: " + report.championIdentities()
                + " / " + report.championDefinitions());
        System.out.println("Item identities / definitions: " + report.itemIdentities()
                + " / " + report.itemDefinitions());
        System.out.println("Rune identities / definitions: " + report.runeIdentities()
                + " / " + report.runeDefinitions());
        System.out.println("Unresolved Data Dragon references: " + report.unresolvedReferences().size());
        for (DataDragonArchiveLoader.UnresolvedReference reference : report.unresolvedReferences()) {
            System.out.println("  " + reference.source() + " -> " + reference.target());
        }
        System.out.println("Rejected Data Dragon files: " + report.rejectedFiles().size());
        for (DataDragonArchiveLoader.RejectedFile rejectedFile : report.rejectedFiles()) {
            System.out.println("  " + rejectedFile.fileName() + ": " + rejectedFile.reason());
        }
        System.out.printf(
                Locale.ROOT,
                "Data Dragon loading time: %.3f seconds%n",
                report.elapsed().toNanos() / 1_000_000_000.0);
        return result.dataset();
    }

    private static TimelineArchiveLoader.LoadReport loadTimelines(Path archiveDirectory, MatchDataset dataset)
            throws IOException {
        if (!Files.isDirectory(archiveDirectory)) {
            System.out.println("Timeline archive directory is unavailable; no timelines loaded: " + archiveDirectory);
            return new TimelineArchiveLoader.LoadReport(0, 0, 0, 0, 0, List.of(), List.of(), Duration.ZERO);
        }
        return new TimelineArchiveLoader().load(archiveDirectory, dataset);
    }

    private static ServerOptions parseServerArguments(String[] args) {
        Path archiveDirectory = DEFAULT_ARCHIVE;
        Path timelineDirectory = DEFAULT_TIMELINES_ARCHIVE;
        int port = DEFAULT_HTTP_PORT;
        boolean archiveSpecified = false;
        boolean timelinesSpecified = false;
        boolean portSpecified = false;
        for (int index = 1; index < args.length; index++) {
            String argument = args[index];
            if (argument.equals("--archive")) {
                if (archiveSpecified || index + 1 == args.length) {
                    throw serverUsage();
                }
                archiveDirectory = Path.of(args[++index]);
                archiveSpecified = true;
            } else if (argument.equals("--timelines")) {
                if (timelinesSpecified || index + 1 == args.length) {
                    throw serverUsage();
                }
                timelineDirectory = Path.of(args[++index]);
                timelinesSpecified = true;
            } else if (argument.equals("--port")) {
                if (portSpecified || index + 1 == args.length) {
                    throw serverUsage();
                }
                port = parsePort(args[++index]);
                portSpecified = true;
            } else {
                throw serverUsage();
            }
        }
        if (archiveSpecified && !timelinesSpecified) {
            timelineDirectory = archiveDirectory.resolveSibling("timelines");
        }
        return new ServerOptions(archiveDirectory, timelineDirectory, port);
    }

    private static int parsePort(String value) {
        try {
            int port = Integer.parseInt(value);
            if (port >= 0 && port <= 65_535) {
                return port;
            }
        } catch (NumberFormatException exception) {
            throw serverUsage();
        }
        throw serverUsage();
    }

    private static IllegalArgumentException serverUsage() {
        return new IllegalArgumentException(
                "Usage: LeagueAnalytics server [--archive match-archive-directory] [--timelines timeline-directory] [--port 0-65535]");
    }

    private static LaunchOptions parseArguments(String[] args) {
        Path archiveDirectory = DEFAULT_ARCHIVE;
        Path timelineDirectory = DEFAULT_TIMELINES_ARCHIVE;
        Optional<String> riotId = Optional.empty();
        boolean archiveSpecified = false;
        boolean timelinesSpecified = false;
        for (int index = 0; index < args.length; index++) {
            String argument = args[index];
            if (argument.equals("--player")) {
                if (riotId.isPresent() || index + 1 == args.length) {
                    throw launchUsage();
                }
                riotId = Optional.of(args[++index]);
            } else if (argument.equals("--timelines")) {
                if (timelinesSpecified || index + 1 == args.length) {
                    throw launchUsage();
                }
                timelineDirectory = Path.of(args[++index]);
                timelinesSpecified = true;
            } else if (argument.startsWith("--")) {
                throw launchUsage();
            } else if (!archiveSpecified) {
                archiveDirectory = Path.of(argument);
                archiveSpecified = true;
            } else if (riotId.isEmpty()) {
                riotId = Optional.of(argument);
            } else {
                throw launchUsage();
            }
        }
        if (archiveSpecified && !timelinesSpecified) {
            timelineDirectory = archiveDirectory.resolveSibling("timelines");
        }
        return new LaunchOptions(archiveDirectory, timelineDirectory, riotId);
    }

    private static IllegalArgumentException launchUsage() {
        return new IllegalArgumentException(
                "Usage: LeagueAnalytics [match-archive-directory] [Riot-ID] [--timelines timeline-directory] | --player Riot-ID [--timelines timeline-directory]");
    }

    private static void printTimelineSummary(TimelineArchiveLoader.LoadReport report) {
        System.out.println("Timeline files discovered: " + report.filesDiscovered());
        System.out.println("Successfully loaded timelines: " + report.successfullyLoadedTimelines());
        System.out.println("Timeline frames: " + report.frames());
        System.out.println("Participant frames: " + report.participantFrames());
        System.out.println("Timeline events: " + report.events());
        System.out.println("Unresolved event participant references: "
                + report.unresolvedParticipantReferences().size());
        for (TimelineArchiveLoader.UnresolvedParticipantReference reference
                : report.unresolvedParticipantReferences().stream().limit(20).toList()) {
            System.out.println("  " + reference.matchId() + " frame " + reference.frameIndex()
                    + " event " + reference.eventIndex() + " " + reference.fieldName()
                    + " -> participant " + reference.participantId());
        }
        if (report.unresolvedParticipantReferences().size() > 20) {
            System.out.println("  ... " + (report.unresolvedParticipantReferences().size() - 20) + " more");
        }
        System.out.println("Rejected timeline files: " + report.rejectedFiles().size());
        for (TimelineArchiveLoader.RejectedFile rejectedFile : report.rejectedFiles()) {
            System.out.println("  " + rejectedFile.fileName() + ": " + rejectedFile.reason());
        }
        System.out.printf(Locale.ROOT, "Timeline loading time: %.3f seconds%n",
                report.elapsed().toNanos() / 1_000_000_000.0);
    }

    private static void printArchiveSummary(MatchDataset dataset, LoadReport report) {
        System.out.println("Match files discovered: " + report.filesDiscovered());
        System.out.println("Successfully loaded matches: " + report.successfullyLoadedMatches());
        System.out.println("Completed matches: " + report.completedMatches());
        System.out.println("Aborted matches: " + report.abortedMatches());
        System.out.println("Persistent players: " + report.persistentPlayers());
        System.out.println("BOT participants: " + report.botParticipants());
        System.out.println("Total participants: " + report.totalParticipants());
        printDefinitionLinkSummary(dataset);
        System.out.println("Rejected files: " + report.rejectedFiles().size());
        for (RejectedFile rejectedFile : report.rejectedFiles()) {
            System.out.println("  " + rejectedFile.fileName() + ": " + rejectedFile.reason());
        }
        System.out.printf(Locale.ROOT, "Total loading time: %.3f seconds%n", report.elapsed().toNanos() / 1_000_000_000.0);
    }

    private static void printDefinitionLinkSummary(MatchDataset dataset) {
        int resolvedMatches = 0;
        int resolvedChampions = 0;
        int totalChampions = 0;
        int resolvedItems = 0;
        int totalItems = 0;
        int resolvedRunes = 0;
        int totalRunes = 0;
        int zeroRuneSelections = 0;
        int missingRuneIds = 0;
        List<String> unresolved = new ArrayList<>();
        for (Match match : dataset.matches()) {
            if (match.dataDragonVersion().isPresent()) {
                resolvedMatches++;
            } else {
                unresolved.add(match.matchId() + " gameVersion=" + match.gameVersion());
            }
            for (Participant participant : match.participants()) {
                totalChampions++;
                if (participant.championDefinition().isPresent()) {
                    resolvedChampions++;
                } else {
                    unresolved.add(match.matchId() + " participant=" + participant.participantId()
                            + " championId=" + participant.championId());
                }
                List<Optional<ItemDefinition>> itemDefinitions = participant.itemDefinitions();
                for (int slot = 0; slot < participant.inventorySlots().size(); slot++) {
                    int itemId = participant.inventorySlots().get(slot);
                    if (itemId == 0) {
                        continue;
                    }
                    totalItems++;
                    if (itemDefinitions.get(slot).isPresent()) {
                        resolvedItems++;
                    } else {
                        unresolved.add(match.matchId() + " participant=" + participant.participantId()
                                + " itemId=" + itemId);
                    }
                }
                List<Optional<RuneDefinition>> runeDefinitions = participant.runeDefinitions();
                int runeIndex = 0;
                for (Participant.RuneStyle style : participant.perks().flatMap(Participant.Perks::styles)
                        .orElse(List.of())) {
                    for (Participant.RuneSelection selection : style.selections().orElse(List.of())) {
                        Optional<RuneDefinition> definition = runeDefinitions.get(runeIndex++);
                        if (selection.runeId().isEmpty()) {
                            missingRuneIds++;
                        } else if (selection.runeId().getAsInt() == 0) {
                            zeroRuneSelections++;
                        } else {
                            totalRunes++;
                            if (definition.isPresent()) {
                                resolvedRunes++;
                            } else {
                                unresolved.add(match.matchId() + " participant=" + participant.participantId()
                                        + " runeId=" + selection.runeId().getAsInt());
                            }
                        }
                    }
                }
            }
        }
        System.out.println("Matches with exact Data Dragon versions: " + resolvedMatches + "/" + dataset.matches().size());
        System.out.println("Participant champion definitions: " + resolvedChampions + "/" + totalChampions);
        System.out.println("Final inventory item definitions: " + resolvedItems + "/" + totalItems);
        System.out.println("Selected rune definitions: " + resolvedRunes + "/" + totalRunes);
        System.out.println("Rune selections recorded with zero IDs: " + zeroRuneSelections);
        System.out.println("Rune selections with missing IDs: " + missingRuneIds);
        if (!unresolved.isEmpty()) {
            System.out.println("Unresolved match-to-definition references: " + unresolved.size());
            unresolved.stream().limit(20).forEach(reference -> System.out.println("  " + reference));
            if (unresolved.size() > 20) {
                System.out.println("  ... " + (unresolved.size() - 20) + " more");
            }
        }
    }

    private static void printPlayerSummary(MatchDataset dataset, String requestedRiotId) {
        String[] riotIdParts = splitRiotId(requestedRiotId);
        List<Player> matches = findPlayers(dataset, riotIdParts[0], riotIdParts[1]);
        if (matches.isEmpty()) {
            System.out.println("Player lookup: no recorded Riot ID matches " + requestedRiotId);
            return;
        }
        if (matches.size() > 1) {
            System.out.println("Player lookup: Riot ID " + requestedRiotId + " maps to " + matches.size()
                    + " different PUUIDs; select a unique historical Riot ID.");
            return;
        }

        Player player = matches.getFirst();
        String latestRiotId = latestRiotId(player);
        System.out.println();
        System.out.println("Player lookup: " + requestedRiotId);
        System.out.println("Latest known Riot ID: " + latestRiotId);
        System.out.println("Total recorded participation count: " + player.participants().size());

        if (hasRepeatedMatchParticipation(player.participants())) {
            System.out.println("Player statistics unavailable: this PUUID identifies multiple participant records in at least one match.");
            return;
        }

        printMatchCounts(player.participants());
        printChampionCounts(player.participants());
        printAllParticipationTotals(player.participants());
        printWinLossSummary(player.participants());
    }

    private static String[] splitRiotId(String riotId) {
        int separator = riotId.lastIndexOf('#');
        if (separator <= 0 || separator == riotId.length() - 1) {
            throw new IllegalArgumentException("Riot ID must use gameName#tagline format.");
        }
        return new String[] {riotId.substring(0, separator), riotId.substring(separator + 1)};
    }

    private static List<Player> findPlayers(MatchDataset dataset, String gameName, String tagline) {
        List<Player> matches = new ArrayList<>();
        for (Player player : dataset.players()) {
            boolean found = player.participants().stream()
                    .anyMatch(participant -> hasRiotId(participant, gameName, tagline));
            if (found) {
                matches.add(player);
            }
        }
        return matches;
    }

    private static boolean hasRiotId(Participant participant, String gameName, String tagline) {
        return participant.gameName().filter(name -> name.equalsIgnoreCase(gameName)).isPresent()
                && participant.tagline().filter(tag -> tag.equalsIgnoreCase(tagline)).isPresent();
    }

    private static String latestRiotId(Player player) {
        if (player.latestGameName().isEmpty() || player.latestTagline().isEmpty()) {
            return "Unavailable";
        }
        return player.latestGameName().orElseThrow() + "#" + player.latestTagline().orElseThrow();
    }

    private static boolean hasRepeatedMatchParticipation(Collection<Participant> participants) {
        Map<String, Integer> countsByMatch = new HashMap<>();
        for (Participant participant : participants) {
            int count = countsByMatch.merge(participant.match().matchId(), 1, Integer::sum);
            if (count > 1) {
                return true;
            }
        }
        return false;
    }

    private static void printMatchCounts(Collection<Participant> participants) {
        Map<Integer, Long> countsByQueue = new TreeMap<>();
        for (Participant participant : participants) {
            countsByQueue.merge(participant.match().queueId(), 1L, Long::sum);
        }
        System.out.println("Match counts by queue ID: all recorded participations");
        countsByQueue.forEach((queueId, count) -> System.out.println("  " + queueId + ": " + count));
    }

    private static void printChampionCounts(Collection<Participant> participants) {
        Map<String, Long> countsByChampion = new TreeMap<>(Comparator.naturalOrder());
        for (Participant participant : participants) {
            countsByChampion.merge(championLabel(participant), 1L, Long::sum);
        }
        System.out.println("Match counts by champion: all recorded participations");
        countsByChampion.forEach((champion, count) -> System.out.println("  " + champion + ": " + count));
    }

    private static String championLabel(Participant participant) {
        String name = participant.championName().isBlank() ? "Unknown champion" : participant.championName();
        return name + " (#" + participant.championId() + ")";
    }

    private static void printAllParticipationTotals(Collection<Participant> participants) {
        long kills = 0;
        long deaths = 0;
        long assists = 0;
        long goldEarned = 0;
        long goldSpent = 0;
        for (Participant participant : participants) {
            kills += participant.kills();
            deaths += participant.deaths();
            assists += participant.assists();
            goldEarned += participant.goldEarned();
            goldSpent += participant.goldSpent();
        }

        System.out.println("All recorded participation totals:");
        System.out.println("  Kills / deaths / assists: " + kills + " / " + deaths + " / " + assists);
        System.out.println("  Gold earned: " + goldEarned);
        System.out.println("  Gold spent: " + goldSpent);
        System.out.printf(
                Locale.ROOT,
                "  Average gold earned per recorded participation: %.2f (%d gold / %d participations)%n",
                (double) goldEarned / participants.size(),
                goldEarned,
                participants.size());
    }

    private static void printWinLossSummary(Collection<Participant> participants) {
        long wins = 0;
        long losses = 0;
        long arena = 0;
        long aborted = 0;
        long otherExcluded = 0;
        for (Participant participant : participants) {
            if (isAborted(participant.match())) {
                aborted++;
            } else if (isArena(participant)) {
                arena++;
            } else if (isConventionalOutcome(participant)) {
                if (participant.win().orElseThrow()) {
                    wins++;
                } else {
                    losses++;
                }
            } else {
                otherExcluded++;
            }
        }

        long eligibleRecords = wins + losses;
        System.out.println("Conventional win/loss subset:");
        System.out.println("  Included modes: CLASSIC, ARAM, URF, SWIFTPLAY");
        System.out.println("  Eligibility: GameComplete, team ID 100 or 200, no placement, and a recorded win value");
        System.out.println("  Eligible records: " + eligibleRecords);
        System.out.println("  Wins: " + wins);
        System.out.println("  Losses: " + losses);
        if (eligibleRecords == 0) {
            System.out.println("  Win rate: unavailable (0 eligible records)");
        } else {
            System.out.printf(
                    Locale.ROOT,
                    "  Win rate: %.2f%% (%d wins / %d eligible records)%n",
                    100.0 * wins / eligibleRecords,
                    wins,
                    eligibleRecords);
        }
        System.out.println("  Excluded Arena or placement records: " + arena);
        System.out.println("  Excluded aborted records: " + aborted);
        System.out.println("  Excluded other or inapplicable records: " + otherExcluded);
    }

    private static boolean isAborted(Match match) {
        return match.endOfGameResult().startsWith("Abort_");
    }

    private static boolean isArena(Participant participant) {
        return participant.match().gameMode().equals("CHERRY") || participant.placement().isPresent();
    }

    private static boolean isConventionalOutcome(Participant participant) {
        Match match = participant.match();
        return CONVENTIONAL_GAME_MODES.contains(match.gameMode())
                && match.endOfGameResult().equals("GameComplete")
                && (participant.teamId() == 100 || participant.teamId() == 200)
                && participant.placement().isEmpty()
                && participant.win().isPresent();
    }

    private record LaunchOptions(Path archiveDirectory, Path timelineDirectory, Optional<String> riotId) {
    }

    private record ServerOptions(Path archiveDirectory, Path timelineDirectory, int port) {
    }
}
