package com.angellight.leagueanalytics.model;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Holds the champion, item, and rune definitions available in one exact Data Dragon version. */
public final class GameVersion {
    private final String versionNumber;
    private final Map<Integer, ChampionDefinition> championsById = new LinkedHashMap<>();
    private final Map<Integer, ItemDefinition> itemsById = new LinkedHashMap<>();
    private final Map<Integer, RuneDefinition> runesById = new LinkedHashMap<>();
    private final Collection<ChampionDefinition> championView =
            Collections.unmodifiableCollection(championsById.values());
    private final Collection<ItemDefinition> itemView = Collections.unmodifiableCollection(itemsById.values());
    private final Collection<RuneDefinition> runeView = Collections.unmodifiableCollection(runesById.values());

    GameVersion(String versionNumber) {
        this.versionNumber = Objects.requireNonNull(versionNumber, "versionNumber");
    }

    public String versionNumber() {
        return versionNumber;
    }

    public Optional<ChampionDefinition> findChampionDefinition(int id) {
        return Optional.ofNullable(championsById.get(id));
    }

    public Optional<ItemDefinition> findItemDefinition(int id) {
        return Optional.ofNullable(itemsById.get(id));
    }

    public Optional<RuneDefinition> findRuneDefinition(int id) {
        return Optional.ofNullable(runesById.get(id));
    }

    /** Returns an unmodifiable live view; registrations update it and it is not independently thread-safe. */
    public Collection<ChampionDefinition> championDefinitions() {
        return championView;
    }

    /** Returns an unmodifiable live view; registrations update it and it is not independently thread-safe. */
    public Collection<ItemDefinition> itemDefinitions() {
        return itemView;
    }

    /** Returns an unmodifiable live view; registrations update it and it is not independently thread-safe. */
    public Collection<RuneDefinition> runeDefinitions() {
        return runeView;
    }

    boolean hasChampionDefinition(int id) {
        return championsById.containsKey(id);
    }

    boolean hasItemDefinition(int id) {
        return itemsById.containsKey(id);
    }

    boolean hasRuneDefinition(int id) {
        return runesById.containsKey(id);
    }

    void addChampionDefinition(ChampionDefinition definition) {
        requireVersion(definition.gameVersion());
        championsById.put(definition.champion().id(), definition);
    }

    void addItemDefinition(ItemDefinition definition) {
        requireVersion(definition.gameVersion());
        itemsById.put(definition.item().id(), definition);
    }

    void addRuneDefinition(RuneDefinition definition) {
        requireVersion(definition.gameVersion());
        runesById.put(definition.rune().id(), definition);
    }

    private void requireVersion(GameVersion version) {
        if (version != this) {
            throw new IllegalArgumentException("Definition must reference its owning GameVersion.");
        }
    }
}
