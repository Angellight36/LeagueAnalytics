package com.angellight.leagueanalytics.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Represents one elapsed-time frame, its participant snapshots, and its ordered events. */
public final class TimelineFrame {
    /** Immutable frame data transferred from the archive loader. */
    public record Data(long timestampMillis,
            Optional<List<TimelineParticipantFrame.Data>> participantFrames,
            Optional<List<TimelineEvent>> events,
            Map<String, Object> fields) {
        public Data {
            if (timestampMillis < 0) {
                throw new IllegalArgumentException("timestampMillis must not be negative.");
            }
            Objects.requireNonNull(participantFrames, "participantFrames");
            Objects.requireNonNull(events, "events");
            participantFrames = participantFrames.map(List::copyOf);
            events = events.map(List::copyOf);
            fields = MatchTimeline.immutableFields(fields);
        }
    }

    private final MatchTimeline timeline;
    private final int index;
    private final long timestampMillis;
    private final Optional<Map<Integer, TimelineParticipantFrame>> participantFrames;
    private final Optional<List<TimelineEvent>> events;
    private final Map<String, Object> fields;

    TimelineFrame(MatchTimeline timeline, int index, Data data, Map<Integer, Participant> participantsById) {
        this.timeline = Objects.requireNonNull(timeline, "timeline");
        if (index < 0) {
            throw new IllegalArgumentException("index must not be negative.");
        }
        this.index = index;
        timestampMillis = data.timestampMillis();
        participantFrames = data.participantFrames().map(frameData -> {
            Map<Integer, TimelineParticipantFrame> framesById = new LinkedHashMap<>();
            for (TimelineParticipantFrame.Data participantFrame : frameData) {
                Participant participant = participantsById.get(participantFrame.participantId());
                if (participant == null) {
                    throw new IllegalArgumentException("Timeline frame references an unregistered participant.");
                }
                if (framesById.putIfAbsent(participantFrame.participantId(),
                        new TimelineParticipantFrame(
                                participantFrame.participantId(), participant, participantFrame.fields())) != null) {
                    throw new IllegalArgumentException("Timeline frame contains a duplicate participant ID.");
                }
            }
            return Collections.unmodifiableMap(framesById);
        });
        events = data.events();
        fields = data.fields();
    }

    public MatchTimeline timeline() {
        return timeline;
    }

    public int index() {
        return index;
    }

    public long timestampMillis() {
        return timestampMillis;
    }

    /** Empty means Riot omitted or returned null for participantFrames; a present empty map is retained. */
    public Optional<Map<Integer, TimelineParticipantFrame>> participantFrames() {
        return participantFrames;
    }

    public Optional<TimelineParticipantFrame> findParticipantFrame(int participantId) {
        return participantFrames.flatMap(frames -> Optional.ofNullable(frames.get(participantId)));
    }

    /** Empty means Riot omitted or returned null for events; a present empty list is retained. */
    public Optional<List<TimelineEvent>> events() {
        return events;
    }

    /** Returns frame-level source fields other than the separately modeled child collections. */
    public Map<String, Object> fields() {
        return fields;
    }
}
