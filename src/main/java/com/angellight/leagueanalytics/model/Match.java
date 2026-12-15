package com.angellight.leagueanalytics.model;

import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Represents a Riot match identified by its complete match ID. */
public final class Match {
    /**
     * Immutable match information shared by every participant in the match.
     *
     * <p>Unavailable timestamps use empty optionals. Empty strings and zero values are preserved,
     * including values present on aborted matches.</p>
     */
    public record Metadata(
            long gameId,
            Optional<Instant> gameCreationTimestamp,
            Optional<Instant> gameStartTimestamp,
            Optional<Instant> gameEndTimestamp,
            Duration gameDuration,
            String gameVersion,
            String gameMode,
            String gameType,
            String endOfGameResult,
            int mapId,
            int queueId,
            String platformId,
            String tournamentCode) {

        public Metadata {
            Objects.requireNonNull(gameCreationTimestamp, "gameCreationTimestamp");
            Objects.requireNonNull(gameStartTimestamp, "gameStartTimestamp");
            Objects.requireNonNull(gameEndTimestamp, "gameEndTimestamp");
            Objects.requireNonNull(gameDuration, "gameDuration");
            if (gameDuration.isNegative()) {
                throw new IllegalArgumentException("gameDuration must not be negative.");
            }
            Objects.requireNonNull(gameVersion, "gameVersion");
            Objects.requireNonNull(gameMode, "gameMode");
            Objects.requireNonNull(gameType, "gameType");
            Objects.requireNonNull(endOfGameResult, "endOfGameResult");
            Objects.requireNonNull(platformId, "platformId");
            Objects.requireNonNull(tournamentCode, "tournamentCode");
        }
    }

    private final String matchId;
    private final Metadata metadata;
    private final DataDragonDataset dataDragonDataset;
    private MatchTimeline timeline;
    private final Map<Integer, Participant> participantsById = new LinkedHashMap<>();
    private final Collection<Participant> participantView =
            Collections.unmodifiableCollection(participantsById.values());

    Match(String matchId, Metadata metadata, DataDragonDataset dataDragonDataset) {
        this.matchId = Objects.requireNonNull(matchId, "matchId");
        this.metadata = Objects.requireNonNull(metadata, "metadata");
        this.dataDragonDataset = dataDragonDataset;
    }

    public String matchId() {
        return matchId;
    }

    public long gameId() {
        return metadata.gameId();
    }

    public Optional<Instant> gameCreationTimestamp() {
        return metadata.gameCreationTimestamp();
    }

    public Optional<Instant> gameStartTimestamp() {
        return metadata.gameStartTimestamp();
    }

    public Optional<Instant> gameEndTimestamp() {
        return metadata.gameEndTimestamp();
    }

    public Duration gameDuration() {
        return metadata.gameDuration();
    }

    /** Returns the original Riot game version string without patch resolution. */
    public String gameVersion() {
        return metadata.gameVersion();
    }

    /** Returns the exact Data Dragon version resolved from the archived patch mapping, when available. */
    public Optional<GameVersion> dataDragonVersion() {
        return dataDragonDataset == null
                ? Optional.empty()
                : dataDragonDataset.resolveGameVersion(metadata.gameVersion());
    }

    public String gameMode() {
        return metadata.gameMode();
    }

    public String gameType() {
        return metadata.gameType();
    }

    public String endOfGameResult() {
        return metadata.endOfGameResult();
    }

    public int mapId() {
        return metadata.mapId();
    }

    public int queueId() {
        return metadata.queueId();
    }

    public String platformId() {
        return metadata.platformId();
    }

    public String tournamentCode() {
        return metadata.tournamentCode();
    }

    /** Returns the timeline registered for this match, when one was archived and loaded. */
    public Optional<MatchTimeline> timeline() {
        return Optional.ofNullable(timeline);
    }

    /**
     * Returns an unmodifiable live view of this match's participants.
     *
     * <p>The view reflects later registrations and is not independently thread-safe.</p>
     */
    public Collection<Participant> participants() {
        return participantView;
    }

    /** Finds a participant by the ID Riot assigned within this match. */
    public Optional<Participant> findParticipant(int participantId) {
        return Optional.ofNullable(participantsById.get(participantId));
    }

    boolean hasParticipantId(int participantId) {
        return participantsById.containsKey(participantId);
    }

    void addParticipant(Participant participant) {
        if (participant.match() != this) {
            throw new IllegalArgumentException("Participant references a different match.");
        }
        participantsById.put(participant.participantId(), participant);
    }

    boolean hasTimeline() {
        return timeline != null;
    }

    void attachTimeline(MatchTimeline timeline) {
        Objects.requireNonNull(timeline, "timeline");
        if (timeline.match() != this) {
            throw new IllegalArgumentException("Timeline references a different match.");
        }
        if (hasTimeline()) {
            throw new IllegalArgumentException("A timeline is already registered for this match.");
        }
        this.timeline = timeline;
    }

    /** Uses the gameplay start time, then creation time, then end time as available. */
    Optional<Instant> identityTimestamp() {
        if (metadata.gameStartTimestamp().isPresent()) {
            return metadata.gameStartTimestamp();
        }
        if (metadata.gameCreationTimestamp().isPresent()) {
            return metadata.gameCreationTimestamp();
        }
        return metadata.gameEndTimestamp();
    }
}
