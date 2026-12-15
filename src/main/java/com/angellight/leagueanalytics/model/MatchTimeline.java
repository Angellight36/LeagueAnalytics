package com.angellight.leagueanalytics.model;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;

/** Owns one match's timeline metadata, participant links, and ordered frame history. */
public final class MatchTimeline {
    /** Timeline participant metadata used to validate links to the match's canonical participants. */
    public record ParticipantData(int participantId, Optional<String> puuid) {
        public ParticipantData {
            if (participantId <= 0) {
                throw new IllegalArgumentException("participantId must be positive.");
            }
            Objects.requireNonNull(puuid, "puuid");
        }
    }

    /** Parsed timeline metadata and frame data, ready for atomic registration. */
    public record Data(
            Optional<String> dataVersion,
            Optional<List<String>> metadataParticipantPuuids,
            Map<String, Object> metadataFields,
            long gameId,
            OptionalLong frameIntervalMillis,
            String endOfGameResult,
            List<ParticipantData> participants,
            Map<String, Object> infoFields,
            List<TimelineFrame.Data> frames) {

        public Data {
            Objects.requireNonNull(dataVersion, "dataVersion");
            Objects.requireNonNull(metadataParticipantPuuids, "metadataParticipantPuuids");
            Objects.requireNonNull(frameIntervalMillis, "frameIntervalMillis");
            Objects.requireNonNull(endOfGameResult, "endOfGameResult");
            if (gameId < 0) {
                throw new IllegalArgumentException("gameId must not be negative.");
            }
            if (frameIntervalMillis.isPresent() && frameIntervalMillis.getAsLong() < 0) {
                throw new IllegalArgumentException("frameIntervalMillis must not be negative.");
            }
            metadataParticipantPuuids = metadataParticipantPuuids.map(List::copyOf);
            metadataFields = immutableFields(metadataFields);
            participants = List.copyOf(participants);
            infoFields = immutableFields(infoFields);
            frames = List.copyOf(frames);
        }
    }

    private final Match match;
    private final Optional<String> dataVersion;
    private final Optional<List<String>> metadataParticipantPuuids;
    private final Map<String, Object> metadataFields;
    private final long gameId;
    private final OptionalLong frameIntervalMillis;
    private final String endOfGameResult;
    private final Map<String, Object> infoFields;
    private final Map<Integer, Participant> participantsById;
    private final Collection<Participant> participantView;
    private final List<TimelineFrame> frames;

    MatchTimeline(Match match, Data data) {
        this.match = Objects.requireNonNull(match, "match");
        Objects.requireNonNull(data, "data");
        dataVersion = data.dataVersion();
        metadataParticipantPuuids = data.metadataParticipantPuuids();
        metadataFields = data.metadataFields();
        gameId = data.gameId();
        frameIntervalMillis = data.frameIntervalMillis();
        endOfGameResult = data.endOfGameResult();
        infoFields = data.infoFields();

        Map<Integer, Participant> participantLinks = new LinkedHashMap<>();
        for (ParticipantData participantData : data.participants()) {
            Participant participant = match.findParticipant(participantData.participantId()).orElseThrow();
            participantLinks.put(participantData.participantId(), participant);
        }
        participantsById = Collections.unmodifiableMap(participantLinks);
        participantView = Collections.unmodifiableCollection(participantsById.values());

        List<TimelineFrame> parsedFrames = new ArrayList<>(data.frames().size());
        for (int index = 0; index < data.frames().size(); index++) {
            parsedFrames.add(new TimelineFrame(this, index, data.frames().get(index), participantsById));
        }
        frames = List.copyOf(parsedFrames);
    }

    public Match match() {
        return match;
    }

    public Optional<String> dataVersion() {
        return dataVersion;
    }

    /** Returns the metadata PUUID list, preserving source order when it was supplied. */
    public Optional<List<String>> metadataParticipantPuuids() {
        return metadataParticipantPuuids;
    }

    /** Returns metadata fields without duplicating the typed participant list. */
    public Map<String, Object> metadataFields() {
        return metadataFields;
    }

    public long gameId() {
        return gameId;
    }

    /** A zero interval is preserved as supplied, including for an aborted match. */
    public OptionalLong frameIntervalMillis() {
        return frameIntervalMillis;
    }

    public String endOfGameResult() {
        return endOfGameResult;
    }

    /** Returns the canonical participants listed by the timeline in source order. */
    public Collection<Participant> participants() {
        return participantView;
    }

    public Optional<Participant> findParticipant(int participantId) {
        return Optional.ofNullable(participantsById.get(participantId));
    }

    /** Returns info-level source fields without duplicating the typed participant and frame lists. */
    public Map<String, Object> infoFields() {
        return infoFields;
    }

    public List<TimelineFrame> frames() {
        return frames;
    }

    static Map<String, Object> immutableFields(Map<String, ?> values) {
        Objects.requireNonNull(values, "fields");
        Map<String, Object> copy = new LinkedHashMap<>();
        java.util.IdentityHashMap<Object, Boolean> ancestors = new java.util.IdentityHashMap<>();
        boolean containsNull = false;
        for (Map.Entry<String, ?> entry : values.entrySet()) {
            Object value = immutableValue(entry.getValue(), ancestors);
            copy.put(Objects.requireNonNull(entry.getKey(), "field name"), value);
            containsNull |= value == null;
        }
        return containsNull ? Collections.unmodifiableMap(copy) : Map.copyOf(copy);
    }

    private static Object immutableValue(Object value, java.util.IdentityHashMap<Object, Boolean> ancestors) {
        if (value == null || value instanceof String || value instanceof Boolean || value instanceof BigDecimal) {
            return value;
        }
        if (value instanceof Number number) {
            return new BigDecimal(number.toString());
        }
        if (value instanceof Map<?, ?> map) {
            if (ancestors.put(value, Boolean.TRUE) != null) {
                throw new IllegalArgumentException("Timeline fields must be acyclic JSON values.");
            }
            Map<String, Object> copy = new LinkedHashMap<>();
            boolean containsNull = false;
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (!(entry.getKey() instanceof String key)) {
                    throw new IllegalArgumentException("Timeline JSON object keys must be strings.");
                }
                Object nested = immutableValue(entry.getValue(), ancestors);
                copy.put(key, nested);
                containsNull |= nested == null;
            }
            ancestors.remove(value);
            return containsNull ? Collections.unmodifiableMap(copy) : Map.copyOf(copy);
        }
        if (value instanceof List<?> list) {
            if (ancestors.put(value, Boolean.TRUE) != null) {
                throw new IllegalArgumentException("Timeline fields must be acyclic JSON values.");
            }
            List<Object> copy = new ArrayList<>(list.size());
            boolean containsNull = false;
            for (Object element : list) {
                Object nested = immutableValue(element, ancestors);
                copy.add(nested);
                containsNull |= nested == null;
            }
            ancestors.remove(value);
            return containsNull ? Collections.unmodifiableList(copy) : List.copyOf(copy);
        }
        throw new IllegalArgumentException("Unsupported timeline field value type: " + value.getClass().getName());
    }
}
