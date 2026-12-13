package com.angellight.leagueanalytics.model;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Represents one persistent Riot player identified by PUUID. */
public final class Player {
    private final String puuid;
    private final List<Participant> participants = new ArrayList<>();
    private final Collection<Participant> participantView =
            Collections.unmodifiableCollection(participants);
    private Participant latestIdentityParticipant;

    Player(String puuid) {
        this.puuid = Objects.requireNonNull(puuid, "puuid");
    }

    public String puuid() {
        return puuid;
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
        participants.add(participant);
    }

    void considerLatestIdentity(Participant candidate) {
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
