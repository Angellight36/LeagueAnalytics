package com.angellight.leagueanalytics.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;

/** Represents one player's recorded participation, Riot ID, and initial match statistics. */
public final class Participant {
    /** A selected rune and the match-specific values Riot recorded for its three variables. */
    public record RuneSelection(OptionalInt runeId, OptionalInt var1, OptionalInt var2, OptionalInt var3) {
        public RuneSelection {
            Objects.requireNonNull(runeId, "runeId");
            Objects.requireNonNull(var1, "var1");
            Objects.requireNonNull(var2, "var2");
            Objects.requireNonNull(var3, "var3");
        }
    }

    /** Rune selections grouped under one primary or secondary style from Riot's perks object. */
    public record RuneStyle(
            Optional<String> description,
            OptionalInt styleId,
            Optional<List<RuneSelection>> selections) {
        public RuneStyle {
            Objects.requireNonNull(description, "description");
            Objects.requireNonNull(styleId, "styleId");
            Objects.requireNonNull(selections, "selections");
            selections = selections.map(List::copyOf);
        }
    }

    /** The three non-rune stat shards in Riot's perks object. */
    public record StatPerks(OptionalInt defense, OptionalInt flex, OptionalInt offense) {
        public StatPerks {
            Objects.requireNonNull(defense, "defense");
            Objects.requireNonNull(flex, "flex");
            Objects.requireNonNull(offense, "offense");
        }
    }

    /** Rune styles and stat shards as recorded for one participant. */
    public record Perks(Optional<List<RuneStyle>> styles, Optional<StatPerks> statPerks) {
        public Perks {
            Objects.requireNonNull(styles, "styles");
            Objects.requireNonNull(statPerks, "statPerks");
            styles = styles.map(List::copyOf);
        }
    }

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
            List<Integer> inventorySlots,
            Optional<Perks> perks) {

        public Statistics(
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
            this(championId, championName, championLevel, teamId, playerSubteamId, teamPosition,
                    individualPosition, lane, role, win, placement, kills, deaths, assists,
                    goldEarned, goldSpent, laneMinionsKilled, neutralMinionsKilled, inventorySlots,
                    Optional.empty());
        }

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
            Objects.requireNonNull(perks, "perks");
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

    /** Resolves the champion definition from the exact Data Dragon version mapped for this match. */
    public Optional<ChampionDefinition> championDefinition() {
        return match.dataDragonVersion().flatMap(version -> version.findChampionDefinition(championId()));
    }

    /** Resolves final inventory slots by position; zero slots and unavailable definitions stay empty. */
    public List<Optional<ItemDefinition>> itemDefinitions() {
        List<Optional<ItemDefinition>> definitions = new ArrayList<>(statistics.inventorySlots().size());
        for (int itemId : statistics.inventorySlots()) {
            definitions.add(itemId == 0
                    ? Optional.empty()
                    : match.dataDragonVersion().flatMap(version -> version.findItemDefinition(itemId)));
        }
        return List.copyOf(definitions);
    }

    /** Returns the recorded rune styles and stat shards, when Riot supplied them. */
    public Optional<Perks> perks() {
        return statistics.perks();
    }

    /**
     * Resolves selected runes in style and selection order against this match's exact Data Dragon version.
     * Missing rune IDs and unavailable definitions retain empty positions.
     */
    public List<Optional<RuneDefinition>> runeDefinitions() {
        List<Optional<RuneDefinition>> definitions = new ArrayList<>();
        statistics.perks().flatMap(Perks::styles).ifPresent(styles -> {
            for (RuneStyle style : styles) {
                style.selections().ifPresent(selections -> {
                    for (RuneSelection selection : selections) {
                        definitions.add(selection.runeId().isPresent()
                                ? match.dataDragonVersion().flatMap(
                                        version -> version.findRuneDefinition(selection.runeId().getAsInt()))
                                : Optional.empty());
                    }
                });
            }
        });
        return List.copyOf(definitions);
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
