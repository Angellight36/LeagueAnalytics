package com.angellight.leagueanalytics.model;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Canonical champion identity shared by its definitions across Data Dragon versions. */
public final class Champion {
    private final int id;
    private final Map<String, ChampionDefinition> definitionsByVersion = new LinkedHashMap<>();
    private final Collection<ChampionDefinition> definitionView =
            Collections.unmodifiableCollection(definitionsByVersion.values());

    Champion(int id) {
        this.id = id;
    }

    public int id() {
        return id;
    }

    public Optional<ChampionDefinition> findDefinition(String versionNumber) {
        return Optional.ofNullable(definitionsByVersion.get(versionNumber));
    }

    /** Returns an unmodifiable live view of this champion's historical definitions; it is not independently thread-safe. */
    public Collection<ChampionDefinition> definitions() {
        return definitionView;
    }

    void addDefinition(ChampionDefinition definition) {
        Objects.requireNonNull(definition, "definition");
        if (definition.champion() != this) {
            throw new IllegalArgumentException("Definition must reference its owning champion.");
        }
        definitionsByVersion.put(definition.gameVersion().versionNumber(), definition);
    }
}
