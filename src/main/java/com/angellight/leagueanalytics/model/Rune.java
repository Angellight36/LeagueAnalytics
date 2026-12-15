package com.angellight.leagueanalytics.model;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Canonical rune identity shared by its definitions across Data Dragon versions. */
public final class Rune {
    private final int id;
    private final Map<String, RuneDefinition> definitionsByVersion = new LinkedHashMap<>();
    private final Collection<RuneDefinition> definitionView =
            Collections.unmodifiableCollection(definitionsByVersion.values());

    Rune(int id) {
        this.id = id;
    }

    public int id() {
        return id;
    }

    public Optional<RuneDefinition> findDefinition(String versionNumber) {
        return Optional.ofNullable(definitionsByVersion.get(versionNumber));
    }

    /** Returns an unmodifiable live view of this rune's historical definitions; it is not independently thread-safe. */
    public Collection<RuneDefinition> definitions() {
        return definitionView;
    }

    void addDefinition(RuneDefinition definition) {
        Objects.requireNonNull(definition, "definition");
        if (definition.rune() != this) {
            throw new IllegalArgumentException("Definition must reference its owning rune.");
        }
        definitionsByVersion.put(definition.gameVersion().versionNumber(), definition);
    }
}
