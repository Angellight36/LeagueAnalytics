package com.angellight.leagueanalytics;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies the application summary and Jackson's compressed JSON path. */
public final class LeagueAnalyticsSmokeTest {
    @Test
    void startsApplicationForAnOptionalArchivePathAndPrintsItsSummary(@TempDir Path archiveDirectory)
            throws IOException {
        PrintStream console = System.out;
        ByteArrayOutputStream output = new ByteArrayOutputStream();

        try (PrintStream captured = new PrintStream(output, true, StandardCharsets.UTF_8)) {
            System.setOut(captured);
            LeagueAnalytics.main(new String[] {archiveDirectory.toString()});
        } finally {
            System.setOut(console);
        }

        String summary = output.toString(StandardCharsets.UTF_8);
        assertTrue(summary.contains("Match files discovered: 0"));
        assertTrue(summary.contains("Successfully loaded matches: 0"));
        assertTrue(summary.contains("Completed matches: 0"));
        assertTrue(summary.contains("Aborted matches: 0"));
        assertTrue(summary.contains("Persistent players: 0"));
        assertTrue(summary.contains("BOT participants: 0"));
        assertTrue(summary.contains("Total participants: 0"));
        assertTrue(summary.contains("Rejected files: 0"));
        assertTrue(summary.contains("Total loading time: "));
    }

    @Test
    void readsAndWritesJsonThroughGzipStream() throws IOException {
        String json = "{\"matchId\":\"NA1_123456\"}";
        byte[] compressedJson;

        try (ByteArrayOutputStream output = new ByteArrayOutputStream();
             GZIPOutputStream gzipOutput = new GZIPOutputStream(output)) {
            gzipOutput.write(json.getBytes(StandardCharsets.UTF_8));
            gzipOutput.finish();
            compressedJson = output.toByteArray();
        }

        ObjectMapper objectMapper = new ObjectMapper();
        JsonNode match;
        try (GZIPInputStream gzipInput = new GZIPInputStream(new ByteArrayInputStream(compressedJson))) {
            match = objectMapper.readTree(gzipInput);
        }

        assertEquals("NA1_123456", match.path("matchId").stringValue());
        assertEquals(json, objectMapper.writeValueAsString(match));
    }

    @Test
    void printsPlayerStatisticsWithArenaAndAbortedRecordsExcludedFromWinLoss(@TempDir Path archiveDirectory)
            throws IOException {
        writeCompressedMatch(
                archiveDirectory,
                "a-classic-win.json.gz",
                matchJson("NA1_win", 420, "CLASSIC", "GameComplete", 1_000L, "OldName", "ONE", 266,
                        "Aatrox", 100, "true", 0, 3, 2, 4, 10_000, 9_000));
        writeCompressedMatch(
                archiveDirectory,
                "b-classic-loss.json.gz",
                matchJson("NA1_loss", 420, "CLASSIC", "GameComplete", 2_000L, "Current", "TWO", 86,
                        "Garen", 200, "false", 0, 1, 7, 3, 12_000, 11_000));
        writeCompressedMatch(
                archiveDirectory,
                "c-arena.json.gz",
                matchJson("NA1_arena", 1700, "CHERRY", "GameComplete", 3_000L, "Current", "TWO", 0,
                        "", 0, "true", 2, 10, 6, 2, 8_000, 7_000));
        writeCompressedMatch(
                archiveDirectory,
                "d-aborted.json.gz",
                matchJson("NA1_aborted", 0, "CLASSIC", "Abort_Unexpected", 0L, "Current", "TWO", 266,
                        "Aatrox", 100, "true", 0, 50, 30, 10, 5_000, 4_000));

        PrintStream console = System.out;
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (PrintStream captured = new PrintStream(output, true, StandardCharsets.UTF_8)) {
            System.setOut(captured);
            LeagueAnalytics.main(new String[] {archiveDirectory.toString(), "OldName#ONE"});
        } finally {
            System.setOut(console);
        }

        String summary = output.toString(StandardCharsets.UTF_8);
        assertTrue(summary.contains("Latest known Riot ID: Current#TWO"));
        assertTrue(summary.contains("Total recorded participation count: 4"));
        assertTrue(summary.contains("Match counts by queue ID:"));
        assertTrue(summary.contains("420: 2"));
        assertTrue(summary.contains("1700: 1"));
        assertTrue(summary.contains("Match counts by champion:"));
        assertTrue(summary.contains("Aatrox (#266): 2"));
        assertTrue(summary.contains("Garen (#86): 1"));
        assertTrue(summary.contains("Kills / deaths / assists: 64 / 45 / 19"));
        assertTrue(summary.contains("Gold earned: 35000"));
        assertTrue(summary.contains("Gold spent: 31000"));
        assertTrue(summary.contains("Average gold earned per recorded participation: 8750.00 (35000 gold / 4 participations)"));
        assertTrue(summary.contains("Eligible records: 2"));
        assertTrue(summary.contains("Wins: 1"));
        assertTrue(summary.contains("Losses: 1"));
        assertTrue(summary.contains("Win rate: 50.00% (1 wins / 2 eligible records)"));
        assertTrue(summary.contains("Excluded Arena or placement records: 1"));
        assertTrue(summary.contains("Excluded aborted records: 1"));
    }

    private static String matchJson(
            String matchId,
            int queueId,
            String gameMode,
            String endOfGameResult,
            long timestamp,
            String gameName,
            String tagline,
            int championId,
            String championName,
            int teamId,
            String win,
            int placement,
            int kills,
            int deaths,
            int assists,
            int goldEarned,
            int goldSpent) {
        String participant = """
                {
                  "participantId": 1,
                  "puuid": "shared-puuid",
                  "riotIdGameName": "%s",
                  "riotIdTagline": "%s",
                  "championId": %d,
                  "championName": "%s",
                  "champLevel": 18,
                  "teamId": %d,
                  "playerSubteamId": 0,
                  "teamPosition": "TOP",
                  "individualPosition": "TOP",
                  "lane": "TOP",
                  "role": "SOLO",
                  "win": %s,
                  "placement": %d,
                  "kills": %d,
                  "deaths": %d,
                  "assists": %d,
                  "goldEarned": %d,
                  "goldSpent": %d,
                  "totalMinionsKilled": 200,
                  "neutralMinionsKilled": 20,
                  "item0": 1001,
                  "item1": 2003,
                  "item2": 0,
                  "item3": 0,
                  "item4": 0,
                  "item5": 0,
                  "item6": 3340
                }
                """.formatted(
                        gameName,
                        tagline,
                        championId,
                        championName,
                        teamId,
                        win,
                        placement,
                        kills,
                        deaths,
                        assists,
                        goldEarned,
                        goldSpent);
        return """
                {
                  "metadata": {"matchId": "%s"},
                  "info": {
                    "gameId": 123,
                    "gameCreation": %d,
                    "gameStartTimestamp": %d,
                    "gameEndTimestamp": %d,
                    "gameDuration": %d,
                    "gameVersion": "%s",
                    "gameMode": "%s",
                    "gameType": "MATCHED_GAME",
                    "endOfGameResult": "%s",
                    "mapId": 11,
                    "queueId": %d,
                    "platformId": "NA1",
                    "tournamentCode": "",
                    "participants": [%s]
                  }
                }
                """.formatted(
                        matchId,
                        timestamp,
                        timestamp,
                        timestamp,
                        timestamp == 0 ? 0 : 60,
                        timestamp == 0 ? "" : "15.1.1",
                        gameMode,
                        endOfGameResult,
                        queueId,
                        participant);
    }

    private static void writeCompressedMatch(Path archiveDirectory, String fileName, String json) throws IOException {
        Files.createDirectories(archiveDirectory);
        try (GZIPOutputStream gzipOutput = new GZIPOutputStream(Files.newOutputStream(archiveDirectory.resolve(fileName)))) {
            gzipOutput.write(json.getBytes(StandardCharsets.UTF_8));
        }
    }
}
