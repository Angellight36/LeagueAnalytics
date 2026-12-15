package com.angellight.leagueanalytics.model;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;

/** Represents either a persistent Riot player or a match-local participant identity. */
public final class Player {
    /** Describes whether this identity can be reused across matches. */
    public enum IdentityType {
        PERSISTENT,
        MATCH_LOCAL
    }

    private final String puuid;
    private final IdentityType identityType;
    private final String localMatchId;
    private final int localParticipantId;
    private final List<Participant> participants = new ArrayList<>();
    private final Collection<Participant> participantView =
            Collections.unmodifiableCollection(participants);
    private Participant latestIdentityParticipant;

    Player(String puuid) {
        this.puuid = Objects.requireNonNull(puuid, "puuid");
        if (puuid.equals("BOT")) {
            throw new IllegalArgumentException("The BOT PUUID requires a match-local identity.");
        }
        identityType = IdentityType.PERSISTENT;
        localMatchId = null;
        localParticipantId = 0;
    }

    private Player(String puuid, String matchId, int participantId) {
        this.puuid = Objects.requireNonNull(puuid, "puuid");
        if (!puuid.equals("BOT")) {
            throw new IllegalArgumentException("Match-local bot identities must preserve the BOT PUUID.");
        }
        localMatchId = Objects.requireNonNull(matchId, "matchId");
        if (localMatchId.isBlank()) {
            throw new IllegalArgumentException("matchId must not be blank.");
        }
        if (participantId <= 0) {
            throw new IllegalArgumentException("participantId must be positive.");
        }
        identityType = IdentityType.MATCH_LOCAL;
        localParticipantId = participantId;
    }

    static Player forBotParticipant(String puuid, String matchId, int participantId) {
        return new Player(puuid, matchId, participantId);
    }

    public String puuid() {
        return puuid;
    }

    public IdentityType identityType() {
        return identityType;
    }

    public boolean isPersistent() {
        return identityType == IdentityType.PERSISTENT;
    }

    /** Returns a stable identity label without treating a BOT PUUID as globally unique. */
    public String identityId() {
        if (isPersistent()) {
            return puuid;
        }
        return "BOT@" + localMatchId + "/" + localParticipantId;
    }

    /** Returns the match that scopes a match-local identity. */
    public Optional<String> localMatchId() {
        return Optional.ofNullable(localMatchId);
    }

    /** Returns the participant ID that scopes a match-local identity. */
    public OptionalInt localParticipantId() {
        return isPersistent() ? OptionalInt.empty() : OptionalInt.of(localParticipantId);
    }

    /** Returns the latest complete, nonblank game name, if one is known. */
    public Optional<String> latestGameName() {
        if (latestIdentityParticipant == null) {
            return Optional.empty();
        }
        return latestIdentityParticipant.gameName();
    }

    /** Returns the tagline paired with the latest complete, nonblank Riot ID, if known. */
    public Optional<String> latestTagline() {
        if (latestIdentityParticipant == null) {
            return Optional.empty();
        }
        return latestIdentityParticipant.tagline();
    }

    /**
     * Returns an unmodifiable live view of this player's participants.
     *
     * <p>The view reflects later registrations and is not independently thread-safe.</p>
     */
    public Collection<Participant> participants() {
        return participantView;
    }

    void addParticipant(Participant participant) {
        if (participant.player() != this) {
            throw new IllegalArgumentException("Participant references a different player.");
        }
        if (!isPersistent() && (!localMatchId.equals(participant.match().matchId())
                || localParticipantId != participant.participantId() || !participants.isEmpty())) {
            throw new IllegalArgumentException("A match-local identity must belong to exactly its BOT participant.");
        }
        participants.add(participant);
    }

    void considerLatestIdentity(Participant candidate) {
        if (!isPersistent()) {
            return;
        }
        if (!hasCompleteRiotId(candidate)) {
            return;
        }
        if (latestIdentityParticipant == null || isLaterIdentity(candidate, latestIdentityParticipant)) {
            latestIdentityParticipant = candidate;
        }
    }

    private static boolean hasCompleteRiotId(Participant participant) {
        return participant.gameName().filter(name -> !name.isBlank()).isPresent()
                && participant.tagline().filter(tagline -> !tagline.isBlank()).isPresent();
    }

    private static boolean isLaterIdentity(Participant candidate, Participant current) {
        Optional<Instant> candidateTimestamp = candidate.match().identityTimestamp();
        Optional<Instant> currentTimestamp = current.match().identityTimestamp();

        if (candidateTimestamp.isPresent() != currentTimestamp.isPresent()) {
            return candidateTimestamp.isPresent();
        }
        if (candidateTimestamp.isPresent()) {
            int timeComparison = candidateTimestamp.orElseThrow().compareTo(currentTimestamp.orElseThrow());
            if (timeComparison != 0) {
                return timeComparison > 0;
            }
        }
        int matchComparison = candidate.match().matchId().compareTo(current.match().matchId());
        if (matchComparison != 0) {
            return matchComparison > 0;
        }
        return candidate.participantId() > current.participantId();
    }
}
