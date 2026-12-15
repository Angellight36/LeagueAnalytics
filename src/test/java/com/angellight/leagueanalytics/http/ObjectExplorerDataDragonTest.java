package com.angellight.leagueanalytics.http;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.ArrayList;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import com.angellight.leagueanalytics.model.ChampionDefinition;
import com.angellight.leagueanalytics.model.DataDragonDataset;
import com.angellight.leagueanalytics.model.GameVersion;
import com.angellight.leagueanalytics.model.ItemDefinition;
import com.angellight.leagueanalytics.model.Match;
import com.angellight.leagueanalytics.model.MatchDataset;
import com.angellight.leagueanalytics.model.MatchTimeline;
import com.angellight.leagueanalytics.model.Participant;
import com.angellight.leagueanalytics.model.RuneDefinition;
import com.angellight.leagueanalytics.model.TimelineEvent;
import com.angellight.leagueanalytics.model.TimelineFrame;
import com.angellight.leagueanalytics.model.TimelineParticipantFrame;

class ObjectExplorerDataDragonTest {
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Test
    void navigatesCanonicalItemsVersionsRecipesChampionsAndRunesWithoutRecursiveExpansion() throws Exception {
        DataDragonDataset dataDragon = createDataDragonDataset();
        try (ObjectExplorerServer server = new ObjectExplorerServer(new MatchDataset(), dataDragon, 0)) {
            server.start();
            HttpClient client = HttpClient.newHttpClient();

            JsonNode root = getJson(client, server.baseUri(), "/api/").path("object");
            JsonNode dataDragonReference = member(root, "dataDragon");
            assertEquals("reference", dataDragonReference.path("kind").stringValue());
            assertEquals("/api/datadragon", dataDragonReference.path("url").stringValue());

            JsonNode items = getJson(client, server.baseUri(), "/api/items").path("object");
            assertEquals(2, items.path("size").intValue());
            JsonNode secondItemsPage = getJson(client, server.baseUri(), "/api/items?page=2&pageSize=1").path("object");
            assertEquals(2, secondItemsPage.path("size").intValue());
            assertEquals(2, secondItemsPage.path("page").intValue());
            assertEquals(1, secondItemsPage.path("items").size());

            JsonNode item = getJson(client, server.baseUri(), "/api/items/3031").path("object");
            JsonNode historicalDefinitions = member(item, "definitions");
            assertEquals(2, historicalDefinitions.path("size").intValue());
            String firstDefinitionUrl = findReference(historicalDefinitions, "3031/15.20.1")
                    .path("url").stringValue();
            assertEquals("/api/items/3031/definitions/15.20.1", firstDefinitionUrl);

            JsonNode definition = getJson(client, server.baseUri(), firstDefinitionUrl).path("object");
            assertEquals("3031", member(definition, "item").path("id").stringValue());
            assertEquals("/api/items/3031", member(definition, "item").path("url").stringValue());
            assertEquals("/api/datadragon/versions/15.20.1", member(definition, "gameVersion")
                    .path("url").stringValue());
            JsonNode statistics = member(definition, "statistics").path("value");
            assertEquals("bonus", statistics.path("entries").get(0).path("key").path("value").stringValue());
            assertEquals(0, statistics.path("entries").get(0).path("value").path("value").intValue());
            JsonNode components = member(definition, "recipeComponents");
            assertEquals(2, components.path("size").intValue());
            assertEquals("1001/15.20.1", components.path("items").get(0).path("id").stringValue());
            assertEquals(components.path("items").get(0).path("url").stringValue(),
                    components.path("items").get(1).path("url").stringValue());

            JsonNode componentDefinition = getJson(
                    client, server.baseUri(), components.path("items").get(0).path("url").stringValue())
                    .path("object");
            assertEquals("1001", member(componentDefinition, "item").path("id").stringValue());

            JsonNode version = getJson(client, server.baseUri(), "/api/datadragon/versions/15.20.1")
                    .path("object");
            assertTrue(containsReference(member(version, "itemDefinitions"), "3031/15.20.1"));

            String itemDefinitionHtml = get(client, server.baseUri(), "/items/3031/definitions/15.20.1").body();
            assertTrue(itemDefinitionHtml.contains("Infinity Edge"));
            assertFalse(itemDefinitionHtml.contains("<rarityLegendary>"));
            assertTrue(itemDefinitionHtml.contains("No entries"));
            assertTrue(itemDefinitionHtml.contains(
                    "<a href=\"/datadragon/versions/15.20.1\">15.20.1</a>"));
            assertEquals(2, occurrences(itemDefinitionHtml,
                    "<li><a href=\"/items/1001/definitions/15.20.1\">Boots</a>"));
            assertTrue(itemDefinitionHtml.contains("<span><strong>Ancient</strong> power</span>"));
            assertTrue(itemDefinitionHtml.contains("&lt;script&gt;alert(1)&lt;/script&gt;"));
            assertFalse(itemDefinitionHtml.contains("<script>"));

            String versionHtml = get(client, server.baseUri(),
                    "/datadragon/versions/15.20.1?pageSize=1").body();
            assertTrue(versionHtml.contains("Champions in 15.20.1"));
            assertTrue(versionHtml.contains("Items in 15.20.1"));
            assertTrue(versionHtml.contains("Runes in 15.20.1"));
            assertTrue(versionHtml.contains("href=\"/items/1001/definitions/15.20.1\""));
            assertTrue(versionHtml.contains("/datadragon/versions/15.20.1?pageSize=1&amp;page=2"));

            JsonNode champion = getJson(client, server.baseUri(), "/api/champions/266").path("object");
            JsonNode championDefinitions = member(champion, "definitions");
            assertEquals(2, championDefinitions.path("size").intValue());
            String championDefinitionUrl = findReference(championDefinitions, "266/16.1.1")
                    .path("url").stringValue();
            JsonNode championDefinition = getJson(client, server.baseUri(), championDefinitionUrl).path("object");
            assertEquals("266", member(championDefinition, "champion").path("id").stringValue());

            JsonNode rune = getJson(client, server.baseUri(), "/api/runes/8112").path("object");
            JsonNode runeDefinitionReference = findReference(member(rune, "definitions"), "8112/15.20.1");
            JsonNode runeDefinition = getJson(
                    client, server.baseUri(), runeDefinitionReference.path("url").stringValue()).path("object");
            assertEquals(8100, member(runeDefinition, "pathId").path("value").intValue());
            assertEquals(0, member(runeDefinition, "slotIndex").path("value").intValue());

            String html = get(client, server.baseUri(), "/items").body();
            assertTrue(html.contains("href=\"/datadragon\""));
            assertTrue(html.contains("href=\"/champions\""));
            assertTrue(html.contains("href=\"/runes\""));
            String serialized = OBJECT_MAPPER.writeValueAsString(definition);
            assertFalse(serialized.contains("addDefinition"));
            assertFalse(serialized.contains("toString"));
            assertEquals(404, get(client, server.baseUri(), "/api/items/3031/definitions/17.1.1").statusCode());
            assertEquals(400, get(client, server.baseUri(), "/api/items/not-an-id").statusCode());
        }
    }

    @Test
    void participantExplorerLinksToDefinitionsResolvedByItsExactMatchVersion() throws Exception {
        DataDragonDataset dataDragon = createDataDragonDataset();
        dataDragon.registerPatchMetadata("16.1.1", Map.of("15.7.1+build",
                new DataDragonDataset.PatchMapping("15.20.1", OptionalInt.of(1))));
        MatchDataset matches = new MatchDataset(dataDragon);
        Match.Metadata metadata = new Match.Metadata(
                123L, Optional.empty(), Optional.empty(), Optional.empty(), Duration.ofMinutes(30),
                "15.7.1+build", "CLASSIC", "MATCHED_GAME", "GameComplete", 11, 420, "NA1", "");
        matches.registerMatch("NA1_test", metadata);
        Participant.RuneSelection selection = new Participant.RuneSelection(
                OptionalInt.of(8112), OptionalInt.of(0), OptionalInt.of(0), OptionalInt.of(0));
        Participant.RuneStyle style = new Participant.RuneStyle(
                Optional.of("primaryStyle"), OptionalInt.of(8100), Optional.of(List.of(selection)));
        Participant.Perks perks = new Participant.Perks(Optional.of(List.of(style)), Optional.empty());
        Participant.Statistics statistics = new Participant.Statistics(
                266, "Aatrox", 18, 100, OptionalInt.empty(), Optional.of("TOP"), Optional.of("TOP"),
                Optional.of("TOP"), Optional.of("SOLO"), Optional.of(true), OptionalInt.empty(),
                1, 2, 3, 10000, 9000, OptionalInt.of(200), 10,
                List.of(1001, 0, 0, 0, 0, 0, 3031),
                Optional.of(perks));
        matches.registerParticipant("NA1_test", 1, "player-puuid", "Player", "TAG", statistics);

        try (ObjectExplorerServer server = new ObjectExplorerServer(matches, dataDragon, 0)) {
            server.start();
            JsonNode participant = getJson(HttpClient.newHttpClient(), server.baseUri(),
                    "/api/matches/NA1_test/participants/1").path("object");
            JsonNode champion = member(participant, "championDefinition").path("value");
            assertEquals("/api/champions/266/definitions/15.20.1", champion.path("url").stringValue());
            JsonNode itemDefinitions = member(participant, "itemDefinitions");
            assertEquals("optional", itemDefinitions.path("items").get(0).path("kind").stringValue());
            assertEquals("/api/items/1001/definitions/15.20.1",
                    itemDefinitions.path("items").get(0).path("value").path("url").stringValue());
            assertFalse(itemDefinitions.path("items").get(1).path("present").booleanValue());
            JsonNode runeDefinitions = member(participant, "runeDefinitions");
            assertEquals("/api/runes/8112/definitions/15.20.1",
                    runeDefinitions.path("items").get(0).path("value").path("url").stringValue());
        }
    }

    @Test
    void navigatesMatchTimelineFramesAndParticipantSnapshotsWithPagination() throws Exception {
        DataDragonDataset dataDragon = createDataDragonDataset();
        MatchDataset matches = new MatchDataset(dataDragon);
        Match.Metadata matchMetadata = new Match.Metadata(
                4321L, Optional.empty(), Optional.empty(), Optional.empty(), Duration.ofMinutes(1),
                "15.20.1", "CLASSIC", "MATCHED_GAME", "GameComplete", 11, 420, "NA1", "");
        Match match = matches.registerMatch("NA1_timeline", matchMetadata);
        Participant participant = matches.registerParticipant(
                match.matchId(), 1, "timeline-puuid", "Player", "TAG", simpleStatistics());

        List<TimelineFrame.Data> frames = new ArrayList<>();
        for (int index = 0; index < 30; index++) {
            long timestamp = index * 60_000L;
            frames.add(new TimelineFrame.Data(
                    timestamp,
                    Optional.of(List.of(new TimelineParticipantFrame.Data(1,
                            Map.of("participantId", 1, "currentGold", index, "level", index + 1)))),
                    Optional.of(List.of(new TimelineEvent(
                            "LEVEL_UP", OptionalLong.of(timestamp), OptionalLong.empty(),
                            Map.of("type", "LEVEL_UP", "timestamp", timestamp, "participantId", 1),
                            List.of(new TimelineEvent.ParticipantReference(
                                    "participantId", 1, Optional.of(participant)))))),
                    Map.of("timestamp", timestamp)));
        }
        MatchTimeline.Data timelineData = new MatchTimeline.Data(
                Optional.of("2"), Optional.of(List.of("timeline-puuid")),
                Map.of("matchId", match.matchId(), "dataVersion", "2"),
                match.gameId(), OptionalLong.of(60_000), match.endOfGameResult(),
                List.of(new MatchTimeline.ParticipantData(participant.participantId(), Optional.of("timeline-puuid"))),
                Map.of("frameInterval", 60_000, "gameId", match.gameId()), frames);
        MatchTimeline timeline = matches.registerTimeline(match.matchId(), timelineData);

        try (ObjectExplorerServer server = new ObjectExplorerServer(matches, dataDragon, 0)) {
            server.start();
            HttpClient client = HttpClient.newHttpClient();
            JsonNode matchObject = getJson(client, server.baseUri(), "/api/matches/NA1_timeline").path("object");
            JsonNode timelineReference = member(matchObject, "timeline").path("value");
            assertEquals("/api/matches/NA1_timeline/timeline", timelineReference.path("url").stringValue());

            JsonNode timelineObject = getJson(client, server.baseUri(),
                    timelineReference.path("url").stringValue()).path("object");
            assertEquals("/api/matches/NA1_timeline", member(timelineObject, "match").path("url").stringValue());
            assertEquals("/api/matches/NA1_timeline/participants/1",
                    member(timelineObject, "participants").path("items").get(0).path("url").stringValue());

            JsonNode secondFramesPage = getJson(client, server.baseUri(),
                    "/api/matches/NA1_timeline/timeline?page=2&pageSize=5").path("object");
            JsonNode frameReference = member(secondFramesPage, "frames").path("items").get(0);
            assertEquals("/api/matches/NA1_timeline/timeline/frames/5", frameReference.path("url").stringValue());
            JsonNode frame = getJson(client, server.baseUri(), frameReference.path("url").stringValue())
                    .path("object");
            assertEquals(5, member(frame, "index").path("value").intValue());
            assertEquals("/api/matches/NA1_timeline/timeline",
                    member(frame, "timeline").path("url").stringValue());
            JsonNode participantFrames = member(frame, "participantFrames").path("value");
            JsonNode participantFrame = participantFrames.path("entries").get(0).path("value");
            assertEquals("/api/matches/NA1_timeline/participants/1",
                    member(participantFrame, "participant").path("url").stringValue());
            JsonNode event = member(frame, "events").path("value").path("items").get(0);
            assertTrue(member(event, "fields").path("entries").size() >= 3);
            JsonNode eventParticipantReference = member(event, "participantReferences").path("items").get(0);
            assertEquals("/api/matches/NA1_timeline/participants/1",
                    member(eventParticipantReference, "participant").path("value").path("url").stringValue());
            String serialized = OBJECT_MAPPER.writeValueAsString(frame);
            assertFalse(serialized.contains("toString"));
            assertFalse(serialized.contains("hashCode"));
        }
    }

    private static Participant.Statistics simpleStatistics() {
        return new Participant.Statistics(266, "Aatrox", 1, 100, OptionalInt.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), OptionalInt.empty(),
                0, 0, 0, 0, 0, OptionalInt.empty(), 0, List.of(0, 0, 0, 0, 0, 0, 0));
    }

    private static DataDragonDataset createDataDragonDataset() {
        DataDragonDataset dataset = new DataDragonDataset();
        GameVersion first = dataset.registerGameVersion("15.20.1");
        GameVersion second = dataset.registerGameVersion("16.1.1");
        dataset.registerItemDefinition(first, 1001, itemAttributes("Boots", Optional.empty()));
        dataset.registerItemDefinition(first, 3031, itemAttributes("Infinity Edge", Optional.of(List.of(1001, 1001))));
        dataset.registerItemDefinition(second, 1001, itemAttributes("Boots", Optional.empty()));
        dataset.registerItemDefinition(second, 3031, itemAttributes("Infinity Edge", Optional.empty()));
        dataset.registerChampionDefinition(first, 266, championAttributes("Aatrox"));
        dataset.registerChampionDefinition(second, 266, championAttributes("Aatrox"));
        dataset.registerRuneDefinition(first, 8112, runeAttributes());
        dataset.registerRuneDefinition(second, 8112, runeAttributes());
        return dataset;
    }

    private static ItemDefinition.Attributes itemAttributes(String name, Optional<List<Integer>> components) {
        return new ItemDefinition.Attributes(
                Optional.of("<rarityLegendary>" + name + "</rarityLegendary>"),
                Optional.of("<mainText><b>Ancient</b> power</mainText><script>alert(1)</script>"),
                Optional.of(new ItemDefinition.GoldPricing(
                        OptionalLong.of(0), OptionalLong.of(0), OptionalLong.of(0), Optional.of(false))),
                Optional.of(Map.of("bonus", BigDecimal.ZERO)),
                Optional.of(List.of()),
                Optional.of(Map.of("11", true)),
                components,
                Optional.empty());
    }

    private static ChampionDefinition.Attributes championAttributes(String name) {
        return new ChampionDefinition.Attributes(
                Optional.of("Aatrox"), Optional.of(name), Optional.of("the Darkin Blade"),
                Optional.of(List.of("Fighter")), Optional.of(Map.of("hp", BigDecimal.valueOf(650))),
                Optional.of(Map.of("hpperlevel", BigDecimal.valueOf(114))));
    }

    private static RuneDefinition.Attributes runeAttributes() {
        return new RuneDefinition.Attributes(
                Optional.of("Electrocute"), Optional.of("Electrocute"), Optional.of("short"), Optional.of("long"),
                8100, Optional.of("Domination"), Optional.of("Domination"), 0, 0);
    }

    private static JsonNode findReference(JsonNode collection, String id) {
        for (JsonNode item : collection.path("items")) {
            if (item.path("id").stringValue().equals(id)) {
                return item;
            }
        }
        throw new AssertionError("No reference with ID " + id + " was found.");
    }

    private static boolean containsReference(JsonNode collection, String id) {
        for (JsonNode item : collection.path("items")) {
            if (item.path("id").stringValue().equals(id)) {
                return true;
            }
        }
        return false;
    }

    private static int occurrences(String value, String target) {
        int count = 0;
        int index = 0;
        while ((index = value.indexOf(target, index)) >= 0) {
            count++;
            index += target.length();
        }
        return count;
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
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
