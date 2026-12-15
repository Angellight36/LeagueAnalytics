package com.angellight.leagueanalytics.archive;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.zip.GZIPOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.angellight.leagueanalytics.archive.TimelineArchiveLoader.LoadReport;
import com.angellight.leagueanalytics.model.Match;
import com.angellight.leagueanalytics.model.MatchDataset;
import com.angellight.leagueanalytics.model.MatchTimeline;
import com.angellight.leagueanalytics.model.Participant;
import com.angellight.leagueanalytics.model.TimelineEvent;
import com.angellight.leagueanalytics.model.TimelineFrame;

/** Verifies timeline archive parsing, relationship validation, and aborted timeline preservation. */
class TimelineArchiveLoaderTest {
    @Test
    void loadsCompressedTimelineAndLinksCanonicalParticipants(@TempDir Path archiveDirectory) throws IOException {
        MatchDataset dataset = datasetWithMatch("NA1_201", 123L, "GameComplete", true);
        writeTimeline(archiveDirectory, "timeline.json.gz", timelineJson(
                "NA1_201", 123L, "GameComplete", "metadata-only-puuid", "player-puuid",
                "60000", """
                        {
                          "timestamp": 0,
                          "participantFrames": {
                            "1": {"participantId": 1, "currentGold": 500,
                              "position": {"x": 1, "y": 2},
                              "futureField": {"values": [1, null, "preserved"]}}
                          },
                          "events": [{"type": "ITEM_PURCHASED", "timestamp": 0,
                            "realTimestamp": 1700000000000, "participantId": 1, "itemId": 1001,
                            "assistingParticipantIds": [1, 2],
                            "extra": {"values": [1, null, "future"]}, "nullable": null}]
                        },
                        {"timestamp": 60000, "participantFrames": null, "events": []}
                        """));

        LoadReport report = new TimelineArchiveLoader().load(archiveDirectory, dataset);
        Match match = dataset.findMatch("NA1_201").orElseThrow();
        MatchTimeline timeline = match.timeline().orElseThrow();
        Participant participant = match.findParticipant(1).orElseThrow();
        TimelineFrame firstFrame = timeline.frames().getFirst();
        TimelineEvent event = firstFrame.events().orElseThrow().getFirst();

        assertEquals(1, report.filesDiscovered());
        assertEquals(1, report.successfullyLoadedTimelines());
        assertEquals(2, report.frames());
        assertEquals(1, report.participantFrames());
        assertEquals(1, report.events());
        assertEquals(1, report.unresolvedParticipantReferences().size());
        assertEquals(2, report.unresolvedParticipantReferences().getFirst().participantId());
        assertTrue(report.rejectedFiles().isEmpty());
        assertSame(match, timeline.match());
        assertSame(timeline, match.timeline().orElseThrow());
        assertEquals(Optional.of("2"), timeline.dataVersion());
        assertEquals(Optional.of(List.of("metadata-only-puuid")), timeline.metadataParticipantPuuids());
        assertSame(participant, timeline.findParticipant(1).orElseThrow());
        assertSame(timeline, firstFrame.timeline());
        assertEquals(0, firstFrame.timestampMillis());
        assertSame(participant, firstFrame.findParticipantFrame(1).orElseThrow().participant());
        assertEquals(new BigDecimal("500"),
                firstFrame.findParticipantFrame(1).orElseThrow().fields().get("currentGold"));
        assertEquals("preserved", nestedList(firstFrame.findParticipantFrame(1).orElseThrow()
                .fields().get("futureField")).get(2));
        assertEquals("ITEM_PURCHASED", event.type());
        assertEquals(OptionalLong.of(0), event.timestampMillis());
        assertEquals(OptionalLong.of(1700000000000L), event.realTimestampMillis());
        assertEquals(new BigDecimal("1001"), event.fields().get("itemId"));
        assertEquals(3, event.participantReferences().size());
        assertSame(participant, event.participantReferences().getFirst().participant().orElseThrow());
        assertEquals("assistingParticipantIds[0]", event.participantReferences().get(1).fieldName());
        assertTrue(event.participantReferences().get(1).participant().isPresent());
        assertEquals("assistingParticipantIds[1]", event.participantReferences().get(2).fieldName());
        assertTrue(event.participantReferences().get(2).participant().isEmpty());
        assertTrue(event.fields().containsKey("nullable"));
        assertNull(event.fields().get("nullable"));
        assertFalse(firstFrame.events().orElseThrow().isEmpty());
        assertTrue(timeline.frames().get(1).participantFrames().isEmpty());
        assertTrue(timeline.frames().get(1).events().orElseThrow().isEmpty());
    }

    @Test
    void loadsAbortedTimelineWithZeroIntervalAndMetadataOnlyPuuids(@TempDir Path archiveDirectory)
            throws IOException {
        MatchDataset dataset = datasetWithMatch("NA1_abort", 0L, "Abort_Unexpected", false);
        writeTimeline(archiveDirectory, "aborted.json.gz", timelineJson(
                "NA1_abort", 0L, "Abort_Unexpected", "one", "", "0",
                """
                        {"timestamp": 0, "participantFrames": null,
                          "events": [{"type": "GAME_END", "timestamp": 0,
                            "gameId": 5530550996, "winningTeam": 0}]}
                        """));

        LoadReport report = new TimelineArchiveLoader().load(archiveDirectory, dataset);
        MatchTimeline timeline = dataset.findMatch("NA1_abort").orElseThrow().timeline().orElseThrow();

        assertEquals(1, report.successfullyLoadedTimelines());
        assertEquals(OptionalLong.of(0), timeline.frameIntervalMillis());
        assertEquals(List.of("one"), timeline.metadataParticipantPuuids().orElseThrow());
        assertTrue(timeline.participants().isEmpty());
        assertTrue(timeline.frames().getFirst().participantFrames().isEmpty());
        assertEquals("GAME_END", timeline.frames().getFirst().events().orElseThrow().getFirst().type());
    }

    @Test
    void resolvesDuplicateBotPuuidsToTheirMatchLocalParticipants(@TempDir Path archiveDirectory) throws IOException {
        MatchDataset dataset = new MatchDataset();
        Match.Metadata metadata = new Match.Metadata(
                321L, Optional.empty(), Optional.empty(), Optional.empty(), Duration.ofMinutes(1),
                "15.1.1", "CLASSIC", "MATCHED_GAME", "GameComplete", 11, 420, "NA1", "");
        Match match = dataset.registerMatch("NA1_bots", metadata);
        Participant first = dataset.registerParticipant(
                match.matchId(), 6, "BOT", "Bot", "BOT", simpleStatistics());
        Participant second = dataset.registerParticipant(
                match.matchId(), 10, "BOT", "Bot", "BOT", simpleStatistics());
        writeTimeline(archiveDirectory, "bots.json.gz", """
                {
                  "metadata": {"matchId":"NA1_bots", "participants":["BOT", "BOT"]},
                  "info": {
                    "gameId":321, "frameInterval":60000, "endOfGameResult":"GameComplete",
                    "participants":[
                      {"participantId":6,"puuid":"BOT"},
                      {"participantId":10,"puuid":"BOT"}
                    ],
                    "frames":[{
                      "timestamp":0,
                      "participantFrames":{
                        "6":{"participantId":6,"currentGold":0},
                        "10":{"participantId":10,"currentGold":0}
                      },
                      "events":[
                        {"type":"LEVEL_UP","timestamp":0,"participantId":6},
                        {"type":"LEVEL_UP","timestamp":0,"participantId":10}
                      ]
                    }]
                  }
                }
                """);

        LoadReport report = new TimelineArchiveLoader().load(archiveDirectory, dataset);
        MatchTimeline timeline = match.timeline().orElseThrow();

        assertEquals(1, report.successfullyLoadedTimelines());
        assertTrue(report.unresolvedParticipantReferences().isEmpty());
        assertSame(first, timeline.findParticipant(6).orElseThrow());
        assertSame(second, timeline.findParticipant(10).orElseThrow());
        assertEquals("BOT", timeline.findParticipant(6).orElseThrow().player().puuid());
        assertEquals("BOT", timeline.findParticipant(10).orElseThrow().player().puuid());
        assertSame(first, timeline.frames().getFirst().findParticipantFrame(6).orElseThrow().participant());
        assertSame(second, timeline.frames().getFirst().findParticipantFrame(10).orElseThrow().participant());
        assertSame(first, timeline.frames().getFirst().events().orElseThrow().getFirst()
                .participantReferences().getFirst().participant().orElseThrow());
        assertSame(second, timeline.frames().getFirst().events().orElseThrow().get(1)
                .participantReferences().getFirst().participant().orElseThrow());
    }

    @Test
    void rejectsMalformedAndRelationshipMismatchedTimelinesWithoutAttachingThem(@TempDir Path archiveDirectory)
            throws IOException {
        MatchDataset dataset = datasetWithMatch("NA1_203", 123L, "GameComplete", true);
        writeTimeline(archiveDirectory, "a-malformed.json.gz", "{".repeat(40));
        writeTimeline(archiveDirectory, "b-mismatch.json.gz", timelineJson(
                "NA1_203", 123L, "GameComplete", "player-puuid", "different-puuid", "60000",
                emptyFrameJson()));

        LoadReport report = new TimelineArchiveLoader().load(archiveDirectory, dataset);

        assertEquals(2, report.filesDiscovered());
        assertEquals(0, report.successfullyLoadedTimelines());
        assertEquals(2, report.rejectedFiles().size());
        assertTrue(report.rejectedFiles().getFirst().reason().contains("malformed JSON"));
        assertTrue(report.rejectedFiles().get(1).reason().contains("timeline relationship rejected"));
        assertTrue(dataset.findMatch("NA1_203").orElseThrow().timeline().isEmpty());
    }

    @Test
    void rejectsMissingRequiredFieldsAndDuplicateTimelines(@TempDir Path archiveDirectory) throws IOException {
        MatchDataset dataset = datasetWithMatch("NA1_204", 124L, "GameComplete", true);
        writeTimeline(archiveDirectory, "a-missing.json.gz", """
                {"metadata":{"matchId":"NA1_204"},"info":{"gameId":124,"endOfGameResult":"GameComplete",
                "frameInterval":60000,"participants":[{"participantId":1,"puuid":"player-puuid"}]}}
                """);
        writeTimeline(archiveDirectory, "b-valid.json.gz", timelineJson(
                "NA1_204", 124L, "GameComplete", "player-puuid", "player-puuid", "60000",
                emptyFrameJson()));
        writeTimeline(archiveDirectory, "c-duplicate.json.gz", timelineJson(
                "NA1_204", 124L, "GameComplete", "player-puuid", "player-puuid", "60000",
                emptyFrameJson()));

        LoadReport report = new TimelineArchiveLoader().load(archiveDirectory, dataset);

        assertEquals(3, report.filesDiscovered());
        assertEquals(1, report.successfullyLoadedTimelines());
        assertEquals(2, report.rejectedFiles().size());
        assertTrue(report.rejectedFiles().getFirst().reason().contains("missing required field info.frames"));
        assertTrue(report.rejectedFiles().get(1).reason().contains("timeline relationship rejected"));
        assertEquals(1, dataset.findMatch("NA1_204").orElseThrow().timeline().orElseThrow().frames().size());
    }

    @Test
    void rejectsEventParticipantReferencesFromAnotherMatchBeforeAttachingTimeline() {
        MatchDataset dataset = datasetWithMatch("NA1_target", 125L, "GameComplete", true);
        Match target = dataset.findMatch("NA1_target").orElseThrow();
        Match.Metadata otherMetadata = new Match.Metadata(
                125L, Optional.empty(), Optional.empty(), Optional.empty(), Duration.ZERO,
                "15.1.1", "CLASSIC", "MATCHED_GAME", "GameComplete", 0, 0, "NA1", "");
        dataset.registerMatch("NA1_other", otherMetadata);
        Participant otherParticipant = dataset.registerParticipant(
                "NA1_other", 1, "other-player", "Other", "TAG", simpleStatistics());

        TimelineEvent event = new TimelineEvent(
                "LEVEL_UP", OptionalLong.of(0), OptionalLong.empty(),
                java.util.Map.of("participantId", 1),
                List.of(new TimelineEvent.ParticipantReference(
                        "participantId", 1, Optional.of(otherParticipant))));
        MatchTimeline.Data timelineData = new MatchTimeline.Data(
                Optional.of("2"), Optional.of(List.of("player-puuid")), java.util.Map.of(),
                target.gameId(), OptionalLong.of(60_000), target.endOfGameResult(),
                List.of(new MatchTimeline.ParticipantData(1, Optional.of("player-puuid"))),
                java.util.Map.of(), List.of(new TimelineFrame.Data(0, Optional.empty(),
                        Optional.of(List.of(event)), java.util.Map.of())));

        assertThrows(IllegalArgumentException.class, () -> dataset.registerTimeline(target.matchId(), timelineData));
        assertTrue(target.timeline().isEmpty());
    }

    private static MatchDataset datasetWithMatch(String matchId, long gameId, String result, boolean withParticipant) {
        MatchDataset dataset = new MatchDataset();
        Match.Metadata metadata = new Match.Metadata(
                gameId, Optional.empty(), Optional.empty(), Optional.empty(), Duration.ZERO,
                "15.1.1", "CLASSIC", "MATCHED_GAME", result, 0, 0, "NA1", "");
        dataset.registerMatch(matchId, metadata);
        if (withParticipant) {
            Participant.Statistics statistics = new Participant.Statistics(
                    0, "", 0, 0, OptionalInt.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                    Optional.empty(), Optional.empty(), OptionalInt.empty(), 0, 0, 0, 0, 0,
                    OptionalInt.empty(), 0, List.of(0, 0, 0, 0, 0, 0, 0));
            dataset.registerParticipant(matchId, 1, "player-puuid", "Player", "TAG", statistics);
        }
        return dataset;
    }

    private static Participant.Statistics simpleStatistics() {
        return new Participant.Statistics(
                0, "", 0, 0, OptionalInt.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), OptionalInt.empty(), 0, 0, 0, 0, 0,
                OptionalInt.empty(), 0, List.of(0, 0, 0, 0, 0, 0, 0));
    }

    private static String timelineJson(
            String matchId,
            long gameId,
            String endOfGameResult,
            String metadataPuuid,
            String infoPuuid,
            String frameInterval,
            String frames) {
        String metadataParticipants = metadataPuuid.isEmpty() ? "" : "\"" + metadataPuuid + "\"";
        String infoParticipants = infoPuuid.isEmpty() ? "" : "{\"participantId\":1,\"puuid\":\"" + infoPuuid + "\"}";
        return """
                {
                  "metadata": {"dataVersion":"2", "matchId":"%s", "participants":[%s], "futureMeta":true},
                  "info": {"gameId":%d, "frameInterval":%s, "endOfGameResult":"%s",
                    "participants":[%s], "frames":[%s], "futureInfo":{"field":"preserved"}}
                }
                """.formatted(matchId, metadataParticipants, gameId, frameInterval,
                endOfGameResult, infoParticipants, frames);
    }

    private static void writeTimeline(Path directory, String fileName, String json) throws IOException {
        try (GZIPOutputStream output = new GZIPOutputStream(Files.newOutputStream(directory.resolve(fileName)))) {
            output.write(json.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static String emptyFrameJson() {
        return "{\"timestamp\":0,\"participantFrames\":{},\"events\":[]}";
    }

    @SuppressWarnings("unchecked")
    private static List<Object> nestedList(Object value) {
        return (List<Object>) ((java.util.Map<String, Object>) value).get("values");
    }
}
