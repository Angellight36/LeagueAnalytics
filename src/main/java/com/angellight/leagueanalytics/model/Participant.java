package com.angellight.leagueanalytics.model;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;

/** Represents one player's recorded participation, Riot ID, and initial match statistics. */
public final class Participant {
    /** Immutable snapshot of the requested gameplay attributes from one match. */
    public record Statistics(
            int championId,
            String championName,
            int championLevel,
            int teamId,
            OptionalInt playerSubteamId,
            Optional<String> teamPosition,
            Optional<String> individualPosition,
            Optional<String> lane,
            Optional<String> role,
            Optional<Boolean> win,
            OptionalInt placement,
            int kills,
            int deaths,
            int assists,
            long goldEarned,
            long goldSpent,
            OptionalInt laneMinionsKilled,
            int neutralMinionsKilled,
            List<Integer> inventorySlots) {

        public Statistics {
            Objects.requireNonNull(championName, "championName");
            Objects.requireNonNull(playerSubteamId, "playerSubteamId");
            Objects.requireNonNull(teamPosition, "teamPosition");
            Objects.requireNonNull(individualPosition, "individualPosition");
            Objects.requireNonNull(lane, "lane");
            Objects.requireNonNull(role, "role");
            Objects.requireNonNull(win, "win");
            Objects.requireNonNull(placement, "placement");
            Objects.requireNonNull(laneMinionsKilled, "laneMinionsKilled");
            inventorySlots = List.copyOf(inventorySlots);

            if (championId < 0 || championLevel < 0 || teamId < 0) {
                throw new IllegalArgumentException("Champion and team values must not be negative.");
            }
            if (playerSubteamId.isPresent() && playerSubteamId.getAsInt() <= 0) {
                throw new IllegalArgumentException("playerSubteamId must be positive when present.");
            }
            if (placement.isPresent() && placement.getAsInt() <= 0) {
                throw new IllegalArgumentException("placement must be positive when present.");
            }
            if (kills < 0 || deaths < 0 || assists < 0 || goldEarned < 0 || goldSpent < 0
                    || neutralMinionsKilled < 0) {
                throw new IllegalArgumentException("Gameplay totals must not be negative.");
            }
            if (laneMinionsKilled.isPresent() && laneMinionsKilled.getAsInt() < 0) {
                throw new IllegalArgumentException("laneMinionsKilled must not be negative.");
            }
            if (inventorySlots.size() != 7) {
                throw new IllegalArgumentException("inventorySlots must contain item0 through item6.");
            }
            for (int itemId : inventorySlots) {
                if (itemId < 0) {
                    throw new IllegalArgumentException("Inventory item IDs must not be negative.");
                }
            }
        }
    }

    private final Player player;
    private final Match match;
    private final int participantId;
    private final String gameName;
    private final String tagline;
    private final Statistics statistics;

    Participant(
            Player player,
            Match match,
            int participantId,
            String gameName,
            String tagline,
            Statistics statistics) {
        this.player = Objects.requireNonNull(player, "player");
        this.match = Objects.requireNonNull(match, "match");
        this.participantId = participantId;
        this.gameName = gameName;
        this.tagline = tagline;
        this.statistics = Objects.requireNonNull(statistics, "statistics");
    }

    public Player player() {
        return player;
    }

    public Match match() {
        return match;
    }

    public int participantId() {
        return participantId;
    }

    /** Returns the game name as recorded in this match; a recorded empty string remains present. */
    public Optional<String> gameName() {
        return Optional.ofNullable(gameName);
    }

    /** Returns the tagline as recorded in this match; a recorded empty string remains present. */
    public Optional<String> tagline() {
        return Optional.ofNullable(tagline);
    }

    public Statistics statistics() {
        return statistics;
    }

    public int championId() {
        return statistics.championId();
    }

    public String championName() {
        return statistics.championName();
    }

    public int championLevel() {
        return statistics.championLevel();
    }

    public int teamId() {
        return statistics.teamId();
    }

    public OptionalInt playerSubteamId() {
        return statistics.playerSubteamId();
    }

    public Optional<String> teamPosition() {
        return statistics.teamPosition();
    }

    public Optional<String> individualPosition() {
        return statistics.individualPosition();
    }

    public Optional<String> lane() {
        return statistics.lane();
    }

    public Optional<String> role() {
        return statistics.role();
    }

    public Optional<Boolean> win() {
        return statistics.win();
    }

    public OptionalInt placement() {
        return statistics.placement();
    }

    public int kills() {
        return statistics.kills();
    }

    public int deaths() {
        return statistics.deaths();
    }

    public int assists() {
        return statistics.assists();
    }

    public long goldEarned() {
        return statistics.goldEarned();
    }

    public long goldSpent() {
        return statistics.goldSpent();
    }

    /** Returns lane minions from Riot's totalMinionsKilled field, when it was supplied. */
    public OptionalInt laneMinionsKilled() {
        return statistics.laneMinionsKilled();
    }

    public int neutralMinionsKilled() {
        return statistics.neutralMinionsKilled();
    }

    /**
     * Returns slots in item0 through item6 order; item ID zero represents an empty slot.
     */
    public List<Integer> inventorySlots() {
        return statistics.inventorySlots();
    }

}
