package com.angellight.leagueanalytics.model;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Stores one champion's Data Dragon attributes for one exact game version. */
public final class ChampionDefinition {
    /** Immutable source fields supported from the champion JSON record. */
    public record Attributes(
            Optional<String> identifier,
            Optional<String> displayName,
            Optional<String> title,
            Optional<List<String>> tags,
            Optional<Map<String, BigDecimal>> baseStatistics,
            Optional<Map<String, BigDecimal>> growthStatistics) {

        public Attributes {
            Objects.requireNonNull(identifier, "identifier");
            Objects.requireNonNull(displayName, "displayName");
            Objects.requireNonNull(title, "title");
            tags = copyList(tags, "tags");
            baseStatistics = copyMap(baseStatistics, "baseStatistics");
            growthStatistics = copyMap(growthStatistics, "growthStatistics");
        }

        private static <T> Optional<List<T>> copyList(Optional<List<T>> source, String name) {
            Objects.requireNonNull(source, name);
            return source.map(List::copyOf);
        }

        private static <K, V> Optional<Map<K, V>> copyMap(Optional<Map<K, V>> source, String name) {
            Objects.requireNonNull(source, name);
            return source.map(values -> Collections.unmodifiableMap(new LinkedHashMap<>(values)));
        }
    }

    private final Champion champion;
    private final GameVersion gameVersion;
    private final Attributes attributes;

    ChampionDefinition(Champion champion, GameVersion gameVersion, Attributes attributes) {
        this.champion = Objects.requireNonNull(champion, "champion");
        this.gameVersion = Objects.requireNonNull(gameVersion, "gameVersion");
        this.attributes = Objects.requireNonNull(attributes, "attributes");
    }

    public int id() {
        return champion.id();
    }

    public Champion champion() {
        return champion;
    }

    public GameVersion gameVersion() {
        return gameVersion;
    }

    public Optional<String> identifier() {
        return attributes.identifier();
    }

    public Optional<String> displayName() {
        return attributes.displayName();
    }

    public Optional<String> title() {
        return attributes.title();
    }

    public Optional<List<String>> tags() {
        return attributes.tags();
    }

    public Optional<Map<String, BigDecimal>> baseStatistics() {
        return attributes.baseStatistics();
    }

    public Optional<Map<String, BigDecimal>> growthStatistics() {
        return attributes.growthStatistics();
    }
}
