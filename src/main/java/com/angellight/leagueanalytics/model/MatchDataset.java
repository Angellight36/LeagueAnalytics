package com.angellight.leagueanalytics.model;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.HashSet;

/** Owns canonical player identities, registered matches, and their participant relationships. */
public final class MatchDataset {
    private final DataDragonDataset dataDragonDataset;
    private final Map<String, Player> playersByPuuid = new LinkedHashMap<>();
    private final Map<String, Match> matchesById = new LinkedHashMap<>();
    private final Collection<Player> playerView =
            Collections.unmodifiableCollection(playersByPuuid.values());
    private final Collection<Match> matchView =
            Collections.unmodifiableCollection(matchesById.values());

    /** Creates a match dataset without Data Dragon definition links. */
    public MatchDataset() {
        this(null);
    }

    /** Creates a match dataset that resolves exact archived patch mappings to Data Dragon versions. */
    public MatchDataset(DataDragonDataset dataDragonDataset) {
        this.dataDragonDataset = dataDragonDataset;
    }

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

        Match match = new Match(matchId, metadata, dataDragonDataset);
        matchesById.put(matchId, match);
        return match;
    }

    /**
     * Registers the one timeline associated with an existing match after validating every relationship.
     * No dataset relationship changes unless the complete timeline can be linked to that match.
     */
    public MatchTimeline registerTimeline(String matchId, MatchTimeline.Data data) {
        requireIdentifier(matchId, "matchId");
        Objects.requireNonNull(data, "data");
        Match match = matchesById.get(matchId);
        if (match == null) {
            throw new IllegalArgumentException("Match must be registered before its timeline.");
        }
        if (match.hasTimeline()) {
            throw new IllegalArgumentException("A timeline is already registered for this match.");
        }
        if (data.gameId() != match.gameId()) {
            throw new IllegalArgumentException("Timeline game ID does not match its Riot match.");
        }
        if (!data.endOfGameResult().equals(match.endOfGameResult())) {
            throw new IllegalArgumentException("Timeline end-of-game result does not match its Riot match.");
        }

        Map<Integer, Participant> participantsById = new LinkedHashMap<>();
        for (Participant participant : match.participants()) {
            participantsById.put(participant.participantId(), participant);
        }
        Set<Integer> timelineParticipantIds = new HashSet<>();
        for (MatchTimeline.ParticipantData participantData : data.participants()) {
            if (!timelineParticipantIds.add(participantData.participantId())) {
                throw new IllegalArgumentException("Timeline contains a duplicate participant ID.");
            }
            Participant participant = participantsById.get(participantData.participantId());
            if (participant == null) {
                throw new IllegalArgumentException("Timeline references an unregistered participant.");
            }
            if (participantData.puuid().isPresent()) {
                String timelinePuuid = participantData.puuid().orElseThrow();
                if (!timelinePuuid.equals(participant.player().puuid())) {
                    throw new IllegalArgumentException("Timeline participant PUUID does not match its match record.");
                }
            }
        }
        if (!timelineParticipantIds.equals(participantsById.keySet())) {
            throw new IllegalArgumentException("Timeline participant IDs do not match its Riot match.");
        }
        for (TimelineFrame.Data frame : data.frames()) {
            if (frame.participantFrames().isEmpty()) {
                continue;
            }
            Set<Integer> frameParticipantIds = new HashSet<>();
            for (TimelineParticipantFrame.Data participantFrame : frame.participantFrames().orElseThrow()) {
                if (!frameParticipantIds.add(participantFrame.participantId())) {
                    throw new IllegalArgumentException("Timeline frame contains a duplicate participant ID.");
                }
                if (!participantsById.containsKey(participantFrame.participantId())) {
                    throw new IllegalArgumentException("Timeline frame references an unregistered participant.");
                }
            }
        }
        for (TimelineFrame.Data frame : data.frames()) {
            if (frame.events().isEmpty()) {
                continue;
            }
            for (TimelineEvent event : frame.events().orElseThrow()) {
                for (TimelineEvent.ParticipantReference reference : event.participantReferences()) {
                    if (reference.participant().isEmpty()) {
                        continue;
                    }
                    Participant participant = reference.participant().orElseThrow();
                    if (participant.match() != match
                            || participantsById.get(reference.participantId()) != participant) {
                        throw new IllegalArgumentException(
                                "Timeline event references a participant outside its Riot match.");
                    }
                }
            }
        }

        MatchTimeline timeline = new MatchTimeline(match, data);
        match.attachTimeline(timeline);
        return timeline;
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
     * <p>Participants with Riot's literal {@code BOT} PUUID receive match-local identities; every
     * other PUUID resolves through the persistent-player map.</p>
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
        boolean botParticipant = puuid.equals("BOT");
        Player player;
        boolean newPlayer = false;
        if (botParticipant) {
            player = Player.forBotParticipant(puuid, matchId, participantId);
        } else {
            player = playersByPuuid.get(puuid);
            newPlayer = player == null;
            if (newPlayer) {
                player = new Player(puuid);
            }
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
     * Returns an unmodifiable live view of persistent PUUID-canonical players; match-local BOT
     * identities are reachable from their participants and are not included.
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
