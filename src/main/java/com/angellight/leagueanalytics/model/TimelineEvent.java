package com.angellight.leagueanalytics.model;

import java.util.Map;
import java.util.Objects;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;

/** Preserves one timeline event's known timestamps and complete source fields. */
public record TimelineEvent(
        String type,
        OptionalLong timestampMillis,
        OptionalLong realTimestampMillis,
        Map<String, Object> fields,
        List<ParticipantReference> participantReferences) {

    /** Links one participant ID field in an event to the matching participant when it exists. */
    public record ParticipantReference(String fieldName, int participantId, Optional<Participant> participant) {
        public ParticipantReference {
            Objects.requireNonNull(fieldName, "fieldName");
            Objects.requireNonNull(participant, "participant");
            if (participantId <= 0) {
                throw new IllegalArgumentException("participantId must be positive.");
            }
            if (participant.isPresent() && participant.orElseThrow().participantId() != participantId) {
                throw new IllegalArgumentException("Participant reference ID does not match its participant.");
            }
        }
    }

    public TimelineEvent {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(timestampMillis, "timestampMillis");
        Objects.requireNonNull(realTimestampMillis, "realTimestampMillis");
        if (timestampMillis.isPresent() && timestampMillis.getAsLong() < 0) {
            throw new IllegalArgumentException("timestampMillis must not be negative.");
        }
        if (realTimestampMillis.isPresent() && realTimestampMillis.getAsLong() < 0) {
            throw new IllegalArgumentException("realTimestampMillis must not be negative.");
        }
        fields = MatchTimeline.immutableFields(fields);
        participantReferences = List.copyOf(participantReferences);
    }
}
