package com.angellight.leagueanalytics.model;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;

/** Owns canonical Data Dragon identities, loaded versions, and their definitions. */
public final class DataDragonDataset {
    /** Maps one Riot game version to the exact Data Dragon version used for it. */
    public record PatchMapping(String dataDragonVersion, OptionalInt matchCount) {
        public PatchMapping {
            Objects.requireNonNull(dataDragonVersion, "dataDragonVersion");
            Objects.requireNonNull(matchCount, "matchCount");
            if (dataDragonVersion.isBlank()) {
                throw new IllegalArgumentException("dataDragonVersion must not be blank.");
            }
            if (matchCount.isPresent() && matchCount.getAsInt() < 0) {
                throw new IllegalArgumentException("matchCount must not be negative.");
            }
        }
    }

    private final Map<String, GameVersion> gameVersionsByNumber = new LinkedHashMap<>();
    private final Map<Integer, Champion> championsById = new LinkedHashMap<>();
    private final Map<Integer, Item> itemsById = new LinkedHashMap<>();
    private final Map<Integer, Rune> runesById = new LinkedHashMap<>();
    private final Map<String, PatchMapping> patchMappingsByGameVersion = new LinkedHashMap<>();
    private final Collection<GameVersion> gameVersionView =
            Collections.unmodifiableCollection(gameVersionsByNumber.values());
    private final Collection<Champion> championView = Collections.unmodifiableCollection(championsById.values());
    private final Collection<Item> itemView = Collections.unmodifiableCollection(itemsById.values());
    private final Collection<Rune> runeView = Collections.unmodifiableCollection(runesById.values());
    private final Map<String, PatchMapping> patchMappingView =
            Collections.unmodifiableMap(patchMappingsByGameVersion);
    private Optional<String> latestVersionNumber = Optional.empty();
    private boolean patchMetadataRegistered;

    /** Registers the exact patch mapping metadata once before loading its versions. */
    public void registerPatchMetadata(String latestVersion, Map<String, PatchMapping> patchMappings) {
        requireIdentifier(latestVersion, "latestVersion");
        Objects.requireNonNull(patchMappings, "patchMappings");
        if (patchMetadataRegistered) {
            throw new IllegalStateException("Patch metadata is already registered.");
        }

        Map<String, PatchMapping> copy = new LinkedHashMap<>();
        for (Map.Entry<String, PatchMapping> entry : patchMappings.entrySet()) {
            requireIdentifier(entry.getKey(), "gameVersion");
            PatchMapping mapping = Objects.requireNonNull(entry.getValue(), "patch mapping");
            copy.put(entry.getKey(), mapping);
        }

        latestVersionNumber = Optional.of(latestVersion);
        patchMappingsByGameVersion.putAll(copy);
        patchMetadataRegistered = true;
    }

    /** Registers one canonical Data Dragon version. */
    public GameVersion registerGameVersion(String versionNumber) {
        requireIdentifier(versionNumber, "versionNumber");
        if (gameVersionsByNumber.containsKey(versionNumber)) {
            throw new IllegalArgumentException("Game version is already registered.");
        }
        GameVersion version = new GameVersion(versionNumber);
        gameVersionsByNumber.put(versionNumber, version);
        return version;
    }

    /** Registers one champion definition and reuses the canonical champion for its numeric ID. */
    public ChampionDefinition registerChampionDefinition(
            GameVersion version, int id, ChampionDefinition.Attributes attributes) {
        requireRegisteredVersion(version);
        requirePositiveId(id, "championId");
        Objects.requireNonNull(attributes, "attributes");
        if (version.hasChampionDefinition(id)) {
            throw new IllegalArgumentException("Champion definition is already registered for this version.");
        }

        Champion champion = championsById.get(id);
        boolean newIdentity = champion == null;
        if (newIdentity) {
            champion = new Champion(id);
        }
        ChampionDefinition definition = new ChampionDefinition(champion, version, attributes);
        if (newIdentity) {
            championsById.put(id, champion);
        }
        version.addChampionDefinition(definition);
        champion.addDefinition(definition);
        return definition;
    }

    /** Registers one item definition and reuses the canonical item for its numeric ID. */
    public ItemDefinition registerItemDefinition(
            GameVersion version, int id, ItemDefinition.Attributes attributes) {
        requireRegisteredVersion(version);
        requirePositiveId(id, "itemId");
        Objects.requireNonNull(attributes, "attributes");
        if (version.hasItemDefinition(id)) {
            throw new IllegalArgumentException("Item definition is already registered for this version.");
        }

        Item item = itemsById.get(id);
        boolean newIdentity = item == null;
        if (newIdentity) {
            item = new Item(id);
        }
        ItemDefinition definition = new ItemDefinition(item, version, attributes);
        if (newIdentity) {
            itemsById.put(id, item);
        }
        version.addItemDefinition(definition);
        item.addDefinition(definition);
        return definition;
    }

    /** Registers one rune definition and reuses the canonical rune for its numeric ID. */
    public RuneDefinition registerRuneDefinition(
            GameVersion version, int id, RuneDefinition.Attributes attributes) {
        requireRegisteredVersion(version);
        requirePositiveId(id, "runeId");
        Objects.requireNonNull(attributes, "attributes");
        if (version.hasRuneDefinition(id)) {
            throw new IllegalArgumentException("Rune definition is already registered for this version.");
        }

        Rune rune = runesById.get(id);
        boolean newIdentity = rune == null;
        if (newIdentity) {
            rune = new Rune(id);
        }
        RuneDefinition definition = new RuneDefinition(rune, version, attributes);
        if (newIdentity) {
            runesById.put(id, rune);
        }
        version.addRuneDefinition(definition);
        rune.addDefinition(definition);
        return definition;
    }

    public Optional<GameVersion> findGameVersion(String versionNumber) {
        return Optional.ofNullable(gameVersionsByNumber.get(versionNumber));
    }

    public Optional<GameVersion> latestVersion() {
        return latestVersionNumber.flatMap(this::findGameVersion);
    }

    /** Returns the exact version number recorded in patch metadata, if that metadata was loaded. */
    public Optional<String> latestVersionNumber() {
        return latestVersionNumber;
    }

    /** Resolves a Riot game version only through its exact archived patch mapping. */
    public Optional<GameVersion> resolveGameVersion(String riotGameVersion) {
        return Optional.ofNullable(patchMappingsByGameVersion.get(riotGameVersion))
                .flatMap(mapping -> findGameVersion(mapping.dataDragonVersion()));
    }

    public Optional<PatchMapping> findPatchMapping(String riotGameVersion) {
        return Optional.ofNullable(patchMappingsByGameVersion.get(riotGameVersion));
    }

    public Optional<Champion> findChampion(int id) {
        return Optional.ofNullable(championsById.get(id));
    }

    public Optional<Item> findItem(int id) {
        return Optional.ofNullable(itemsById.get(id));
    }

    public Optional<Rune> findRune(int id) {
        return Optional.ofNullable(runesById.get(id));
    }

    /** Returns an unmodifiable live view of loaded game versions; it is not independently thread-safe. */
    public Collection<GameVersion> gameVersions() {
        return gameVersionView;
    }

    /** Returns an unmodifiable live view of canonical champions; it is not independently thread-safe. */
    public Collection<Champion> champions() {
        return championView;
    }

    /** Returns an unmodifiable live view of canonical items; it is not independently thread-safe. */
    public Collection<Item> items() {
        return itemView;
    }

    /** Returns an unmodifiable live view of canonical runes; it is not independently thread-safe. */
    public Collection<Rune> runes() {
        return runeView;
    }

    /** Returns an unmodifiable live view of exact Riot game-version patch mappings. */
    public Map<String, PatchMapping> patchMappings() {
        return patchMappingView;
    }

    private void requireRegisteredVersion(GameVersion version) {
        Objects.requireNonNull(version, "version");
        if (gameVersionsByNumber.get(version.versionNumber()) != version) {
            throw new IllegalArgumentException("Game version must belong to this DataDragonDataset.");
        }
    }

    private static void requirePositiveId(int id, String name) {
        if (id <= 0) {
            throw new IllegalArgumentException(name + " must be positive.");
        }
    }

    private static void requireIdentifier(String value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank.");
        }
    }
}
