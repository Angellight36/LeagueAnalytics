package com.angellight.leagueanalytics.model;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Canonical item identity shared by its definitions across Data Dragon versions. */
public final class Item {
    private final int id;
    private final Map<String, ItemDefinition> definitionsByVersion = new LinkedHashMap<>();
    private final Collection<ItemDefinition> definitionView =
            Collections.unmodifiableCollection(definitionsByVersion.values());

    Item(int id) {
        this.id = id;
    }

    public int id() {
        return id;
    }

    public Optional<ItemDefinition> findDefinition(String versionNumber) {
        return Optional.ofNullable(definitionsByVersion.get(versionNumber));
    }

    /** Returns an unmodifiable live view of this item's historical definitions; it is not independently thread-safe. */
    public Collection<ItemDefinition> definitions() {
        return definitionView;
    }

    void addDefinition(ItemDefinition definition) {
        Objects.requireNonNull(definition, "definition");
        if (definition.item() != this) {
            throw new IllegalArgumentException("Definition must reference its owning item.");
        }
        definitionsByVersion.put(definition.gameVersion().versionNumber(), definition);
    }
}
