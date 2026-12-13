package com.angellight.leagueanalytics.http;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import com.angellight.leagueanalytics.model.Match;
import com.angellight.leagueanalytics.model.MatchDataset;
import com.angellight.leagueanalytics.model.Participant;
import com.angellight.leagueanalytics.model.Player;

/** Resolves explorer routes to the canonical objects already held by MatchDataset. */
final class ExplorerController {
    private final MatchDataset dataset;

    ExplorerController(MatchDataset dataset) {
        this.dataset = dataset;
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
            return new ExplorerPage("Dataset overview", "dataset", dataset, "/", Optional.empty());
        }
        if (path.size() == 1 && path.getFirst().equals("players")) {
            return new ExplorerPage(
                    "Players",
                    "players",
                    findPlayers(searchTerm.orElse("")),
                    "/players",
                    searchTerm);
        }
        if (path.size() == 2 && path.getFirst().equals("players")) {
            Player player = dataset.findPlayer(path.get(1))
                    .orElseThrow(() -> new ExplorerRequestException(404, "Player was not found."));
            return new ExplorerPage("Player", "player", player, "/players/" + encode(path.get(1)), Optional.empty());
        }
        if (path.size() == 1 && path.getFirst().equals("matches")) {
            return new ExplorerPage("Matches", "matches", dataset.matches(), "/matches", Optional.empty());
        }
        if (path.size() == 2 && path.getFirst().equals("matches")) {
            Match match = dataset.findMatch(path.get(1))
                    .orElseThrow(() -> new ExplorerRequestException(404, "Match was not found."));
            return new ExplorerPage("Match", "match", match, "/matches/" + encode(path.get(1)), Optional.empty());
        }
        if (path.size() == 4
                && path.getFirst().equals("matches")
                && path.get(2).equals("participants")) {
            Match match = dataset.findMatch(path.get(1))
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
        for (Player player : dataset.players()) {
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

    private static String encode(String value) {
        return ObjectInspector.encodePathSegment(value);
    }
}
