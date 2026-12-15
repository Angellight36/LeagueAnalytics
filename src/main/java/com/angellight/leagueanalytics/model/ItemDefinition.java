package com.angellight.leagueanalytics.model;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;

/** Stores one item's Data Dragon attributes and version-local recipe references. */
public final class ItemDefinition {
    /** Price and purchase attributes read from an item's {@code gold} object. */
    public record GoldPricing(
            OptionalLong basePrice,
            OptionalLong totalPrice,
            OptionalLong sellPrice,
            Optional<Boolean> purchasable) {

        public GoldPricing {
            Objects.requireNonNull(basePrice, "basePrice");
            Objects.requireNonNull(totalPrice, "totalPrice");
            Objects.requireNonNull(sellPrice, "sellPrice");
            Objects.requireNonNull(purchasable, "purchasable");
        }
    }

    /** Immutable source fields supported from an item JSON record. */
    public record Attributes(
            Optional<String> name,
            Optional<String> description,
            Optional<GoldPricing> gold,
            Optional<Map<String, BigDecimal>> statistics,
            Optional<List<String>> tags,
            Optional<Map<String, Boolean>> mapAvailability,
            Optional<List<Integer>> recipeComponentIds,
            Optional<List<Integer>> upgradeItemIds) {

        public Attributes {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(description, "description");
            Objects.requireNonNull(gold, "gold");
            statistics = copyMap(statistics, "statistics");
            tags = copyList(tags, "tags");
            mapAvailability = copyMap(mapAvailability, "mapAvailability");
            recipeComponentIds = copyList(recipeComponentIds, "recipeComponentIds");
            upgradeItemIds = copyList(upgradeItemIds, "upgradeItemIds");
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

    private final Item item;
    private final GameVersion gameVersion;
    private final Attributes attributes;

    ItemDefinition(Item item, GameVersion gameVersion, Attributes attributes) {
        this.item = Objects.requireNonNull(item, "item");
        this.gameVersion = Objects.requireNonNull(gameVersion, "gameVersion");
        this.attributes = Objects.requireNonNull(attributes, "attributes");
    }

    public int id() {
        return item.id();
    }

    public Item item() {
        return item;
    }

    public GameVersion gameVersion() {
        return gameVersion;
    }

    public Optional<String> name() {
        return attributes.name();
    }

    public Optional<String> description() {
        return attributes.description();
    }

    public Optional<GoldPricing> gold() {
        return attributes.gold();
    }

    public Optional<Map<String, BigDecimal>> statistics() {
        return attributes.statistics();
    }

    public Optional<List<String>> tags() {
        return attributes.tags();
    }

    public Optional<Map<String, Boolean>> mapAvailability() {
        return attributes.mapAvailability();
    }

    /** Returns recipe component IDs in source order, retaining repeated IDs and empty-vs-absent. */
    public Optional<List<Integer>> recipeComponentIds() {
        return attributes.recipeComponentIds();
    }

    /** Returns upgrade item IDs in source order, retaining repeated IDs and empty-vs-absent. */
    public Optional<List<Integer>> upgradeItemIds() {
        return attributes.upgradeItemIds();
    }

    /** Resolves each recipe component only in this definition's version and preserves repetitions. */
    public List<ItemDefinition> recipeComponents() {
        return resolve(attributes.recipeComponentIds());
    }

    /** Resolves each upgrade only in this definition's version and preserves repetitions. */
    public List<ItemDefinition> upgrades() {
        return resolve(attributes.upgradeItemIds());
    }

    public List<Integer> unresolvedRecipeComponentIds() {
        return unresolved(attributes.recipeComponentIds());
    }

    public List<Integer> unresolvedUpgradeItemIds() {
        return unresolved(attributes.upgradeItemIds());
    }

    private List<ItemDefinition> resolve(Optional<List<Integer>> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        List<ItemDefinition> definitions = new ArrayList<>();
        for (int id : ids.orElseThrow()) {
            gameVersion.findItemDefinition(id).ifPresent(definitions::add);
        }
        return List.copyOf(definitions);
    }

    private List<Integer> unresolved(Optional<List<Integer>> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        List<Integer> missing = new ArrayList<>();
        for (int id : ids.orElseThrow()) {
            if (gameVersion.findItemDefinition(id).isEmpty()) {
                missing.add(id);
            }
        }
        return List.copyOf(missing);
    }
}
