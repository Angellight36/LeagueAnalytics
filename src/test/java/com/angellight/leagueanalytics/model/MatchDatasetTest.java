package com.angellight.leagueanalytics.model;

import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies explicit match registration, canonical identities, and participant relationships. */
public final class MatchDatasetTest {
    @Test
    void explicitlyRegisteredMatchesMayHaveNoParticipantsAndCannotBeRegisteredTwice() {
        MatchDataset dataset = new MatchDataset();
        Collection<Match> liveMatches = dataset.matches();
        Instant timestamp = Instant.parse("2025-01-02T03:04:05Z");

        Match match = registerMatch(dataset, "NA1_100", timestamp);

        assertSame(match, dataset.findMatch("NA1_100").orElseThrow());
        assertTrue(match.participants().isEmpty());
        assertEquals(123456L, match.gameId());
        assertTrue(match.gameCreationTimestamp().isEmpty());
        assertEquals(Optional.of(timestamp), match.gameStartTimestamp());
        assertTrue(match.gameEndTimestamp().isEmpty());
        assertEquals(Duration.ofMinutes(30), match.gameDuration());
        assertEquals("15.1.1", match.gameVersion());
        assertEquals("CLASSIC", match.gameMode());
        assertEquals("MATCHED_GAME", match.gameType());
        assertEquals("GameComplete", match.endOfGameResult());
        assertEquals(11, match.mapId());
        assertEquals(420, match.queueId());
        assertEquals("NA1", match.platformId());
        assertEquals("", match.tournamentCode());
        assertEquals(1, liveMatches.size());
        assertThrows(IllegalArgumentException.class, () -> registerMatch(dataset, "NA1_100"));
        assertEquals(1, dataset.matches().size());
    }

    @Test
    void abortedMatchMetadataPreservesZeroValuesEmptyStringsAndUnavailableTimestamps() {
        MatchDataset dataset = new MatchDataset();
        Match.Metadata metadata = new Match.Metadata(
                0L,
                Optional.empty(),
                Optional.empty(),
                Optional.of(Instant.ofEpochMilli(1775363898678L)),
                Duration.ZERO,
                "",
                "",
                "",
                "Abort_Unexpected",
                0,
                0,
                "",
                "");

        Match aborted = dataset.registerMatch("NA1_5530550996", metadata);

        assertEquals(0L, aborted.gameId());
        assertTrue(aborted.gameCreationTimestamp().isEmpty());
        assertTrue(aborted.gameStartTimestamp().isEmpty());
        assertEquals(Optional.of(Instant.ofEpochMilli(1775363898678L)), aborted.gameEndTimestamp());
        assertEquals(Duration.ZERO, aborted.gameDuration());
        assertEquals("", aborted.gameVersion());
        assertEquals("", aborted.gameMode());
        assertEquals("", aborted.gameType());
        assertEquals("Abort_Unexpected", aborted.endOfGameResult());
        assertEquals(0, aborted.mapId());
        assertEquals(0, aborted.queueId());
        assertEquals("", aborted.platformId());
        assertEquals("", aborted.tournamentCode());
        assertTrue(aborted.participants().isEmpty());
    }

    @Test
    void participantRegistrationRequiresAnExistingMatchAndLeavesDatasetUnchanged() {
        MatchDataset dataset = new MatchDataset();
        Collection<Match> matches = dataset.matches();
        Collection<Player> players = dataset.players();

        assertThrows(IllegalArgumentException.class, () -> registerParticipant(dataset,
                "NA1_missing", 1, "player-puuid", "PlayerName", "TAG"));

        assertTrue(matches.isEmpty());
        assertTrue(players.isEmpty());
        assertTrue(dataset.findMatch("NA1_missing").isEmpty());
        assertTrue(dataset.findPlayer("player-puuid").isEmpty());
    }

    @Test
    void playersRemainCanonicalAcrossMatchesAndRelationshipsStayBidirectional() {
        MatchDataset dataset = new MatchDataset();
        Match firstMatch = registerMatch(dataset, "NA1_100");
        Match secondMatch = registerMatch(dataset, "EUW1_200", Instant.parse("2025-01-03T00:00:00Z"));

        Participant first = registerParticipant(dataset,
                "NA1_100", 1, "player-puuid", "EarlierName", "OLD");
        Participant second = registerParticipant(dataset,
                "EUW1_200", 4, "player-puuid", "LatestName", "NEW");

        assertSame(first.player(), second.player());
        assertEquals(Player.IdentityType.PERSISTENT, first.player().identityType());
        assertTrue(first.player().isPersistent());
        assertSame(first.player(), dataset.findPlayer("player-puuid").orElseThrow());
        assertSame(firstMatch, first.match());
        assertSame(secondMatch, second.match());
        assertTrue(first.player().participants().contains(first));
        assertTrue(first.player().participants().contains(second));
        assertTrue(firstMatch.participants().contains(first));
        assertTrue(secondMatch.participants().contains(second));
        assertSame(first, firstMatch.findParticipant(1).orElseThrow());
        assertSame(second, secondMatch.findParticipant(4).orElseThrow());
        assertTrue(firstMatch.findParticipant(4).isEmpty());
        assertEquals(Optional.of("LatestName"), first.player().latestGameName());
        assertEquals(Optional.of("NEW"), first.player().latestTagline());
        assertEquals(Optional.of("EarlierName"), first.gameName());
        assertEquals(Optional.of("OLD"), first.tagline());
    }

    @Test
    void rejectedParticipantRegistrationsDoNotChangeEitherRelationship() {
        MatchDataset dataset = new MatchDataset();
        Match match = registerMatch(dataset, "NA1_100");
        Participant original = registerParticipant(dataset,
                "NA1_100", 1, "player-puuid", "PlayerName", "TAG");

        assertThrows(IllegalArgumentException.class, () -> registerParticipant(dataset,
                "NA1_100", 1, "another-puuid", "AnotherName", "OTHER"));
        assertThrows(IllegalArgumentException.class, () -> registerParticipant(dataset,
                "NA1_100", 0, "third-puuid", "ThirdName", "THIRD"));

        assertEquals(1, match.participants().size());
        assertSame(original, match.findParticipant(1).orElseThrow());
        assertEquals(1, original.player().participants().size());
        assertEquals(1, dataset.players().size());
        assertTrue(dataset.findPlayer("another-puuid").isEmpty());
        assertTrue(dataset.findPlayer("third-puuid").isEmpty());
    }

    @Test
    void botPuuidGetsDistinctMatchLocalIdentitiesWithinAndAcrossMatches() {
        MatchDataset dataset = new MatchDataset();
        Match match = registerMatch(dataset, "NA1_bots");
        Match otherMatch = registerMatch(dataset, "EUW1_bots");

        Participant higherParticipantId = registerParticipant(dataset,
                "NA1_bots", 10, "BOT", "Ziggs bot", "BOT");
        Participant lowerParticipantId = registerParticipant(dataset,
                "NA1_bots", 6, "BOT", "Caitlyn bot", "BOT");
        Participant otherMatchBot = registerParticipant(dataset,
                "EUW1_bots", 10, "BOT", "Ziggs bot", "BOT");

        assertFalse(higherParticipantId.player().isPersistent());
        assertEquals(Player.IdentityType.MATCH_LOCAL, higherParticipantId.player().identityType());
        assertEquals("BOT", higherParticipantId.player().puuid());
        assertEquals(Optional.of("NA1_bots"), higherParticipantId.player().localMatchId());
        assertEquals(OptionalInt.of(10), higherParticipantId.player().localParticipantId());
        assertFalse(lowerParticipantId.player().isPersistent());
        assertFalse(otherMatchBot.player().isPersistent());
        assertNotSame(higherParticipantId.player(), lowerParticipantId.player());
        assertNotSame(higherParticipantId.player(), otherMatchBot.player());
        assertNotSame(lowerParticipantId.player(), otherMatchBot.player());
        assertEquals(2, match.participants().size());
        assertSame(higherParticipantId, match.findParticipant(10).orElseThrow());
        assertSame(lowerParticipantId, match.findParticipant(6).orElseThrow());
        assertSame(otherMatchBot, otherMatch.findParticipant(10).orElseThrow());
        assertTrue(higherParticipantId.player().participants().contains(higherParticipantId));
        assertFalse(higherParticipantId.player().participants().contains(lowerParticipantId));
        assertFalse(higherParticipantId.player().participants().contains(otherMatchBot));
        assertEquals(0, dataset.players().size());
        assertTrue(dataset.findPlayer("BOT").isEmpty());
        assertTrue(higherParticipantId.player().latestGameName().isEmpty());
    }

    @Test
    void displayNameDoesNotDetermineWhetherAnIdentityIsPersistent() {
        MatchDataset dataset = new MatchDataset();
        registerMatch(dataset, "NA1_display_name");

        Participant participant = registerParticipant(dataset,
                "NA1_display_name", 1, "real-puuid", "Ziggs bot", "BOT");

        assertTrue(participant.player().isPersistent());
        assertSame(participant.player(), dataset.findPlayer("real-puuid").orElseThrow());
        assertTrue(dataset.findPlayer("BOT").isEmpty());
    }

    @Test
    void relationshipCollectionsAreUnmodifiableLiveViews() {
        MatchDataset dataset = new MatchDataset();
        Collection<Match> matchesView = dataset.matches();
        Collection<Player> playersView = dataset.players();
        Match firstMatch = registerMatch(dataset, "NA1_100");
        Collection<Participant> firstMatchView = firstMatch.participants();
        Participant first = registerParticipant(dataset,
                "NA1_100", 1, "player-puuid", "PlayerName", "TAG");
        Collection<Participant> playerView = first.player().participants();

        Match secondMatch = registerMatch(dataset, "NA1_200");
        Collection<Participant> secondMatchView = secondMatch.participants();
        Participant second = registerParticipant(dataset,
                "NA1_200", 2, "player-puuid", "PlayerName", "TAG");

        assertEquals(2, matchesView.size());
        assertEquals(1, playersView.size());
        assertEquals(1, firstMatchView.size());
        assertEquals(2, playerView.size());
        assertEquals(1, secondMatchView.size());
        assertTrue(playerView.contains(second));
        assertThrows(UnsupportedOperationException.class, matchesView::clear);
        assertThrows(UnsupportedOperationException.class, playersView::clear);
        assertThrows(UnsupportedOperationException.class, firstMatchView::clear);
        assertThrows(UnsupportedOperationException.class, playerView::clear);
        assertThrows(UnsupportedOperationException.class, secondMatchView::clear);
    }

    @Test
    void loadingMatchesOutOfOrderKeepsChronologicallyLatestIdentity() {
        MatchDataset dataset = new MatchDataset();
        registerMatch(dataset, "NA1_older", Instant.parse("2025-01-01T00:00:00Z"));
        registerMatch(dataset, "NA1_newer", Instant.parse("2025-01-02T00:00:00Z"));

        Participant newer = registerParticipant(dataset,
                "NA1_newer", 2, "player-puuid", "NewerName", "NEW");
        Participant older = registerParticipant(dataset,
                "NA1_older", 1, "player-puuid", "OlderName", "OLD");

        assertSame(newer.player(), older.player());
        assertEquals(Optional.of("NewerName"), older.player().latestGameName());
        assertEquals(Optional.of("NEW"), older.player().latestTagline());
        assertEquals(Optional.of("OlderName"), older.gameName());
        assertEquals(Optional.of("OLD"), older.tagline());
    }

    @Test
    void identityChronologyPrefersStartThenCreationThenEndTimestamp() {
        MatchDataset dataset = new MatchDataset();
        registerMatch(
                dataset,
                "NA1_003_start",
                Optional.of(Instant.parse("2025-04-01T00:00:00Z")),
                Optional.of(Instant.parse("2025-04-03T00:00:00Z")),
                Optional.of(Instant.parse("2025-04-09T00:00:00Z")));
        registerMatch(
                dataset,
                "NA1_002_creation",
                Optional.of(Instant.parse("2025-04-04T00:00:00Z")),
                Optional.empty(),
                Optional.of(Instant.parse("2025-04-02T00:00:00Z")));
        registerMatch(
                dataset,
                "NA1_001_end",
                Optional.empty(),
                Optional.empty(),
                Optional.of(Instant.parse("2025-04-05T00:00:00Z")));

        registerParticipant(dataset, "NA1_001_end", 1, "player-puuid", "EndFallback", "END");
        registerParticipant(dataset, "NA1_002_creation", 2, "player-puuid", "CreationTime", "CREATE");
        registerParticipant(dataset, "NA1_003_start", 3, "player-puuid", "StartTime", "START");

        assertEquals(
                Optional.of("EndFallback"),
                dataset.findPlayer("player-puuid").orElseThrow().latestGameName());
    }

    @Test
    void equalTimestampsResolveByMatchIdIndependentOfRegistrationOrder() {
        Instant timestamp = Instant.parse("2025-02-03T00:00:00Z");
        MatchDataset firstOrder = new MatchDataset();
        registerMatch(firstOrder, "NA1_100", timestamp);
        registerMatch(firstOrder, "NA1_200", timestamp);
        registerParticipant(firstOrder, "NA1_100", 1, "player-puuid", "LowerId", "LOW");
        registerParticipant(firstOrder, "NA1_200", 2, "player-puuid", "HigherId", "HIGH");

        MatchDataset reverseOrder = new MatchDataset();
        registerMatch(reverseOrder, "NA1_200", timestamp);
        registerMatch(reverseOrder, "NA1_100", timestamp);
        registerParticipant(reverseOrder, "NA1_200", 2, "player-puuid", "HigherId", "HIGH");
        registerParticipant(reverseOrder, "NA1_100", 1, "player-puuid", "LowerId", "LOW");

        assertEquals(
                Optional.of("HigherId"),
                firstOrder.findPlayer("player-puuid").orElseThrow().latestGameName());
        assertEquals(
                Optional.of("HigherId"),
                reverseOrder.findPlayer("player-puuid").orElseThrow().latestGameName());

        MatchDataset undatedOrder = new MatchDataset();
        registerMatch(undatedOrder, "NA1_100");
        registerMatch(undatedOrder, "NA1_200");
        registerParticipant(undatedOrder, "NA1_100", 1, "player-puuid", "LowerId", "LOW");
        registerParticipant(undatedOrder, "NA1_200", 2, "player-puuid", "HigherId", "HIGH");

        MatchDataset reverseUndatedOrder = new MatchDataset();
        registerMatch(reverseUndatedOrder, "NA1_200");
        registerMatch(reverseUndatedOrder, "NA1_100");
        registerParticipant(reverseUndatedOrder, "NA1_200", 2, "player-puuid", "HigherId", "HIGH");
        registerParticipant(reverseUndatedOrder, "NA1_100", 1, "player-puuid", "LowerId", "LOW");

        assertEquals(
                Optional.of("HigherId"),
                undatedOrder.findPlayer("player-puuid").orElseThrow().latestGameName());
        assertEquals(
                Optional.of("HigherId"),
                reverseUndatedOrder.findPlayer("player-puuid").orElseThrow().latestGameName());
    }

    @Test
    void missingTimestampsAndIncompleteRiotIdsDoNotEraseKnownIdentity() {
        MatchDataset dataset = new MatchDataset();
        Match undatedMatch = registerMatch(dataset, "ZZZ_999");
        registerMatch(dataset, "NA1_dated", Instant.parse("2025-03-01T00:00:00Z"));
        registerMatch(dataset, "NA1_missing_name", Instant.parse("2025-03-02T00:00:00Z"));
        registerMatch(dataset, "NA1_empty_name", Instant.parse("2025-03-03T00:00:00Z"));
        registerMatch(dataset, "NA1_missing_tag", Instant.parse("2025-03-04T00:00:00Z"));
        registerMatch(dataset, "NA1_empty_tag", Instant.parse("2025-03-05T00:00:00Z"));

        Participant dated = registerParticipant(dataset,
                "NA1_dated", 1, "player-puuid", "KnownName", "KNOWN");
        registerParticipant(dataset, "ZZZ_999", 2, "player-puuid", "UndatedName", "UNDATED");
        Participant missingName = registerParticipant(dataset,
                "NA1_missing_name", 3, "player-puuid", null, "MISSING");
        Participant emptyName = registerParticipant(dataset,
                "NA1_empty_name", 4, "player-puuid", "", "EMPTY");
        Participant missingTagline = registerParticipant(dataset,
                "NA1_missing_tag", 5, "player-puuid", "MissingTagline", null);
        Participant emptyTagline = registerParticipant(dataset,
                "NA1_empty_tag", 6, "player-puuid", "EmptyTagline", "");

        assertTrue(undatedMatch.gameCreationTimestamp().isEmpty());
        assertTrue(undatedMatch.gameStartTimestamp().isEmpty());
        assertTrue(undatedMatch.gameEndTimestamp().isEmpty());
        assertEquals(Optional.empty(), missingName.gameName());
        assertEquals(Optional.of(""), emptyName.gameName());
        assertEquals(Optional.empty(), missingTagline.tagline());
        assertEquals(Optional.of(""), emptyTagline.tagline());
        assertEquals(Optional.of("KnownName"), dated.player().latestGameName());
        assertEquals(Optional.of("KNOWN"), dated.player().latestTagline());

        Participant noIdentity = registerParticipant(dataset,
                "NA1_empty_tag", 7, "unknown-puuid", "", null);
        assertTrue(noIdentity.player().latestGameName().isEmpty());
        assertTrue(noIdentity.player().latestTagline().isEmpty());
    }

    private static Match registerMatch(MatchDataset dataset, String matchId) {
        return registerMatch(dataset, matchId, Optional.empty(), Optional.empty(), Optional.empty());
    }

    private static Match registerMatch(MatchDataset dataset, String matchId, Instant gameStartTimestamp) {
        return registerMatch(
                dataset,
                matchId,
                Optional.empty(),
                Optional.of(gameStartTimestamp),
                Optional.empty());
    }

    private static Match registerMatch(
            MatchDataset dataset,
            String matchId,
            Optional<Instant> gameCreationTimestamp,
            Optional<Instant> gameStartTimestamp,
            Optional<Instant> gameEndTimestamp) {
        Match.Metadata metadata = new Match.Metadata(
                123456L,
                gameCreationTimestamp,
                gameStartTimestamp,
                gameEndTimestamp,
                Duration.ofMinutes(30),
                "15.1.1",
                "CLASSIC",
                "MATCHED_GAME",
                "GameComplete",
                11,
                420,
                "NA1",
                "");
        return dataset.registerMatch(matchId, metadata);
    }

    private static Participant registerParticipant(
            MatchDataset dataset,
            String matchId,
            int participantId,
            String puuid,
            String gameName,
            String tagline) {
        Participant.Statistics statistics = new Participant.Statistics(
                0,
                "",
                0,
                0,
                OptionalInt.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                OptionalInt.empty(),
                0,
                0,
                0,
                0,
                0,
                OptionalInt.empty(),
                0,
                List.of(0, 0, 0, 0, 0, 0, 0));
        return dataset.registerParticipant(matchId, participantId, puuid, gameName, tagline, statistics);
    }
}
