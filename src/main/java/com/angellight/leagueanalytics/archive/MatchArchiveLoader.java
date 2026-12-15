package com.angellight.leagueanalytics.archive;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;

import com.angellight.leagueanalytics.model.Match;
import com.angellight.leagueanalytics.model.MatchDataset;
import com.angellight.leagueanalytics.model.Participant;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Loads compressed Riot match JSON files into the domain model. */
public final class MatchArchiveLoader {
    private final ObjectMapper objectMapper = new ObjectMapper();

    /** Describes one file rejected before its contents were registered in the dataset. */
    public record RejectedFile(String fileName, String reason) {
        public RejectedFile {
            Objects.requireNonNull(fileName, "fileName");
            Objects.requireNonNull(reason, "reason");
        }
    }

    /** Summarizes one archive loading pass. */
    public record LoadReport(
            int filesDiscovered,
            int successfullyLoadedMatches,
            int abortedMatches,
            int totalParticipants,
            int persistentPlayers,
            int botParticipants,
            List<RejectedFile> rejectedFiles,
            Duration elapsed) {

        public LoadReport {
            rejectedFiles = List.copyOf(rejectedFiles);
            Objects.requireNonNull(elapsed, "elapsed");
        }

        public int completedMatches() {
            return successfullyLoadedMatches - abortedMatches;
        }
    }

    private record ParticipantData(
            int participantId,
            String puuid,
            String gameName,
            String tagline,
            Participant.Statistics statistics) {
    }

    private record ParsedMatch(String matchId, Match.Metadata metadata, List<ParticipantData> participants) {
    }

    /**
     * Reads direct child files ending in {@code .json.gz} in filename order.
     *
     * <p>Each file is fully parsed and validated before its match or participants are registered.
     * File-level read and validation failures are returned in the report so other files can load.</p>
     *
     * @throws IOException if the archive path cannot be listed as a directory
     */
    public LoadReport load(Path archiveDirectory, MatchDataset dataset) throws IOException {
        Objects.requireNonNull(archiveDirectory, "archiveDirectory");
        Objects.requireNonNull(dataset, "dataset");
        long startTime = System.nanoTime();

        if (!Files.isDirectory(archiveDirectory)) {
            throw new IOException("Match archive path is not a directory: " + archiveDirectory);
        }

        List<Path> matchFiles;
        try (Stream<Path> paths = Files.list(archiveDirectory)) {
            matchFiles = paths
                    .filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".json.gz"))
                    .sorted((left, right) -> left.getFileName().toString().compareTo(right.getFileName().toString()))
                    .toList();
        }

        List<RejectedFile> rejectedFiles = new ArrayList<>();
        int successfullyLoadedMatches = 0;
        int abortedMatches = 0;
        int totalParticipants = 0;
        int botParticipants = 0;

        for (Path matchFile : matchFiles) {
            ParsedMatch parsedMatch;
            try {
                parsedMatch = parseMatch(matchFile);
                if (dataset.findMatch(parsedMatch.matchId()).isPresent()) {
                    throw new RecordException("duplicate match ID " + parsedMatch.matchId());
                }
            } catch (IOException exception) {
                rejectedFiles.add(rejected(matchFile, "could not read gzip file: " + exception.getMessage()));
                continue;
            } catch (JacksonException exception) {
                rejectedFiles.add(rejected(matchFile, "malformed JSON: " + exception.getMessage()));
                continue;
            } catch (RecordException exception) {
                rejectedFiles.add(rejected(matchFile, exception.getMessage()));
                continue;
            }

            Match match = dataset.registerMatch(parsedMatch.matchId(), parsedMatch.metadata());
            for (ParticipantData participant : parsedMatch.participants()) {
                dataset.registerParticipant(
                        match.matchId(),
                        participant.participantId(),
                        participant.puuid(),
                        participant.gameName(),
                        participant.tagline(),
                        participant.statistics());
            }

            successfullyLoadedMatches++;
            totalParticipants += parsedMatch.participants().size();
            botParticipants += (int) parsedMatch.participants().stream()
                    .filter(participant -> participant.puuid().equals("BOT"))
                    .count();
            if (isAborted(match.endOfGameResult())) {
                abortedMatches++;
            }
        }

        return new LoadReport(
                matchFiles.size(),
                successfullyLoadedMatches,
                abortedMatches,
                totalParticipants,
                dataset.players().size(),
                botParticipants,
                rejectedFiles,
                Duration.ofNanos(System.nanoTime() - startTime));
    }

    private ParsedMatch parseMatch(Path path) throws IOException, JacksonException, RecordException {
        JsonNode root;
        try (GZIPInputStream input = new GZIPInputStream(Files.newInputStream(path))) {
            root = objectMapper.readTree(input);
        }
        if (root == null) {
            throw new RecordException("empty JSON document");
        }

        JsonNode rootObject = requireObject(root, "root");
        JsonNode metadata = requireObject(requiredField(rootObject, "metadata", "metadata"), "metadata");
        String matchId = requiredText(metadata, "matchId", "metadata.matchId");
        if (matchId.isBlank()) {
            throw new RecordException("metadata.matchId must not be blank");
        }

        JsonNode info = requireObject(requiredField(rootObject, "info", "info"), "info");
        long gameId = requiredLong(info, "gameId", "info.gameId");
        Optional<Instant> gameCreationTimestamp = requiredTimestamp(info, "gameCreation", "info.gameCreation");
        Optional<Instant> gameStartTimestamp = requiredTimestamp(
                info, "gameStartTimestamp", "info.gameStartTimestamp");
        Optional<Instant> gameEndTimestamp = requiredTimestamp(info, "gameEndTimestamp", "info.gameEndTimestamp");
        long gameDurationSeconds = requiredLong(info, "gameDuration", "info.gameDuration");
        if (gameDurationSeconds < 0) {
            throw new RecordException("info.gameDuration must not be negative");
        }

        Match.Metadata matchMetadata = new Match.Metadata(
                gameId,
                gameCreationTimestamp,
                gameStartTimestamp,
                gameEndTimestamp,
                Duration.ofSeconds(gameDurationSeconds),
                requiredText(info, "gameVersion", "info.gameVersion"),
                requiredText(info, "gameMode", "info.gameMode"),
                requiredText(info, "gameType", "info.gameType"),
                requiredText(info, "endOfGameResult", "info.endOfGameResult"),
                requiredInt(info, "mapId", "info.mapId"),
                requiredInt(info, "queueId", "info.queueId"),
                requiredText(info, "platformId", "info.platformId"),
                requiredText(info, "tournamentCode", "info.tournamentCode"));

        List<ParticipantData> participants = parseParticipants(info);
        return new ParsedMatch(matchId, matchMetadata, List.copyOf(participants));
    }

    private static List<ParticipantData> parseParticipants(JsonNode info) throws RecordException {
        JsonNode participantsNode = requiredField(info, "participants", "info.participants");
        if (!participantsNode.isArray()) {
            throw new RecordException("info.participants must be an array");
        }

        List<ParticipantData> participants = new ArrayList<>();
        Set<Integer> participantIds = new HashSet<>();
        for (int index = 0; index < participantsNode.size(); index++) {
            String participantPath = "info.participants[" + index + "]";
            JsonNode participant = requireObject(participantsNode.get(index), participantPath);
            int participantId = requiredInt(participant, "participantId", participantPath + ".participantId");
            if (participantId <= 0) {
                throw new RecordException(participantPath + ".participantId must be positive");
            }
            if (!participantIds.add(participantId)) {
                throw new RecordException("duplicate participant ID " + participantId);
            }

            String puuid = requiredText(participant, "puuid", participantPath + ".puuid");
            if (puuid.isBlank()) {
                throw new RecordException(participantPath + ".puuid must not be blank");
            }
            String gameName = optionalText(participant, "riotIdGameName", participantPath + ".riotIdGameName");
            String tagline = optionalText(participant, "riotIdTagline", participantPath + ".riotIdTagline");
            Participant.Statistics statistics = parseStatistics(participant, participantPath);
            participants.add(new ParticipantData(participantId, puuid, gameName, tagline, statistics));
        }
        return participants;
    }

    private static Participant.Statistics parseStatistics(JsonNode participant, String location)
            throws RecordException {
        int championId = requiredNonnegativeInt(participant, "championId", location + ".championId");
        String championName = requiredText(participant, "championName", location + ".championName");
        int championLevel = requiredNonnegativeInt(participant, "champLevel", location + ".champLevel");
        int teamId = requiredNonnegativeInt(participant, "teamId", location + ".teamId");
        OptionalInt playerSubteamId = optionalPositiveInt(
                participant, "playerSubteamId", location + ".playerSubteamId");
        Optional<String> teamPosition = optionalString(
                participant, "teamPosition", location + ".teamPosition");
        Optional<String> individualPosition = optionalString(
                participant, "individualPosition", location + ".individualPosition");
        Optional<String> lane = optionalString(participant, "lane", location + ".lane");
        Optional<String> role = optionalString(participant, "role", location + ".role");
        Optional<Boolean> win = optionalBoolean(participant, "win", location + ".win");
        OptionalInt placement = optionalPositiveInt(participant, "placement", location + ".placement");
        int kills = requiredNonnegativeInt(participant, "kills", location + ".kills");
        int deaths = requiredNonnegativeInt(participant, "deaths", location + ".deaths");
        int assists = requiredNonnegativeInt(participant, "assists", location + ".assists");
        long goldEarned = requiredNonnegativeLong(participant, "goldEarned", location + ".goldEarned");
        long goldSpent = requiredNonnegativeLong(participant, "goldSpent", location + ".goldSpent");
        OptionalInt laneMinionsKilled = optionalNonnegativeInt(
                participant, "totalMinionsKilled", location + ".totalMinionsKilled");
        int neutralMinionsKilled = requiredNonnegativeInt(
                participant, "neutralMinionsKilled", location + ".neutralMinionsKilled");
        List<Integer> inventorySlots = new ArrayList<>(7);
        for (int slot = 0; slot <= 6; slot++) {
            inventorySlots.add(requiredNonnegativeInt(participant, "item" + slot, location + ".item" + slot));
        }
        Optional<Participant.Perks> perks = parsePerks(participant, location + ".perks");

        return new Participant.Statistics(
                championId,
                championName,
                championLevel,
                teamId,
                playerSubteamId,
                teamPosition,
                individualPosition,
                lane,
                role,
                win,
                placement,
                kills,
                deaths,
                assists,
                goldEarned,
                goldSpent,
                laneMinionsKilled,
                neutralMinionsKilled,
                inventorySlots,
                perks);
    }

    private static Optional<Participant.Perks> parsePerks(JsonNode participant, String location)
            throws RecordException {
        JsonNode perksNode = participant.get("perks");
        if (perksNode == null || perksNode.isNull()) {
            return Optional.empty();
        }
        JsonNode perks = requireObject(perksNode, location);
        Optional<List<Participant.RuneStyle>> styles = Optional.empty();
        JsonNode stylesNode = perks.get("styles");
        if (stylesNode != null && !stylesNode.isNull()) {
            if (!stylesNode.isArray()) {
                throw new RecordException(location + ".styles must be an array or null");
            }
            List<Participant.RuneStyle> parsedStyles = new ArrayList<>(stylesNode.size());
            for (int styleIndex = 0; styleIndex < stylesNode.size(); styleIndex++) {
                String styleLocation = location + ".styles[" + styleIndex + "]";
                JsonNode style = requireObject(stylesNode.get(styleIndex), styleLocation);
                Optional<String> description = optionalString(style, "description", styleLocation + ".description");
                OptionalInt styleId = optionalNonnegativeInt(style, "style", styleLocation + ".style");
                Optional<List<Participant.RuneSelection>> selections = Optional.empty();
                JsonNode selectionsNode = style.get("selections");
                if (selectionsNode != null && !selectionsNode.isNull()) {
                    if (!selectionsNode.isArray()) {
                        throw new RecordException(styleLocation + ".selections must be an array or null");
                    }
                    List<Participant.RuneSelection> parsedSelections = new ArrayList<>(selectionsNode.size());
                    for (int selectionIndex = 0; selectionIndex < selectionsNode.size(); selectionIndex++) {
                        String selectionLocation = styleLocation + ".selections[" + selectionIndex + "]";
                        JsonNode selection = requireObject(selectionsNode.get(selectionIndex), selectionLocation);
                        parsedSelections.add(new Participant.RuneSelection(
                                optionalNonnegativeInt(selection, "perk", selectionLocation + ".perk"),
                                optionalInt(selection, "var1", selectionLocation + ".var1"),
                                optionalInt(selection, "var2", selectionLocation + ".var2"),
                                optionalInt(selection, "var3", selectionLocation + ".var3")));
                    }
                    selections = Optional.of(List.copyOf(parsedSelections));
                }
                parsedStyles.add(new Participant.RuneStyle(description, styleId, selections));
            }
            styles = Optional.of(List.copyOf(parsedStyles));
        }

        Optional<Participant.StatPerks> statPerks = Optional.empty();
        JsonNode statPerksNode = perks.get("statPerks");
        if (statPerksNode != null && !statPerksNode.isNull()) {
            JsonNode stat = requireObject(statPerksNode, location + ".statPerks");
            statPerks = Optional.of(new Participant.StatPerks(
                    optionalNonnegativeInt(stat, "defense", location + ".statPerks.defense"),
                    optionalNonnegativeInt(stat, "flex", location + ".statPerks.flex"),
                    optionalNonnegativeInt(stat, "offense", location + ".statPerks.offense")));
        }
        return Optional.of(new Participant.Perks(styles, statPerks));
    }

    private static JsonNode requireObject(JsonNode value, String location) throws RecordException {
        if (value == null || !value.isObject()) {
            throw new RecordException(location + " must be an object");
        }
        return value;
    }

    private static JsonNode requiredField(JsonNode parent, String name, String location) throws RecordException {
        JsonNode value = parent.get(name);
        if (value == null) {
            throw new RecordException("missing required field " + location);
        }
        if (value.isNull()) {
            throw new RecordException("required field " + location + " is null");
        }
        return value;
    }

    private static String requiredText(JsonNode parent, String name, String location) throws RecordException {
        JsonNode value = requiredField(parent, name, location);
        if (!value.isString()) {
            throw new RecordException(location + " must be a string");
        }
        return value.stringValue();
    }

    private static String optionalText(JsonNode parent, String name, String location) throws RecordException {
        JsonNode value = parent.get(name);
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isString()) {
            throw new RecordException(location + " must be a string or null");
        }
        return value.stringValue();
    }

    private static Optional<String> optionalString(JsonNode parent, String name, String location)
            throws RecordException {
        return Optional.ofNullable(optionalText(parent, name, location));
    }

    private static Optional<Boolean> optionalBoolean(JsonNode parent, String name, String location)
            throws RecordException {
        JsonNode value = parent.get(name);
        if (value == null || value.isNull()) {
            return Optional.empty();
        }
        if (!value.isBoolean()) {
            throw new RecordException(location + " must be a boolean or null");
        }
        return Optional.of(value.booleanValue());
    }

    private static OptionalInt optionalPositiveInt(JsonNode parent, String name, String location)
            throws RecordException {
        JsonNode value = parent.get(name);
        if (value == null || value.isNull()) {
            return OptionalInt.empty();
        }
        int number = requiredInt(parent, name, location);
        if (number < 0) {
            throw new RecordException(location + " must not be negative");
        }
        return number == 0 ? OptionalInt.empty() : OptionalInt.of(number);
    }

    private static OptionalInt optionalNonnegativeInt(JsonNode parent, String name, String location)
            throws RecordException {
        JsonNode value = parent.get(name);
        if (value == null || value.isNull()) {
            return OptionalInt.empty();
        }
        return OptionalInt.of(requiredNonnegativeInt(parent, name, location));
    }

    private static OptionalInt optionalInt(JsonNode parent, String name, String location)
            throws RecordException {
        JsonNode value = parent.get(name);
        if (value == null || value.isNull()) {
            return OptionalInt.empty();
        }
        return OptionalInt.of(requiredInt(parent, name, location));
    }

    private static int requiredNonnegativeInt(JsonNode parent, String name, String location)
            throws RecordException {
        int value = requiredInt(parent, name, location);
        if (value < 0) {
            throw new RecordException(location + " must not be negative");
        }
        return value;
    }

    private static long requiredNonnegativeLong(JsonNode parent, String name, String location)
            throws RecordException {
        long value = requiredLong(parent, name, location);
        if (value < 0) {
            throw new RecordException(location + " must not be negative");
        }
        return value;
    }

    private static long requiredLong(JsonNode parent, String name, String location) throws RecordException {
        JsonNode value = requiredField(parent, name, location);
        if (!value.isIntegralNumber() || !value.canConvertToLong()) {
            throw new RecordException(location + " must be an integer in the 64-bit range");
        }
        return value.longValue();
    }

    private static int requiredInt(JsonNode parent, String name, String location) throws RecordException {
        long value = requiredLong(parent, name, location);
        if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw new RecordException(location + " must be in the 32-bit integer range");
        }
        return (int) value;
    }

    private static Optional<Instant> requiredTimestamp(JsonNode parent, String name, String location)
            throws RecordException {
        long epochMillis = requiredLong(parent, name, location);
        if (epochMillis == 0) {
            return Optional.empty();
        }
        try {
            return Optional.of(Instant.ofEpochMilli(epochMillis));
        } catch (DateTimeException exception) {
            throw new RecordException(location + " is outside the supported timestamp range");
        }
    }

    private static boolean isAborted(String endOfGameResult) {
        return endOfGameResult.startsWith("Abort_");
    }

    private static RejectedFile rejected(Path path, String reason) {
        String oneLineReason = reason == null ? "unspecified error" : reason.replace('\n', ' ').replace('\r', ' ');
        return new RejectedFile(path.getFileName().toString(), oneLineReason);
    }

    private static final class RecordException extends Exception {
        private RecordException(String message) {
            super(message);
        }
    }
}
