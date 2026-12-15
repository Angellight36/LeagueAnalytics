package com.angellight.leagueanalytics.http;

import java.net.URLEncoder;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;

import org.junit.jupiter.api.Test;

import com.angellight.leagueanalytics.model.DataDragonDataset;
import com.angellight.leagueanalytics.model.Match;
import com.angellight.leagueanalytics.model.MatchDataset;
import com.angellight.leagueanalytics.model.Participant;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies safe object navigation and rendering over local HTTP. */
public final class ObjectExplorerServerTest {
    private static final String ANGELLIGHT_PUUID = "PUUID/angellight &one";
    private static final String HASHBROWN_PUUID = "PUUID/hashbrown";
    private static final String MATCH_ONE = "NA1_shared_a";
    private static final String MATCH_TWO = "NA1_shared_b";
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Test
    void traversesCanonicalPlayersAcrossMatchesAndParticipants() throws Exception {
        MatchDataset dataset = createDataset();
        try (ObjectExplorerServer server = new ObjectExplorerServer(dataset, 0)) {
            server.start();
            HttpClient client = HttpClient.newHttpClient();

            JsonNode datasetObject = getJson(client, server.baseUri(), "/api/").path("object");
            assertEquals(2, member(datasetObject, "players").path("size").intValue());
            assertEquals(2, member(datasetObject, "matches").path("size").intValue());
            assertEquals(200, get(client, server.baseUri(), "/").statusCode());

            JsonNode originalPlayer = getJson(client, server.baseUri(), "/api/players/" + encodePath(ANGELLIGHT_PUUID))
                    .path("object");
            assertEquals(ANGELLIGHT_PUUID, originalPlayer.path("id").stringValue());

            JsonNode participant = traverseParticipant(client, server.baseUri(), originalPlayer, MATCH_ONE, 1);
            JsonNode matchLink = member(participant, "match");
            JsonNode firstMatch = getJson(client, server.baseUri(), matchLink.path("url").stringValue()).path("object");
            JsonNode hashbrownParticipantRef = participantReference(firstMatch, MATCH_ONE, 2);
            JsonNode hashbrownParticipant = getJson(
                    client,
                    server.baseUri(),
                    hashbrownParticipantRef.path("url").stringValue()).path("object");
            JsonNode hashbrownPlayerLink = member(hashbrownParticipant, "player");
            assertEquals(HASHBROWN_PUUID, hashbrownPlayerLink.path("id").stringValue());

            JsonNode hashbrownPlayer = getJson(
                    client,
                    server.baseUri(),
                    hashbrownPlayerLink.path("url").stringValue()).path("object");
            JsonNode secondMatchParticipant = traverseParticipant(
                    client, server.baseUri(), hashbrownPlayer, MATCH_TWO, 2);
            JsonNode secondMatchLink = member(secondMatchParticipant, "match");
            JsonNode secondMatch = getJson(
                    client,
                    server.baseUri(),
                    secondMatchLink.path("url").stringValue()).path("object");
            JsonNode angellightParticipantRef = participantReference(secondMatch, MATCH_TWO, 1);
            JsonNode returnedParticipant = getJson(
                    client,
                    server.baseUri(),
                    angellightParticipantRef.path("url").stringValue()).path("object");
            JsonNode returnedPlayerLink = member(returnedParticipant, "player");

            assertEquals(originalPlayer.path("id").stringValue(), returnedPlayerLink.path("id").stringValue());
            assertEquals(originalPlayer.path("url").stringValue(), returnedPlayerLink.path("url").stringValue());
            assertEquals("reference", returnedPlayerLink.path("kind").stringValue());
            assertTrue(OBJECT_MAPPER.writeValueAsString(returnedParticipant).length() < 10_000,
                    "Participant responses should link to relationships instead of recursively embedding them.");
        }
    }

    @Test
    void exposesDistinctNavigableReferencesForMatchLocalBotIdentities() throws Exception {
        MatchDataset dataset = new MatchDataset();
        dataset.registerMatch("NA1_bot_a", metadata(100L, 420));
        dataset.registerMatch("NA1_bot_b", metadata(200L, 420));
        register(dataset, "NA1_bot_a", 3, "BOT", "Same bot name", "BOT");
        register(dataset, "NA1_bot_a", 4, "BOT", "Same bot name", "BOT");
        register(dataset, "NA1_bot_b", 3, "BOT", "Same bot name", "BOT");

        try (ObjectExplorerServer server = new ObjectExplorerServer(dataset, 0)) {
            server.start();
            HttpClient client = HttpClient.newHttpClient();
            JsonNode firstBotParticipant = getJson(client, server.baseUri(),
                    "/api/matches/NA1_bot_a/participants/3").path("object");
            JsonNode secondBotParticipant = getJson(client, server.baseUri(),
                    "/api/matches/NA1_bot_a/participants/4").path("object");
            JsonNode otherMatchBotParticipant = getJson(client, server.baseUri(),
                    "/api/matches/NA1_bot_b/participants/3").path("object");
            JsonNode firstPlayerReference = member(firstBotParticipant, "player");
            JsonNode secondPlayerReference = member(secondBotParticipant, "player");
            JsonNode otherMatchPlayerReference = member(otherMatchBotParticipant, "player");
            String firstUrl = firstPlayerReference.path("url").stringValue();
            String secondUrl = secondPlayerReference.path("url").stringValue();
            String otherMatchUrl = otherMatchPlayerReference.path("url").stringValue();

            assertEquals("BOT@NA1_bot_a/3", firstPlayerReference.path("id").stringValue());
            assertFalse(firstUrl.equals(secondUrl));
            assertFalse(firstUrl.equals(otherMatchUrl));
            assertFalse(secondUrl.equals(otherMatchUrl));
            assertEquals("/api/bot-identities/NA1_bot_a/3", firstUrl);
            assertEquals("/api/bot-identities/NA1_bot_a/4", secondUrl);
            assertEquals("/api/bot-identities/NA1_bot_b/3", otherMatchUrl);

            for (String botUrl : List.of(firstUrl, secondUrl, otherMatchUrl)) {
                JsonNode botIdentity = getJson(client, server.baseUri(), botUrl).path("object");
                assertEquals("BOT", member(botIdentity, "puuid").path("value").stringValue());
                assertEquals("MATCH_LOCAL", member(botIdentity, "identityType").path("value").stringValue());
                assertFalse(member(botIdentity, "isPersistent").path("value").booleanValue());
                assertEquals(1, member(botIdentity, "participants").path("size").intValue());
            }
            assertEquals(404, get(client, server.baseUri(), "/api/players/BOT").statusCode());
            assertEquals(0, getJson(client, server.baseUri(), "/api/players")
                    .path("object").path("size").intValue());

            String botHtml = get(client, server.baseUri(), "/bot-identities/NA1_bot_a/3").body();
            assertTrue(botHtml.contains("BOT participant #3"));
            assertTrue(botHtml.contains("NA1_bot_a"));
            assertTrue(botHtml.contains("Participant ID"));
        }
    }

    @Test
    void rendersAbortedMatchesAndMissingValuesWithoutInventingMetadata() throws Exception {
        MatchDataset dataset = new MatchDataset();
        Match.Metadata aborted = new Match.Metadata(
                0L, Optional.empty(), Optional.empty(), Optional.empty(), Duration.ZERO,
                "", "", "", "Abort_Unexpected", 0, 0, "", "");
        dataset.registerMatch("NA1_aborted_ui", aborted);

        try (ObjectExplorerServer server = new ObjectExplorerServer(dataset, 0)) {
            server.start();
            HttpResponse<String> response = get(
                    HttpClient.newHttpClient(), server.baseUri(), "/matches/NA1_aborted_ui");

            assertEquals(200, response.statusCode());
            assertTrue(response.body().contains("<title>NA1_aborted_ui · LeagueAnalytics</title>"));
            assertFalse(response.body().contains("<title> · NA1_aborted_ui"));
            assertTrue(response.body().contains("Date not recorded"));
            assertTrue(response.body().contains("0s"));
            assertTrue(response.body().contains("Empty string"));
            assertTrue(response.body().contains("Abort_Unexpected"));
            assertTrue(response.body().contains("This match has no participant records."));
        }
    }

    @Test
    void preservesZeroTeamIdInMatchAndParticipantViews() throws Exception {
        MatchDataset dataset = new MatchDataset();
        dataset.registerMatch("NA1_zero_team", metadata(300L, 420));
        Participant.Statistics statistics = new Participant.Statistics(
                266, "Aatrox", 18, 0, OptionalInt.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.of(false), OptionalInt.empty(),
                1, 2, 3, 4_000, 3_000, OptionalInt.empty(), 0, List.of(0, 0, 0, 0, 0, 0, 0));
        dataset.registerParticipant("NA1_zero_team", 1, "zero-team-puuid", "Player", "TAG", statistics);

        try (ObjectExplorerServer server = new ObjectExplorerServer(dataset, 0)) {
            server.start();
            HttpClient client = HttpClient.newHttpClient();
            String matchHtml = get(client, server.baseUri(), "/matches/NA1_zero_team").body();
            String participantHtml = get(client, server.baseUri(),
                    "/matches/NA1_zero_team/participants/1").body();

            assertTrue(matchHtml.contains("Team 0"));
            assertTrue(participantHtml.contains("<dt>Team</dt><dd>0</dd>"));
            assertTrue(participantHtml.contains("Not recorded"));
        }
    }

    @Test
    void keepsGenericInspectorAsTheFallbackForUnsupportedPageValues() {
        MatchDataset dataset = createDataset();
        DataDragonDataset dataDragon = new DataDragonDataset();
        InspectionContext context = new InspectionContext(1, 25, "/fallback", false);
        ExplorerPage page = new ExplorerPage("Raw value", "fallback", "fallback-data",
                "/fallback", Optional.empty());
        Map<String, Object> inspection = new ObjectInspector().inspectRoot("Raw value", "fallback-data", context);

        String html = new HtmlPageRenderer().render(page, inspection, dataset, dataDragon, context);

        assertTrue(html.contains("Object inspector"));
        assertTrue(html.contains("fallback-data"));
        assertTrue(html.contains("Raw JSON"));
        assertFalse(html.contains("Detailed object inspector"));
    }

    @Test
    void escapesHtmlEncodesIdentifiersAndSearchesHistoricalRiotIds() throws Exception {
        MatchDataset dataset = createDataset();
        try (ObjectExplorerServer server = new ObjectExplorerServer(dataset, 0)) {
            server.start();
            HttpClient client = HttpClient.newHttpClient();
            String participantPath = "/matches/" + MATCH_ONE + "/participants/1";
            HttpResponse<String> participantHtml = get(client, server.baseUri(), participantPath);

            assertEquals(200, participantHtml.statusCode());
            assertTrue(participantHtml.body().contains("&lt;img src=x onerror=alert(1)&gt;"));
            assertFalse(participantHtml.body().contains("<img src=x onerror=alert(1)>"));
            assertTrue(participantHtml.body().contains("href=\"/players/PUUID%2Fangellight%20%26one\""));

            String encodedPuuidPath = "/players/" + encodePath(ANGELLIGHT_PUUID);
            assertEquals(200, get(client, server.baseUri(), encodedPuuidPath).statusCode());
            HttpResponse<String> riotIdSearch = get(
                    client,
                    server.baseUri(),
                    "/players?q=Angellight36%23DARK");
            assertEquals(200, riotIdSearch.statusCode());
            assertTrue(riotIdSearch.body().contains("PUUID%2Fangellight%20%26one"));
            HttpResponse<String> puuidSearch = get(
                    client,
                    server.baseUri(),
                    "/players?q=" + encodeQuery("angellight &one"));
            assertEquals(200, puuidSearch.statusCode());
            assertTrue(puuidSearch.body().contains("Angellight36#DARK"));
            assertFalse(puuidSearch.body().contains("HASHBROWN#4840"));
        }
    }

    @Test
    void exposesNewAttributesInHtmlAndNonRecursiveJson() throws Exception {
        MatchDataset dataset = createDataset();
        try (ObjectExplorerServer server = new ObjectExplorerServer(dataset, 0)) {
            server.start();
            HttpClient client = HttpClient.newHttpClient();

            JsonNode json = getJson(client, server.baseUri(), "/api/matches/" + MATCH_ONE + "/participants/1");
            JsonNode object = json.path("object");
            assertEquals("object", object.path("kind").stringValue());
            assertEquals(MATCH_ONE + "/1", object.path("id").stringValue());
            assertEquals("value", member(object, "championId").path("kind").stringValue());
            assertEquals(266, member(object, "championId").path("value").intValue());
            assertEquals(9_500L, member(object, "goldEarned").path("value").longValue());
            assertEquals("record", member(object, "statistics").path("kind").stringValue());
            assertEquals("reference", member(object, "player").path("kind").stringValue());
            assertFalse(OBJECT_MAPPER.writeValueAsString(json).contains("addParticipant"));
            assertFalse(OBJECT_MAPPER.writeValueAsString(json).contains("toString"));

            HttpResponse<String> html = get(
                    client,
                    server.baseUri(),
                    "/matches/" + MATCH_ONE + "/participants/1");
            assertTrue(html.body().contains("Gold earned"));
            assertTrue(html.body().contains("9,500"));
            assertTrue(html.body().contains("Champion level"));
            assertTrue(html.body().contains("Detailed object inspector"));
            assertTrue(html.body().contains("/api/matches/" + MATCH_ONE + "/participants/1"));
        }
    }

    @Test
    void paginatesDirectoriesAndRejectsInvalidOrMutatingRequests() throws Exception {
        MatchDataset dataset = createDataset();
        Match match = dataset.findMatch(MATCH_TWO).orElseThrow();
        for (int participantId = 3; participantId <= 28; participantId++) {
            register(dataset, match.matchId(), participantId, "directory-player-" + participantId,
                    "Directory" + participantId, "TAG");
        }

        try (ObjectExplorerServer server = new ObjectExplorerServer(dataset, 0)) {
            server.start();
            HttpClient client = HttpClient.newHttpClient();
            JsonNode directory = getJson(client, server.baseUri(), "/api/players?page=2&pageSize=10").path("object");
            assertEquals(28, directory.path("size").intValue());
            assertEquals(2, directory.path("page").intValue());
            assertEquals(10, directory.path("items").size());
            assertTrue(directory.path("previousUrl").stringValue().contains("page=1"));
            assertTrue(directory.path("nextUrl").stringValue().contains("page=3"));

            assertEquals(400, get(client, server.baseUri(), "/players?page=0").statusCode());
            assertEquals(400, get(client, server.baseUri(), "/players?page=bad").statusCode());
            assertEquals(400, get(client, server.baseUri(), "/players?pageSize=101").statusCode());
            assertEquals(400, get(client, server.baseUri(), "/players?page=1&page=2").statusCode());
            assertEquals(400, get(client, server.baseUri(), "/api/players?invoke=addParticipant").statusCode());
            assertEquals(404, get(client, server.baseUri(), "/players/missing-puuid").statusCode());
            assertEquals(404, get(client, server.baseUri(), "/matches/" + MATCH_ONE + "/participants/99").statusCode());
            assertEquals(400, get(client, server.baseUri(), "/matches/" + MATCH_ONE + "/participants/nope").statusCode());
            assertEquals(405, post(client, server.baseUri(), "/api/players").statusCode());

            String playerHistoryPath = "/players/" + encodePath(ANGELLIGHT_PUUID) + "?page=1&pageSize=1";
            HttpResponse<String> playerHistory = get(client, server.baseUri(), playerHistoryPath);
            assertEquals(200, playerHistory.statusCode());
            assertTrue(playerHistory.body().contains("Next →"));
            assertTrue(playerHistory.body().contains("page=2"));
        }
    }

    private static JsonNode traverseParticipant(
            HttpClient client,
            URI baseUri,
            JsonNode playerObject,
            String matchId,
            int participantId) throws Exception {
        JsonNode participants = member(playerObject, "participants");
        for (JsonNode reference : participants.path("items")) {
            if (reference.path("id").stringValue().equals(matchId + "/" + participantId)) {
                return getJson(client, baseUri, reference.path("url").stringValue()).path("object");
            }
        }
        throw new AssertionError("No participant reference to " + matchId + " was present.");
    }

    private static JsonNode participantReference(JsonNode matchObject, String matchId, int participantId) {
        JsonNode participants = member(matchObject, "participants");
        for (JsonNode reference : participants.path("items")) {
            if (reference.path("id").stringValue().equals(matchId + "/" + participantId)) {
                return reference;
            }
        }
        throw new AssertionError("No participant reference for " + matchId + "/" + participantId + " was present.");
    }

    private static JsonNode member(JsonNode objectNode, String name) {
        for (JsonNode member : objectNode.path("members")) {
            if (member.path("name").stringValue().equals(name)) {
                return member;
            }
        }
        throw new AssertionError("No inspected member named " + name + " was present.");
    }

    private static JsonNode getJson(HttpClient client, URI baseUri, String path) throws Exception {
        HttpResponse<String> response = get(client, baseUri, path);
        assertEquals(200, response.statusCode(), response.body());
        return OBJECT_MAPPER.readTree(response.body());
    }

    private static HttpResponse<String> get(HttpClient client, URI baseUri, String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(baseUri.resolve(path)).GET().build();
        return client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static HttpResponse<String> post(HttpClient client, URI baseUri, String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(baseUri.resolve(path))
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static MatchDataset createDataset() {
        MatchDataset dataset = new MatchDataset();
        Match.Metadata firstMetadata = metadata(100L, 420);
        Match.Metadata secondMetadata = metadata(200L, 440);
        dataset.registerMatch(MATCH_ONE, firstMetadata);
        dataset.registerMatch(MATCH_TWO, secondMetadata);
        register(dataset, MATCH_ONE, 1, ANGELLIGHT_PUUID, "Angellight36", "DARK");
        register(dataset, MATCH_ONE, 2, HASHBROWN_PUUID, "HASHBROWN", "4840");
        register(dataset, MATCH_TWO, 1, ANGELLIGHT_PUUID, "Angellight36", "DARK");
        register(dataset, MATCH_TWO, 2, HASHBROWN_PUUID, "HASHBROWN", "4840");
        return dataset;
    }

    private static Match.Metadata metadata(long timestamp, int queueId) {
        return new Match.Metadata(
                timestamp,
                Optional.of(Instant.ofEpochMilli(timestamp - 1_000)),
                Optional.of(Instant.ofEpochMilli(timestamp)),
                Optional.of(Instant.ofEpochMilli(timestamp + 60_000)),
                Duration.ofMinutes(30),
                "15.1.1",
                "CLASSIC",
                "MATCHED_GAME",
                "GameComplete",
                11,
                queueId,
                "NA1",
                "");
    }

    private static Participant register(
            MatchDataset dataset,
            String matchId,
            int participantId,
            String puuid,
            String gameName,
            String tagline) {
        String championName = puuid.equals(ANGELLIGHT_PUUID) ? "<img src=x onerror=alert(1)>" : "Morgana";
        Participant.Statistics statistics = new Participant.Statistics(
                puuid.equals(ANGELLIGHT_PUUID) ? 266 : 25,
                championName,
                18,
                participantId % 2 == 0 ? 200 : 100,
                OptionalInt.empty(),
                Optional.of("TOP"),
                Optional.of("TOP"),
                Optional.of("TOP"),
                Optional.of("SOLO"),
                Optional.of(participantId % 2 != 0),
                OptionalInt.empty(),
                3,
                2,
                4,
                9_500,
                8_000,
                OptionalInt.of(150),
                12,
                List.of(1001, 2003, 0, 0, 0, 0, 3340));
        return dataset.registerParticipant(matchId, participantId, puuid, gameName, tagline, statistics);
    }

    private static String encodePath(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static String encodeQuery(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
