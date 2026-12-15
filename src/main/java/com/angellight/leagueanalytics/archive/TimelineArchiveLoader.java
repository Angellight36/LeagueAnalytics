package com.angellight.leagueanalytics.archive;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;

import com.angellight.leagueanalytics.model.MatchDataset;
import com.angellight.leagueanalytics.model.Match;
import com.angellight.leagueanalytics.model.MatchTimeline;
import com.angellight.leagueanalytics.model.TimelineEvent;
import com.angellight.leagueanalytics.model.TimelineFrame;
import com.angellight.leagueanalytics.model.TimelineParticipantFrame;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Loads compressed Riot timeline JSON and links each timeline to its canonical match. */
public final class TimelineArchiveLoader {
    private final ObjectMapper objectMapper = new ObjectMapper();

    /** Describes one timeline rejected before it changed the match dataset. */
    public record RejectedFile(String fileName, String reason) {
        public RejectedFile {
            Objects.requireNonNull(fileName, "fileName");
            Objects.requireNonNull(reason, "reason");
        }
    }

    /** Summarizes a timeline archive loading pass. */
    public record LoadReport(
            int filesDiscovered,
            int successfullyLoadedTimelines,
            int frames,
            int participantFrames,
            int events,
            List<UnresolvedParticipantReference> unresolvedParticipantReferences,
            List<RejectedFile> rejectedFiles,
            Duration elapsed) {

        public LoadReport {
            unresolvedParticipantReferences = List.copyOf(unresolvedParticipantReferences);
            rejectedFiles = List.copyOf(rejectedFiles);
            Objects.requireNonNull(elapsed, "elapsed");
        }
    }

    /** Describes an event participant ID that could not link to a participant in its match. */
    public record UnresolvedParticipantReference(
            String matchId, int frameIndex, int eventIndex, String fieldName, int participantId) {
        public UnresolvedParticipantReference {
            Objects.requireNonNull(matchId, "matchId");
            Objects.requireNonNull(fieldName, "fieldName");
        }
    }

    private record ParsedTimeline(String matchId, MatchTimeline.Data data) {
    }

    /**
     * Reads direct child files ending in {@code .json.gz} in filename order.
     *
     * <p>Each compressed record is fully parsed and validated before its timeline is attached. A
     * malformed timeline does not prevent independent files from loading.</p>
     *
     * @throws IOException if the archive path cannot be listed as a directory
     */
    public LoadReport load(Path archiveDirectory, MatchDataset dataset) throws IOException {
        Objects.requireNonNull(archiveDirectory, "archiveDirectory");
        Objects.requireNonNull(dataset, "dataset");
        long startTime = System.nanoTime();
        if (!Files.isDirectory(archiveDirectory)) {
            throw new IOException("Timeline archive path is not a directory: " + archiveDirectory);
        }

        List<Path> timelineFiles;
        try (Stream<Path> paths = Files.list(archiveDirectory)) {
            timelineFiles = paths
                    .filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".json.gz"))
                    .sorted((left, right) -> left.getFileName().toString().compareTo(right.getFileName().toString()))
                    .toList();
        }

        List<RejectedFile> rejectedFiles = new ArrayList<>();
        int successfullyLoadedTimelines = 0;
        int frameCount = 0;
        int participantFrameCount = 0;
        int eventCount = 0;
        List<UnresolvedParticipantReference> unresolvedReferences = new ArrayList<>();
        for (Path timelineFile : timelineFiles) {
            ParsedTimeline parsed;
            try {
                parsed = parseTimeline(timelineFile, dataset);
            } catch (IOException exception) {
                rejectedFiles.add(rejected(timelineFile, "could not read gzip file", exception));
                continue;
            } catch (JacksonException exception) {
                rejectedFiles.add(rejected(timelineFile, "malformed JSON", exception));
                continue;
            } catch (RecordException | IllegalArgumentException exception) {
                rejectedFiles.add(rejected(timelineFile, "invalid timeline record", exception));
                continue;
            }

            try {
                MatchTimeline timeline = dataset.registerTimeline(parsed.matchId(), parsed.data());
                collectUnresolvedParticipantReferences(timeline, unresolvedReferences);
            } catch (IllegalArgumentException exception) {
                rejectedFiles.add(rejected(timelineFile, "timeline relationship rejected", exception));
                continue;
            }

            successfullyLoadedTimelines++;
            frameCount += parsed.data().frames().size();
            for (TimelineFrame.Data frame : parsed.data().frames()) {
                participantFrameCount += frame.participantFrames().map(List::size).orElse(0);
                eventCount += frame.events().map(List::size).orElse(0);
            }
        }

        return new LoadReport(
                timelineFiles.size(),
                successfullyLoadedTimelines,
                frameCount,
                participantFrameCount,
                eventCount,
                unresolvedReferences,
                rejectedFiles,
                Duration.ofNanos(System.nanoTime() - startTime));
    }

    private ParsedTimeline parseTimeline(Path path, MatchDataset dataset)
            throws IOException, JacksonException, RecordException {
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
        Optional<Match> match = dataset.findMatch(matchId);
        Optional<String> dataVersion = optionalText(metadata, "dataVersion", "metadata.dataVersion");
        Optional<List<String>> metadataParticipantPuuids = optionalTextArray(
                metadata, "participants", "metadata.participants");
        Map<String, Object> metadataFields = objectFields(metadata, Set.of());

        JsonNode info = requireObject(requiredField(rootObject, "info", "info"), "info");
        long gameId = requiredNonnegativeLong(info, "gameId", "info.gameId");
        OptionalLong frameIntervalMillis = optionalNonnegativeLong(
                info, "frameInterval", "info.frameInterval");
        String endOfGameResult = requiredText(info, "endOfGameResult", "info.endOfGameResult");
        List<MatchTimeline.ParticipantData> participants = parseParticipants(info);
        List<TimelineFrame.Data> frames = parseFrames(info, match);
        Map<String, Object> infoFields = objectFields(info, Set.of("frames"));

        return new ParsedTimeline(matchId, new MatchTimeline.Data(
                dataVersion,
                metadataParticipantPuuids,
                metadataFields,
                gameId,
                frameIntervalMillis,
                endOfGameResult,
                participants,
                infoFields,
                frames));
    }

    private static List<MatchTimeline.ParticipantData> parseParticipants(JsonNode info) throws RecordException {
        JsonNode participantsNode = requiredArray(info, "participants", "info.participants");
        List<MatchTimeline.ParticipantData> participants = new ArrayList<>(participantsNode.size());
        for (int index = 0; index < participantsNode.size(); index++) {
            String location = "info.participants[" + index + "]";
            JsonNode participant = requireObject(participantsNode.get(index), location);
            int participantId = requiredPositiveInt(participant, "participantId", location + ".participantId");
            Optional<String> puuid = optionalText(participant, "puuid", location + ".puuid");
            participants.add(new MatchTimeline.ParticipantData(participantId, puuid));
        }
        return List.copyOf(participants);
    }

    private static List<TimelineFrame.Data> parseFrames(JsonNode info, Optional<Match> match) throws RecordException {
        JsonNode framesNode = requiredArray(info, "frames", "info.frames");
        List<TimelineFrame.Data> frames = new ArrayList<>(framesNode.size());
        for (int index = 0; index < framesNode.size(); index++) {
            String location = "info.frames[" + index + "]";
            JsonNode frame = requireObject(framesNode.get(index), location);
            long timestampMillis = requiredNonnegativeLong(frame, "timestamp", location + ".timestamp");
            Optional<List<TimelineParticipantFrame.Data>> participantFrames =
                    parseParticipantFrames(frame, location);
            Optional<List<TimelineEvent>> events = parseEvents(frame, location, match);
            frames.add(new TimelineFrame.Data(
                    timestampMillis,
                    participantFrames,
                    events,
                    objectFields(frame, Set.of("participantFrames", "events"))));
        }
        return List.copyOf(frames);
    }

    private static Optional<List<TimelineParticipantFrame.Data>> parseParticipantFrames(
            JsonNode frame, String location) throws RecordException {
        JsonNode participantFrames = optionalField(frame, "participantFrames");
        if (participantFrames == null) {
            return Optional.empty();
        }
        if (!participantFrames.isObject()) {
            throw new RecordException(location + ".participantFrames must be an object or null");
        }
        List<TimelineParticipantFrame.Data> parsedFrames = new ArrayList<>(participantFrames.size());
        for (Map.Entry<String, JsonNode> entry : participantFrames.properties()) {
            int keyId = positiveInt(entry.getKey(), location + ".participantFrames key");
            String participantLocation = location + ".participantFrames." + entry.getKey();
            JsonNode participantFrame = requireObject(entry.getValue(), participantLocation);
            int valueId = requiredPositiveInt(participantFrame, "participantId", participantLocation + ".participantId");
            if (keyId != valueId) {
                throw new RecordException(participantLocation + ".participantId does not match its object key");
            }
            parsedFrames.add(new TimelineParticipantFrame.Data(valueId, objectFields(participantFrame, Set.of())));
        }
        return Optional.of(List.copyOf(parsedFrames));
    }

    private static Optional<List<TimelineEvent>> parseEvents(JsonNode frame, String location, Optional<Match> match)
            throws RecordException {
        JsonNode events = optionalField(frame, "events");
        if (events == null) {
            return Optional.empty();
        }
        if (!events.isArray()) {
            throw new RecordException(location + ".events must be an array or null");
        }
        List<TimelineEvent> parsedEvents = new ArrayList<>(events.size());
        for (int index = 0; index < events.size(); index++) {
            String eventLocation = location + ".events[" + index + "]";
            JsonNode event = requireObject(events.get(index), eventLocation);
            String type = requiredText(event, "type", eventLocation + ".type");
            OptionalLong timestampMillis = optionalLong(event, "timestamp", eventLocation + ".timestamp");
            OptionalLong realTimestampMillis = optionalLong(
                    event, "realTimestamp", eventLocation + ".realTimestamp");
            parsedEvents.add(new TimelineEvent(type, timestampMillis, realTimestampMillis,
                    objectFields(event, Set.of()), parseParticipantReferences(event, match)));
        }
        return Optional.of(List.copyOf(parsedEvents));
    }

    private static List<TimelineEvent.ParticipantReference> parseParticipantReferences(
            JsonNode event, Optional<Match> match) {
        List<TimelineEvent.ParticipantReference> references = new ArrayList<>();
        for (String fieldName : List.of("participantId", "creatorId", "killerId", "victimId")) {
            OptionalIntValue participantId = positiveParticipantId(event.get(fieldName));
            if (participantId.present()) {
                int id = participantId.value();
                references.add(new TimelineEvent.ParticipantReference(
                        fieldName, id, match.flatMap(value -> value.findParticipant(id))));
            }
        }

        JsonNode assistants = event.get("assistingParticipantIds");
        if (assistants != null && assistants.isArray()) {
            for (int index = 0; index < assistants.size(); index++) {
                OptionalIntValue participantId = positiveParticipantId(assistants.get(index));
                if (participantId.present()) {
                    int id = participantId.value();
                    references.add(new TimelineEvent.ParticipantReference(
                            "assistingParticipantIds[" + index + "]", id,
                            match.flatMap(value -> value.findParticipant(id))));
                }
            }
        }
        return List.copyOf(references);
    }

    private static OptionalIntValue positiveParticipantId(JsonNode value) {
        if (value != null && value.isIntegralNumber() && value.canConvertToInt() && value.intValue() > 0) {
            return new OptionalIntValue(true, value.intValue());
        }
        return new OptionalIntValue(false, 0);
    }

    private static void collectUnresolvedParticipantReferences(
            MatchTimeline timeline, List<UnresolvedParticipantReference> unresolved) {
        for (TimelineFrame frame : timeline.frames()) {
            for (int eventIndex = 0; eventIndex < frame.events().orElse(List.of()).size(); eventIndex++) {
                TimelineEvent event = frame.events().orElseThrow().get(eventIndex);
                for (TimelineEvent.ParticipantReference reference : event.participantReferences()) {
                    if (reference.participant().isEmpty()) {
                        unresolved.add(new UnresolvedParticipantReference(
                                timeline.match().matchId(), frame.index(), eventIndex,
                                reference.fieldName(), reference.participantId()));
                    }
                }
            }
        }
    }

    private static Map<String, Object> objectFields(JsonNode object, Set<String> excluded)
            throws RecordException {
        Map<String, Object> fields = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> entry : object.properties()) {
            if (!excluded.contains(entry.getKey())) {
                fields.put(entry.getKey(), jsonValue(entry.getValue(), entry.getKey()));
            }
        }
        return fields;
    }

    private static Object jsonValue(JsonNode value, String location) throws RecordException {
        if (value == null || value.isNull()) {
            return null;
        }
        if (value.isString()) {
            return value.stringValue();
        }
        if (value.isBoolean()) {
            return value.booleanValue();
        }
        if (value.isNumber()) {
            return value.decimalValue();
        }
        if (value.isArray()) {
            List<Object> items = new ArrayList<>(value.size());
            for (int index = 0; index < value.size(); index++) {
                items.add(jsonValue(value.get(index), location + "[" + index + "]"));
            }
            return items;
        }
        if (value.isObject()) {
            Map<String, Object> fields = new LinkedHashMap<>();
            for (Map.Entry<String, JsonNode> entry : value.properties()) {
                fields.put(entry.getKey(), jsonValue(entry.getValue(), location + "." + entry.getKey()));
            }
            return fields;
        }
        throw new RecordException(location + " contains an unsupported JSON value");
    }

    private static Optional<String> optionalText(JsonNode parent, String name, String location)
            throws RecordException {
        JsonNode value = optionalField(parent, name);
        if (value == null) {
            return Optional.empty();
        }
        if (!value.isString()) {
            throw new RecordException(location + " must be a string or null");
        }
        return Optional.of(value.stringValue());
    }

    private static String requiredText(JsonNode parent, String name, String location) throws RecordException {
        JsonNode value = requiredField(parent, name, location);
        if (!value.isString()) {
            throw new RecordException(location + " must be a string");
        }
        return value.stringValue();
    }

    private static Optional<List<String>> optionalTextArray(JsonNode parent, String name, String location)
            throws RecordException {
        JsonNode value = optionalField(parent, name);
        if (value == null) {
            return Optional.empty();
        }
        if (!value.isArray()) {
            throw new RecordException(location + " must be an array or null");
        }
        List<String> values = new ArrayList<>(value.size());
        for (int index = 0; index < value.size(); index++) {
            JsonNode item = value.get(index);
            if (item == null || !item.isString()) {
                throw new RecordException(location + "[" + index + "] must be a string");
            }
            values.add(item.stringValue());
        }
        return Optional.of(List.copyOf(values));
    }

    private static OptionalLong optionalLong(JsonNode parent, String name, String location)
            throws RecordException {
        JsonNode value = optionalField(parent, name);
        if (value == null) {
            return OptionalLong.empty();
        }
        return OptionalLong.of(requiredLong(parent, name, location));
    }

    private static OptionalLong optionalNonnegativeLong(JsonNode parent, String name, String location)
            throws RecordException {
        OptionalLong value = optionalLong(parent, name, location);
        if (value.isPresent() && value.getAsLong() < 0) {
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
            throw new RecordException(location + " must be a 64-bit integer");
        }
        return value.longValue();
    }

    private static int requiredPositiveInt(JsonNode parent, String name, String location) throws RecordException {
        long value = requiredLong(parent, name, location);
        if (value <= 0 || value > Integer.MAX_VALUE) {
            throw new RecordException(location + " must be a positive 32-bit integer");
        }
        return (int) value;
    }

    private static int positiveInt(String value, String location) throws RecordException {
        try {
            int parsed = Integer.parseInt(value);
            if (parsed > 0) {
                return parsed;
            }
        } catch (NumberFormatException exception) {
            throw new RecordException(location + " must be a positive integer");
        }
        throw new RecordException(location + " must be a positive integer");
    }

    private static JsonNode requiredArray(JsonNode parent, String name, String location) throws RecordException {
        JsonNode value = requiredField(parent, name, location);
        if (!value.isArray()) {
            throw new RecordException(location + " must be an array");
        }
        return value;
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

    private static JsonNode optionalField(JsonNode parent, String name) {
        JsonNode value = parent.get(name);
        return value == null || value.isNull() ? null : value;
    }

    private static RejectedFile rejected(Path path, String reason, Exception exception) {
        String detail = exception.getMessage() == null ? "" : ": " + exception.getMessage();
        String oneLineReason = (reason + detail).replace('\n', ' ').replace('\r', ' ');
        return new RejectedFile(path.getFileName().toString(), oneLineReason);
    }

    private static final class RecordException extends Exception {
        private RecordException(String message) {
            super(message);
        }
    }

    private record OptionalIntValue(boolean present, int value) {
    }
}
