package com.angellight.leagueanalytics.model;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Owns canonical player identities, registered matches, and their participant relationships. */
public final class MatchDataset {
    private final Map<String, Player> playersByPuuid = new LinkedHashMap<>();
    private final Map<String, Match> matchesById = new LinkedHashMap<>();
    private final Collection<Player> playerView =
            Collections.unmodifiableCollection(playersByPuuid.values());
    private final Collection<Match> matchView =
            Collections.unmodifiableCollection(matchesById.values());

    /**
     * Registers a match and its shared Riot metadata. Empty timestamp optionals represent
     * unavailable timestamps; zero-valued source timestamps must be converted to empty by callers.
     *
     * @throws IllegalArgumentException if the ID is blank or already registered
     * @throws NullPointerException if {@code metadata} is null
     */
    public Match registerMatch(String matchId, Match.Metadata metadata) {
        requireIdentifier(matchId, "matchId");
        Objects.requireNonNull(metadata, "metadata");
        if (matchesById.containsKey(matchId)) {
            throw new IllegalArgumentException("Match ID is already registered.");
        }

        Match match = new Match(matchId, metadata);
        matchesById.put(matchId, match);
        return match;
    }

    /**
     * Registers one participant on an already registered match and reuses its canonical player.
     *
     * <p>A Riot ID updates the player's latest known identity only when both components are
     * nonblank. Missing values remain available on the participant as recorded. Dated match
     * identities take precedence over undated ones. Match chronology uses game start time, then
     * creation time, then end time. Equal chronology timestamps (or two missing timestamps) are
     * resolved by complete match ID, then participant ID. This keeps the result independent of
     * file and participant iteration order.</p>
     *
     * <p>Distinct participant IDs may share a PUUID within one match. Riot uses the literal PUUID
     * {@code BOT} for multiple bot participants in some matches.</p>
     *
     * @throws IllegalArgumentException if the match does not exist or the participant ID is
     *         invalid or already registered in the match
     */
    public Participant registerParticipant(
            String matchId,
            int participantId,
            String puuid,
            String gameName,
            String tagline,
            Participant.Statistics statistics) {
        requireIdentifier(matchId, "matchId");
        requireIdentifier(puuid, "puuid");
        Objects.requireNonNull(statistics, "statistics");
        if (participantId <= 0) {
            throw new IllegalArgumentException("participantId must be positive.");
        }

        Match match = matchesById.get(matchId);
        if (match == null) {
            throw new IllegalArgumentException("Match must be registered before its participants.");
        }
        if (match.hasParticipantId(participantId)) {
            throw new IllegalArgumentException("Participant ID is already registered in this match.");
        }
        Player player = playersByPuuid.get(puuid);
        boolean newPlayer = player == null;
        if (newPlayer) {
            player = new Player(puuid);
        }

        Participant participant = new Participant(player, match, participantId, gameName, tagline, statistics);
        match.addParticipant(participant);
        player.addParticipant(participant);
        player.considerLatestIdentity(participant);
        if (newPlayer) {
            playersByPuuid.put(puuid, player);
        }
        return participant;
    }

    public Optional<Player> findPlayer(String puuid) {
        return Optional.ofNullable(playersByPuuid.get(puuid));
    }

    public Optional<Match> findMatch(String matchId) {
        return Optional.ofNullable(matchesById.get(matchId));
    }

    /**
     * Returns an unmodifiable live view of the canonical players in this dataset.
     *
     * <p>The view reflects later registrations and is not independently thread-safe.</p>
     */
    public Collection<Player> players() {
        return playerView;
    }

    /**
     * Returns an unmodifiable live view of the registered matches in this dataset.
     *
     * <p>The view reflects later registrations and is not independently thread-safe.</p>
     */
    public Collection<Match> matches() {
        return matchView;
    }

    private static void requireIdentifier(String value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank.");
        }
    }
}
