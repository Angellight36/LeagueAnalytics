package com.angellight.leagueanalytics.model;

import java.util.Map;
import java.util.Objects;

/** Holds one participant's source snapshot and its canonical match participant. */
public record TimelineParticipantFrame(int participantId, Participant participant, Map<String, Object> fields) {
    /** Participant-frame fields transferred from the archive loader before relationship registration. */
    public record Data(int participantId, Map<String, Object> fields) {
        public Data {
            if (participantId <= 0) {
                throw new IllegalArgumentException("participantId must be positive.");
            }
            fields = MatchTimeline.immutableFields(fields);
        }
    }

    public TimelineParticipantFrame {
        if (participantId <= 0) {
            throw new IllegalArgumentException("participantId must be positive.");
        }
        Objects.requireNonNull(participant, "participant");
        if (participant.participantId() != participantId) {
            throw new IllegalArgumentException("Frame data references a different participant.");
        }
        fields = MatchTimeline.immutableFields(fields);
    }
}
