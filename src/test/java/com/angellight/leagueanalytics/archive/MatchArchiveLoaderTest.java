package com.angellight.leagueanalytics.archive;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.zip.GZIPOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.angellight.leagueanalytics.archive.MatchArchiveLoader.LoadReport;
import com.angellight.leagueanalytics.archive.MatchArchiveLoader.RejectedFile;
import com.angellight.leagueanalytics.model.Match;
import com.angellight.leagueanalytics.model.MatchDataset;
import com.angellight.leagueanalytics.model.Participant;
import com.angellight.leagueanalytics.model.ChampionDefinition;
import com.angellight.leagueanalytics.model.DataDragonDataset;
import com.angellight.leagueanalytics.model.GameVersion;
import com.angellight.leagueanalytics.model.ItemDefinition;
import com.angellight.leagueanalytics.model.RuneDefinition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies compressed match archive loading and rejection behavior. */
public final class MatchArchiveLoaderTest {
    @Test
    void loadsCompressedMatchMetadataAndParticipants(@TempDir Path archiveDirectory) throws IOException {
        long startTime = 1_735_689_600_000L;
        writeCompressedMatch(
                archiveDirectory,
                "valid.json.gz",
                matchJson("NA1_101", 123456L, startTime, "15.7.1+build", "GameComplete",
                        participantJson(1, "player-puuid", "PlayerName", "TAG")));

        MatchDataset dataset = new MatchDataset();
        LoadReport report = new MatchArchiveLoader().load(archiveDirectory, dataset);
        Match match = dataset.findMatch("NA1_101").orElseThrow();
        Participant participant = match.findParticipant(1).orElseThrow();

        assertEquals(1, report.filesDiscovered());
        assertEquals(1, report.successfullyLoadedMatches());
        assertEquals(1, report.completedMatches());
        assertEquals(0, report.abortedMatches());
        assertEquals(1, report.totalParticipants());
        assertEquals(1, report.persistentPlayers());
        assertEquals(0, report.botParticipants());
        assertTrue(report.rejectedFiles().isEmpty());
        assertEquals(123456L, match.gameId());
        assertEquals(Optional.of(Instant.ofEpochMilli(startTime - 1_000)), match.gameCreationTimestamp());
        assertEquals(Optional.of(Instant.ofEpochMilli(startTime)), match.gameStartTimestamp());
        assertEquals(Optional.of(Instant.ofEpochMilli(startTime + 60_000)), match.gameEndTimestamp());
        assertEquals(Duration.ofSeconds(60), match.gameDuration());
        assertEquals("15.7.1+build", match.gameVersion());
        assertEquals("CLASSIC", match.gameMode());
        assertEquals("MATCHED_GAME", match.gameType());
        assertEquals("GameComplete", match.endOfGameResult());
        assertEquals(11, match.mapId());
        assertEquals(420, match.queueId());
        assertEquals("NA1", match.platformId());
        assertEquals("", match.tournamentCode());
        assertSame(dataset.findPlayer("player-puuid").orElseThrow(), participant.player());
        assertEquals(Optional.of("PlayerName"), participant.gameName());
        assertEquals(Optional.of("TAG"), participant.tagline());
        assertEquals(266, participant.championId());
        assertEquals("Aatrox", participant.championName());
        assertEquals(18, participant.championLevel());
        assertEquals(100, participant.teamId());
        assertTrue(participant.playerSubteamId().isEmpty());
        assertEquals(Optional.of("TOP"), participant.teamPosition());
        assertEquals(Optional.of("TOP"), participant.individualPosition());
        assertEquals(Optional.of("TOP"), participant.lane());
        assertEquals(Optional.of("SOLO"), participant.role());
        assertEquals(Optional.of(true), participant.win());
        assertTrue(participant.placement().isEmpty());
        assertEquals(3, participant.kills());
        assertEquals(2, participant.deaths());
        assertEquals(4, participant.assists());
        assertEquals(10000L, participant.goldEarned());
        assertEquals(9000L, participant.goldSpent());
        assertEquals(200, participant.laneMinionsKilled().orElseThrow());
        assertEquals(20, participant.neutralMinionsKilled());
        assertEquals(List.of(1001, 2003, 0, 0, 0, 0, 3340), participant.inventorySlots());
        assertEquals(2, participant.perks().orElseThrow().styles().orElseThrow().size());
        assertEquals(List.of(8112, 8347), participant.perks().orElseThrow().styles().orElseThrow().stream()
                .flatMap(style -> style.selections().orElseThrow().stream())
                .map(selection -> selection.runeId().orElseThrow())
                .toList());
        assertEquals(-2, participant.perks().orElseThrow().styles().orElseThrow().get(1)
                .selections().orElseThrow().getFirst().var1().orElseThrow());
    }

    @Test
    void resolvesParticipantDefinitionsFromOnlyTheExactMappedGameVersion(@TempDir Path archiveDirectory)
            throws IOException {
        writeCompressedMatch(
                archiveDirectory,
                "versioned.json.gz",
                matchJson("NA1_versioned", 123456L, 1_735_689_600_000L,
                        "15.7.1+build", "GameComplete",
                        participantJson(1, "player-puuid", "PlayerName", "TAG")));

        DataDragonDataset dataDragon = new DataDragonDataset();
        MatchDataset matches = new MatchDataset(dataDragon);
        new MatchArchiveLoader().load(archiveDirectory, matches);
        Match match = matches.findMatch("NA1_versioned").orElseThrow();
        Participant participant = match.findParticipant(1).orElseThrow();
        assertTrue(match.dataDragonVersion().isEmpty());

        dataDragon.registerPatchMetadata("15.1.1", Map.of("15.7.1+build",
                new DataDragonDataset.PatchMapping("15.1.1", OptionalInt.of(1))));
        GameVersion version = dataDragon.registerGameVersion("15.1.1");
        ChampionDefinition champion = dataDragon.registerChampionDefinition(version, 266,
                new ChampionDefinition.Attributes(Optional.of("Aatrox"), Optional.of("Aatrox"),
                        Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty()));
        ItemDefinition firstItem = dataDragon.registerItemDefinition(version, 1001,
                itemAttributes("Boots"));
        ItemDefinition lastItem = dataDragon.registerItemDefinition(version, 3340,
                itemAttributes("Warding Totem"));
        RuneDefinition rune = dataDragon.registerRuneDefinition(version, 8112,
                new RuneDefinition.Attributes(Optional.of("Electrocute"), Optional.of("Electrocute"),
                        Optional.empty(), Optional.empty(), 8100, Optional.empty(), Optional.empty(), 0, 0));

        assertSame(version, match.dataDragonVersion().orElseThrow());
        assertSame(champion, participant.championDefinition().orElseThrow());
        assertEquals(List.of(Optional.of(firstItem.id()), Optional.empty(), Optional.empty(), Optional.empty(),
                        Optional.empty(), Optional.empty(), Optional.of(lastItem.id())),
                participant.itemDefinitions().stream().map(item -> item.map(ItemDefinition::id)).toList());
        assertEquals(List.of(Optional.of(rune.id()), Optional.empty()), participant.runeDefinitions().stream()
                .map(definition -> definition.map(RuneDefinition::id)).toList());
    }

    @Test
    void doesNotSubstituteDefinitionsWhenTheExactPatchMappingIsMissing(@TempDir Path archiveDirectory)
            throws IOException {
        writeCompressedMatch(
                archiveDirectory,
                "unmapped.json.gz",
                matchJson("NA1_unmapped", 123456L, 1_735_689_600_000L,
                        "15.7.2+build", "GameComplete",
                        participantJson(1, "player-puuid", "PlayerName", "TAG")));

        DataDragonDataset dataDragon = new DataDragonDataset();
        dataDragon.registerPatchMetadata("15.1.1", Map.of("15.7.1+build",
                new DataDragonDataset.PatchMapping("15.1.1", OptionalInt.of(1))));
        GameVersion availableVersion = dataDragon.registerGameVersion("15.1.1");
        dataDragon.registerChampionDefinition(availableVersion, 266,
                new ChampionDefinition.Attributes(Optional.of("Aatrox"), Optional.of("Aatrox"),
                        Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty()));
        MatchDataset matches = new MatchDataset(dataDragon);

        new MatchArchiveLoader().load(archiveDirectory, matches);
        Match match = matches.findMatch("NA1_unmapped").orElseThrow();
        Participant participant = match.findParticipant(1).orElseThrow();

        assertTrue(match.dataDragonVersion().isEmpty());
        assertTrue(participant.championDefinition().isEmpty());
    }

    @Test
    void preservesOptionalValuesZeroStatsAndEmptyInventorySlots(@TempDir Path archiveDirectory)
            throws IOException {
        String participant = participantJson(1, "player-puuid", "PlayerName", "TAG")
                .replace("\"championId\": 266", "\"championId\": 0")
                .replace("\"championName\": \"Aatrox\"", "\"championName\": \"\"")
                .replace("\"champLevel\": 18", "\"champLevel\": 0")
                .replace("\"teamId\": 100", "\"teamId\": 0")
                .replace("\"playerSubteamId\": 0", "\"playerSubteamId\": 4")
                .replace("\"teamPosition\": \"TOP\"", "\"teamPosition\": \"\"")
                .replace("\"individualPosition\": \"TOP\"", "\"individualPosition\": null")
                .replace("\"lane\": \"TOP\",", "")
                .replace("\"role\": \"SOLO\"", "\"role\": \"NONE\"")
                .replace("\"win\": true", "\"win\": false")
                .replace("\"placement\": 0", "\"placement\": 2")
                .replace("\"kills\": 3", "\"kills\": 0")
                .replace("\"deaths\": 2", "\"deaths\": 0")
                .replace("\"assists\": 4", "\"assists\": 0")
                .replace("\"goldEarned\": 10000", "\"goldEarned\": 0")
                .replace("\"goldSpent\": 9000", "\"goldSpent\": 0")
                .replace("\"totalMinionsKilled\": 200", "\"totalMinionsKilled\": 0")
                .replace("\"neutralMinionsKilled\": 20", "\"neutralMinionsKilled\": 0")
                .replace("\"item1\": 2003", "\"item1\": 0");
        writeCompressedMatch(
                archiveDirectory,
                "optional-values.json.gz",
                matchJson("NA1_optional", 10L, 1_000L, "15.1.1", "GameComplete", participant));

        MatchDataset dataset = new MatchDataset();
        new MatchArchiveLoader().load(archiveDirectory, dataset);
        Participant loaded = dataset.findMatch("NA1_optional").orElseThrow().findParticipant(1).orElseThrow();

        assertEquals(0, loaded.championId());
        assertEquals("", loaded.championName());
        assertEquals(0, loaded.championLevel());
        assertEquals(0, loaded.teamId());
        assertEquals(OptionalInt.of(4), loaded.playerSubteamId());
        assertEquals(Optional.of(""), loaded.teamPosition());
        assertTrue(loaded.individualPosition().isEmpty());
        assertTrue(loaded.lane().isEmpty());
        assertEquals(Optional.of("NONE"), loaded.role());
        assertEquals(Optional.of(false), loaded.win());
        assertEquals(OptionalInt.of(2), loaded.placement());
        assertEquals(0, loaded.kills());
        assertEquals(0, loaded.deaths());
        assertEquals(0, loaded.assists());
        assertEquals(0L, loaded.goldEarned());
        assertEquals(0L, loaded.goldSpent());
        assertEquals(OptionalInt.of(0), loaded.laneMinionsKilled());
        assertEquals(0, loaded.neutralMinionsKilled());
        assertEquals(List.of(1001, 0, 0, 0, 0, 0, 3340), loaded.inventorySlots());
    }

    @Test
    void reusesPlayersAndKeepsLatestIdentityIndependentOfFileOrder(@TempDir Path archiveDirectory)
            throws IOException {
        writeCompressedMatch(
                archiveDirectory,
                "a-newer.json.gz",
                matchJson("NA1_newer", 200L, 2_000L, "new-version", "GameComplete",
                        participantJson(2, "shared-puuid", "NewName", "NEW")));
        writeCompressedMatch(
                archiveDirectory,
                "z-older.json.gz",
                matchJson("NA1_older", 100L, 1_000L, "old-version", "GameComplete",
                        participantJson(1, "shared-puuid", "OldName", "OLD")));

        MatchDataset dataset = new MatchDataset();
        LoadReport report = new MatchArchiveLoader().load(archiveDirectory, dataset);
        Match newer = dataset.findMatch("NA1_newer").orElseThrow();
        Match older = dataset.findMatch("NA1_older").orElseThrow();

        assertEquals(2, report.successfullyLoadedMatches());
        assertEquals(2, report.totalParticipants());
        assertSame(newer.findParticipant(2).orElseThrow().player(), older.findParticipant(1).orElseThrow().player());
        assertEquals(Optional.of("NewName"), dataset.findPlayer("shared-puuid").orElseThrow().latestGameName());
        assertEquals(Optional.of("NEW"), dataset.findPlayer("shared-puuid").orElseThrow().latestTagline());
    }

    @Test
    void acceptsRepeatedBotPuuidAndPreservesEachRecordedRiotId(@TempDir Path archiveDirectory)
            throws IOException {
        String participants = participantJson(10, "BOT", "Ziggs bot", "BOT")
                + ", " + participantJson(6, "BOT", "Caitlyn bot", "BOT");
        writeCompressedMatch(
                archiveDirectory,
                "bots.json.gz",
                matchJson("NA1_bots", 10L, 1_000L, "15.1.1", "GameComplete", participants));

        MatchDataset dataset = new MatchDataset();
        LoadReport report = new MatchArchiveLoader().load(archiveDirectory, dataset);
        Match match = dataset.findMatch("NA1_bots").orElseThrow();
        Participant higherId = match.findParticipant(10).orElseThrow();
        Participant lowerId = match.findParticipant(6).orElseThrow();

        assertEquals(1, report.successfullyLoadedMatches());
        assertEquals(2, report.totalParticipants());
        assertEquals(0, report.persistentPlayers());
        assertEquals(2, report.botParticipants());
        assertNotSame(higherId.player(), lowerId.player());
        assertFalse(higherId.player().isPersistent());
        assertFalse(lowerId.player().isPersistent());
        assertEquals("BOT", higherId.player().puuid());
        assertTrue(dataset.findPlayer("BOT").isEmpty());
        assertEquals(Optional.of("Ziggs bot"), higherId.gameName());
        assertEquals(Optional.of("Caitlyn bot"), lowerId.gameName());
        assertTrue(higherId.player().latestGameName().isEmpty());
    }

    @Test
    void preservesConfirmedAbortedMatchesWithZeroParticipants(@TempDir Path archiveDirectory) throws IOException {
        String abortedJson = """
                {
                  "metadata": {"matchId": "NA1_5530550996"},
                  "info": {
                    "gameId": 0,
                    "gameCreation": 0,
                    "gameStartTimestamp": 0,
                    "gameEndTimestamp": 1775363898678,
                    "gameDuration": 0,
                    "gameVersion": "",
                    "gameMode": "",
                    "gameType": "",
                    "endOfGameResult": "Abort_Unexpected",
                    "mapId": 0,
                    "queueId": 0,
                    "platformId": "",
                    "tournamentCode": "",
                    "participants": []
                  }
                }
                """;
        writeCompressedMatch(archiveDirectory, "NA1_5530550996.json.gz", abortedJson);

        MatchDataset dataset = new MatchDataset();
        LoadReport report = new MatchArchiveLoader().load(archiveDirectory, dataset);
        Match aborted = dataset.findMatch("NA1_5530550996").orElseThrow();

        assertEquals(1, report.successfullyLoadedMatches());
        assertEquals(0, report.completedMatches());
        assertEquals(1, report.abortedMatches());
        assertEquals(0, report.totalParticipants());
        assertTrue(aborted.gameCreationTimestamp().isEmpty());
        assertTrue(aborted.gameStartTimestamp().isEmpty());
        assertEquals(Optional.of(Instant.ofEpochMilli(1775363898678L)), aborted.gameEndTimestamp());
        assertEquals(Duration.ZERO, aborted.gameDuration());
        assertEquals("", aborted.gameVersion());
        assertTrue(aborted.participants().isEmpty());
    }

    @Test
    void rejectsMalformedJsonAndContinuesWithIndependentFiles(@TempDir Path archiveDirectory) throws IOException {
        writeCompressedMatch(archiveDirectory, "a-malformed.json.gz", "{ malformed JSON");
        writeCompressedMatch(
                archiveDirectory,
                "b-valid.json.gz",
                matchJson("NA1_valid", 10L, 1_000L, "15.1.1", "GameComplete", ""));

        MatchDataset dataset = new MatchDataset();
        LoadReport report = new MatchArchiveLoader().load(archiveDirectory, dataset);

        assertEquals(2, report.filesDiscovered());
        assertEquals(1, report.successfullyLoadedMatches());
        assertEquals(1, report.rejectedFiles().size());
        assertEquals("a-malformed.json.gz", report.rejectedFiles().getFirst().fileName());
        assertTrue(report.rejectedFiles().getFirst().reason().startsWith("malformed JSON:"));
        assertTrue(dataset.findMatch("NA1_valid").isPresent());
    }

    @Test
    void rejectsMissingRequiredParticipantIdentityWithoutPartialRegistration(@TempDir Path archiveDirectory)
            throws IOException {
        String participants = participantJson(1, "valid-puuid", "Valid", "TAG")
                + ", {\"participantId\":2,\"riotIdGameName\":\"No PUUID\",\"riotIdTagline\":\"TAG\"}";
        writeCompressedMatch(
                archiveDirectory,
                "missing-puuid.json.gz",
                matchJson("NA1_missing", 10L, 1_000L, "15.1.1", "GameComplete", participants));

        MatchDataset dataset = new MatchDataset();
        LoadReport report = new MatchArchiveLoader().load(archiveDirectory, dataset);

        assertEquals(0, report.successfullyLoadedMatches());
        assertEquals(1, report.rejectedFiles().size());
        assertTrue(report.rejectedFiles().getFirst().reason().contains("info.participants[1].puuid"));
        assertTrue(dataset.matches().isEmpty());
        assertTrue(dataset.players().isEmpty());
    }

    @Test
    void rejectsMissingRequiredInventorySlotWithoutPartialRegistration(@TempDir Path archiveDirectory)
            throws IOException {
        String participant = participantJson(1, "player-puuid", "PlayerName", "TAG")
                .replace("\"item4\": 0,\n", "");
        writeCompressedMatch(
                archiveDirectory,
                "missing-item.json.gz",
                matchJson("NA1_missing_item", 10L, 1_000L, "15.1.1", "GameComplete", participant));

        MatchDataset dataset = new MatchDataset();
        LoadReport report = new MatchArchiveLoader().load(archiveDirectory, dataset);

        assertEquals(0, report.successfullyLoadedMatches());
        assertEquals(1, report.rejectedFiles().size());
        assertTrue(report.rejectedFiles().getFirst().reason().contains("item4"));
        assertTrue(dataset.matches().isEmpty());
        assertTrue(dataset.players().isEmpty());
    }

    @Test
    void rejectsDuplicateMatchIdsWithoutAddingDuplicateParticipants(@TempDir Path archiveDirectory)
            throws IOException {
        writeCompressedMatch(
                archiveDirectory,
                "a-first.json.gz",
                matchJson("NA1_duplicate", 10L, 1_000L, "15.1.1", "GameComplete",
                        participantJson(1, "first-puuid", "First", "ONE")));
        writeCompressedMatch(
                archiveDirectory,
                "b-duplicate.json.gz",
                matchJson("NA1_duplicate", 20L, 2_000L, "15.1.2", "GameComplete",
                        participantJson(2, "second-puuid", "Second", "TWO")));

        MatchDataset dataset = new MatchDataset();
        LoadReport report = new MatchArchiveLoader().load(archiveDirectory, dataset);

        assertEquals(2, report.filesDiscovered());
        assertEquals(1, report.successfullyLoadedMatches());
        assertEquals(1, report.totalParticipants());
        assertEquals(1, report.rejectedFiles().size());
        RejectedFile rejectedFile = report.rejectedFiles().getFirst();
        assertEquals("b-duplicate.json.gz", rejectedFile.fileName());
        assertTrue(rejectedFile.reason().contains("duplicate match ID NA1_duplicate"));
        assertEquals(1, dataset.matches().size());
        assertEquals(1, dataset.players().size());
        assertTrue(dataset.findPlayer("second-puuid").isEmpty());
    }

    private static String matchJson(
            String matchId,
            long gameId,
            long gameStartTimestamp,
            String gameVersion,
            String endOfGameResult,
            String participants) {
        return """
                {
                  "metadata": {"matchId": "%s"},
                  "info": {
                    "gameId": %d,
                    "gameCreation": %d,
                    "gameStartTimestamp": %d,
                    "gameEndTimestamp": %d,
                    "gameDuration": 60,
                    "gameVersion": "%s",
                    "gameMode": "CLASSIC",
                    "gameType": "MATCHED_GAME",
                    "endOfGameResult": "%s",
                    "mapId": 11,
                    "queueId": 420,
                    "platformId": "NA1",
                    "tournamentCode": "",
                    "participants": [%s]
                  }
                }
                """.formatted(
                        matchId,
                        gameId,
                        gameStartTimestamp - 1_000,
                        gameStartTimestamp,
                        gameStartTimestamp + 60_000,
                        gameVersion,
                        endOfGameResult,
                        participants);
    }

    private static String participantJson(int participantId, String puuid, String gameName, String tagline) {
        return """
                {
                  "participantId": %d,
                  "puuid": "%s",
                  "riotIdGameName": "%s",
                  "riotIdTagline": "%s",
                  "championId": 266,
                  "championName": "Aatrox",
                  "champLevel": 18,
                  "teamId": 100,
                  "playerSubteamId": 0,
                  "teamPosition": "TOP",
                  "individualPosition": "TOP",
                  "lane": "TOP",
                  "role": "SOLO",
                  "win": true,
                  "placement": 0,
                  "kills": 3,
                  "deaths": 2,
                  "assists": 4,
                  "goldEarned": 10000,
                  "goldSpent": 9000,
                  "totalMinionsKilled": 200,
                  "neutralMinionsKilled": 20,
                  "item0": 1001,
                  "item1": 2003,
                  "item2": 0,
                  "item3": 0,
                  "item4": 0,
                  "item5": 0,
                  "item6": 3340,
                  "perks": {
                    "statPerks": {"defense": 5001, "flex": 5008, "offense": 5005},
                    "styles": [
                      {"description": "primaryStyle", "style": 8100, "selections": [
                        {"perk": 8112, "var1": 1, "var2": 2, "var3": 3}
                      ]},
                      {"description": "secondaryStyle", "style": 8300, "selections": [
                        {"perk": 8347, "var1": -2, "var2": 0, "var3": 0}
                      ]}
                    ]
                  }
                }
                """.formatted(participantId, puuid, gameName, tagline).strip();
    }

    private static Path writeCompressedMatch(Path directory, String fileName, String json) throws IOException {
        Path file = directory.resolve(fileName);
        try (GZIPOutputStream gzip = new GZIPOutputStream(Files.newOutputStream(file))) {
            gzip.write(json.getBytes(StandardCharsets.UTF_8));
        }
        return file;
    }

    private static ItemDefinition.Attributes itemAttributes(String name) {
        return new ItemDefinition.Attributes(Optional.of(name), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
    }
}
