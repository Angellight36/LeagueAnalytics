package com.angellight.leagueanalytics.http;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import com.angellight.leagueanalytics.model.Champion;
import com.angellight.leagueanalytics.model.ChampionDefinition;
import com.angellight.leagueanalytics.model.DataDragonDataset;
import com.angellight.leagueanalytics.model.GameVersion;
import com.angellight.leagueanalytics.model.Item;
import com.angellight.leagueanalytics.model.ItemDefinition;
import com.angellight.leagueanalytics.model.Match;
import com.angellight.leagueanalytics.model.MatchDataset;
import com.angellight.leagueanalytics.model.Participant;
import com.angellight.leagueanalytics.model.Player;
import com.angellight.leagueanalytics.model.Rune;
import com.angellight.leagueanalytics.model.RuneDefinition;
import com.angellight.leagueanalytics.model.MatchTimeline;
import com.angellight.leagueanalytics.model.TimelineFrame;

/** Resolves explorer routes to canonical match and Data Dragon objects. */
final class ExplorerController {
    private final MatchDataset matchDataset;
    private final DataDragonDataset dataDragonDataset;

    ExplorerController(MatchDataset matchDataset, DataDragonDataset dataDragonDataset) {
        this.matchDataset = matchDataset;
        this.dataDragonDataset = dataDragonDataset;
    }

    ExplorerPage resolve(List<String> path, Map<String, String> query) throws ExplorerRequestException {
        Optional<String> searchTerm = Optional.ofNullable(query.get("q"));
        if (searchTerm.isPresent() && !path.equals(List.of("players"))) {
            throw new ExplorerRequestException(400, "The q parameter is only supported by /players.");
        }
        if (searchTerm.filter(term -> term.length() > 200).isPresent()) {
            throw new ExplorerRequestException(400, "Search terms may contain at most 200 characters.");
        }

        if (path.isEmpty()) {
            DatasetOverview overview = new DatasetOverview(
                    matchDataset.players(), matchDataset.matches(), dataDragonDataset);
            return new ExplorerPage("Dataset overview", "dataset", overview, "/", Optional.empty());
        }
        if (path.equals(List.of("datadragon"))) {
            return new ExplorerPage(
                    "Data Dragon dataset", "dataDragon", dataDragonDataset, "/datadragon", Optional.empty());
        }
        if (path.equals(List.of("datadragon", "versions"))) {
            return new ExplorerPage(
                    "Game versions", "gameVersions", dataDragonDataset.gameVersions(),
                    "/datadragon/versions", Optional.empty());
        }
        if (path.size() == 3 && path.getFirst().equals("datadragon") && path.get(1).equals("versions")) {
            GameVersion version = dataDragonDataset.findGameVersion(path.get(2))
                    .orElseThrow(() -> new ExplorerRequestException(404, "Game version was not found."));
            return new ExplorerPage(
                    "Game version " + version.versionNumber(), "gameVersion", version,
                    "/datadragon/versions/" + encode(path.get(2)), Optional.empty());
        }
        if (path.equals(List.of("champions"))) {
            return new ExplorerPage(
                    "Champions", "champions", dataDragonDataset.champions(), "/champions", Optional.empty());
        }
        if (path.equals(List.of("items"))) {
            return new ExplorerPage("Items", "items", dataDragonDataset.items(), "/items", Optional.empty());
        }
        if (path.equals(List.of("runes"))) {
            return new ExplorerPage("Runes", "runes", dataDragonDataset.runes(), "/runes", Optional.empty());
        }
        if (path.size() == 2 && path.getFirst().equals("champions")) {
            int id = parseDomainId(path.get(1), "Champion ID");
            Champion champion = dataDragonDataset.findChampion(id)
                    .orElseThrow(() -> new ExplorerRequestException(404, "Champion was not found."));
            return new ExplorerPage("Champion " + id, "champion", champion, "/champions/" + id, Optional.empty());
        }
        if (path.size() == 4 && path.getFirst().equals("champions") && path.get(2).equals("definitions")) {
            int id = parseDomainId(path.get(1), "Champion ID");
            ChampionDefinition definition = dataDragonDataset.findChampion(id)
                    .flatMap(champion -> champion.findDefinition(path.get(3)))
                    .orElseThrow(() -> new ExplorerRequestException(404, "Champion definition was not found."));
            return new ExplorerPage(
                    "Champion definition " + id,
                    "championDefinition",
                    definition,
                    "/champions/" + id + "/definitions/" + encode(path.get(3)),
                    Optional.empty());
        }
        if (path.size() == 2 && path.getFirst().equals("items")) {
            int id = parseDomainId(path.get(1), "Item ID");
            Item item = dataDragonDataset.findItem(id)
                    .orElseThrow(() -> new ExplorerRequestException(404, "Item was not found."));
            return new ExplorerPage("Item " + id, "item", item, "/items/" + id, Optional.empty());
        }
        if (path.size() == 4 && path.getFirst().equals("items") && path.get(2).equals("definitions")) {
            int id = parseDomainId(path.get(1), "Item ID");
            ItemDefinition definition = dataDragonDataset.findItem(id)
                    .flatMap(item -> item.findDefinition(path.get(3)))
                    .orElseThrow(() -> new ExplorerRequestException(404, "Item definition was not found."));
            return new ExplorerPage(
                    "Item definition " + id,
                    "itemDefinition",
                    definition,
                    "/items/" + id + "/definitions/" + encode(path.get(3)),
                    Optional.empty());
        }
        if (path.size() == 2 && path.getFirst().equals("runes")) {
            int id = parseDomainId(path.get(1), "Rune ID");
            Rune rune = dataDragonDataset.findRune(id)
                    .orElseThrow(() -> new ExplorerRequestException(404, "Rune was not found."));
            return new ExplorerPage("Rune " + id, "rune", rune, "/runes/" + id, Optional.empty());
        }
        if (path.size() == 4 && path.getFirst().equals("runes") && path.get(2).equals("definitions")) {
            int id = parseDomainId(path.get(1), "Rune ID");
            RuneDefinition definition = dataDragonDataset.findRune(id)
                    .flatMap(rune -> rune.findDefinition(path.get(3)))
                    .orElseThrow(() -> new ExplorerRequestException(404, "Rune definition was not found."));
            return new ExplorerPage(
                    "Rune definition " + id,
                    "runeDefinition",
                    definition,
                    "/runes/" + id + "/definitions/" + encode(path.get(3)),
                    Optional.empty());
        }
        if (path.size() == 1 && path.getFirst().equals("players")) {
            return new ExplorerPage(
                    "Players",
                    "players",
                    findPlayers(searchTerm.orElse("")),
                    "/players",
                    searchTerm);
        }
        if (path.size() == 3 && path.getFirst().equals("bot-identities")) {
            Match match = matchDataset.findMatch(path.get(1))
                    .orElseThrow(() -> new ExplorerRequestException(404, "Match was not found."));
            int participantId = parseParticipantId(path.get(2));
            Player player = match.findParticipant(participantId)
                    .map(Participant::player)
                    .filter(identity -> !identity.isPersistent())
                    .orElseThrow(() -> new ExplorerRequestException(404, "BOT identity was not found."));
            return new ExplorerPage(
                    "BOT identity", "player", player,
                    "/bot-identities/" + encode(path.get(1)) + "/" + participantId,
                    Optional.empty());
        }
        if (path.size() == 2 && path.getFirst().equals("players")) {
            Player player = matchDataset.findPlayer(path.get(1))
                    .orElseThrow(() -> new ExplorerRequestException(404, "Player was not found."));
            return new ExplorerPage("Player", "player", player, "/players/" + encode(path.get(1)), Optional.empty());
        }
        if (path.size() == 1 && path.getFirst().equals("matches")) {
            return new ExplorerPage("Matches", "matches", matchDataset.matches(), "/matches", Optional.empty());
        }
        if (path.size() == 3 && path.getFirst().equals("matches") && path.get(2).equals("timeline")) {
            Match match = matchDataset.findMatch(path.get(1))
                    .orElseThrow(() -> new ExplorerRequestException(404, "Match was not found."));
            MatchTimeline timeline = match.timeline()
                    .orElseThrow(() -> new ExplorerRequestException(404, "Match timeline was not found."));
            return new ExplorerPage("Match timeline", "matchTimeline", timeline,
                    "/matches/" + encode(path.get(1)) + "/timeline", Optional.empty());
        }
        if (path.size() == 5
                && path.getFirst().equals("matches")
                && path.get(2).equals("timeline")
                && path.get(3).equals("frames")) {
            Match match = matchDataset.findMatch(path.get(1))
                    .orElseThrow(() -> new ExplorerRequestException(404, "Match was not found."));
            MatchTimeline timeline = match.timeline()
                    .orElseThrow(() -> new ExplorerRequestException(404, "Match timeline was not found."));
            int frameIndex = parseFrameIndex(path.get(4));
            if (frameIndex >= timeline.frames().size()) {
                throw new ExplorerRequestException(404, "Timeline frame was not found.");
            }
            TimelineFrame frame = timeline.frames().get(frameIndex);
            return new ExplorerPage("Timeline frame " + frameIndex, "timelineFrame", frame,
                    "/matches/" + encode(path.get(1)) + "/timeline/frames/" + frameIndex, Optional.empty());
        }
        if (path.size() == 2 && path.getFirst().equals("matches")) {
            Match match = matchDataset.findMatch(path.get(1))
                    .orElseThrow(() -> new ExplorerRequestException(404, "Match was not found."));
            return new ExplorerPage("Match", "match", match, "/matches/" + encode(path.get(1)), Optional.empty());
        }
        if (path.size() == 4
                && path.getFirst().equals("matches")
                && path.get(2).equals("participants")) {
            Match match = matchDataset.findMatch(path.get(1))
                    .orElseThrow(() -> new ExplorerRequestException(404, "Match was not found."));
            int participantId = parseParticipantId(path.get(3));
            Participant participant = match.findParticipant(participantId)
                    .orElseThrow(() -> new ExplorerRequestException(404, "Participant was not found."));
            return new ExplorerPage(
                    "Participant",
                    "participant",
                    participant,
                    "/matches/" + encode(path.get(1)) + "/participants/" + participantId,
                    Optional.empty());
        }

        throw new ExplorerRequestException(404, "Explorer route was not found.");
    }

    private List<Player> findPlayers(String query) {
        String normalizedQuery = query.toLowerCase(Locale.ROOT);
        List<Player> players = new ArrayList<>();
        for (Player player : matchDataset.players()) {
            if (normalizedQuery.isEmpty() || matches(player, normalizedQuery)) {
                players.add(player);
            }
        }
        return List.copyOf(players);
    }

    private static boolean matches(Player player, String normalizedQuery) {
        if (player.puuid().toLowerCase(Locale.ROOT).contains(normalizedQuery)) {
            return true;
        }
        if (riotId(player.latestGameName(), player.latestTagline()).contains(normalizedQuery)) {
            return true;
        }
        return player.participants().stream().anyMatch(participant ->
                riotId(participant.gameName(), participant.tagline()).contains(normalizedQuery));
    }

    private static String riotId(Optional<String> gameName, Optional<String> tagline) {
        if (gameName.isEmpty() && tagline.isEmpty()) {
            return "";
        }
        return (gameName.orElse("") + "#" + tagline.orElse("")).toLowerCase(Locale.ROOT);
    }

    private static int parseParticipantId(String value) throws ExplorerRequestException {
        try {
            int participantId = Integer.parseInt(value);
            if (participantId > 0) {
                return participantId;
            }
        } catch (NumberFormatException exception) {
            throw new ExplorerRequestException(400, "Participant ID must be a positive integer.");
        }
        throw new ExplorerRequestException(400, "Participant ID must be a positive integer.");
    }

    private static int parseFrameIndex(String value) throws ExplorerRequestException {
        try {
            int index = Integer.parseInt(value);
            if (index >= 0) {
                return index;
            }
        } catch (NumberFormatException exception) {
            throw new ExplorerRequestException(400, "Timeline frame index must be a nonnegative integer.");
        }
        throw new ExplorerRequestException(400, "Timeline frame index must be a nonnegative integer.");
    }

    private static int parseDomainId(String value, String name) throws ExplorerRequestException {
        try {
            int id = Integer.parseInt(value);
            if (id > 0) {
                return id;
            }
        } catch (NumberFormatException exception) {
            throw new ExplorerRequestException(400, name + " must be a positive integer.");
        }
        throw new ExplorerRequestException(400, name + " must be a positive integer.");
    }

    private static String encode(String value) {
        return ObjectInspector.encodePathSegment(value);
    }

    record DatasetOverview(
            Collection<Player> players,
            Collection<Match> matches,
            DataDragonDataset dataDragon) {
    }
}
