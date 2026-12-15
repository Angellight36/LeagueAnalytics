package com.angellight.leagueanalytics.model;

import java.util.Objects;
import java.util.Optional;

/** Stores one rune's text and path placement for one exact Data Dragon version. */
public final class RuneDefinition {
    /** Immutable source fields and zero-based location in the reforged-rune tree. */
    public record Attributes(
            Optional<String> identifier,
            Optional<String> name,
            Optional<String> shortDescription,
            Optional<String> longDescription,
            int pathId,
            Optional<String> pathIdentifier,
            Optional<String> pathName,
            int slotIndex,
            int runeIndexInSlot) {

        public Attributes {
            Objects.requireNonNull(identifier, "identifier");
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(shortDescription, "shortDescription");
            Objects.requireNonNull(longDescription, "longDescription");
            Objects.requireNonNull(pathIdentifier, "pathIdentifier");
            Objects.requireNonNull(pathName, "pathName");
            if (pathId <= 0 || slotIndex < 0 || runeIndexInSlot < 0) {
                throw new IllegalArgumentException("Rune path ID must be positive and slot indices nonnegative.");
            }
        }
    }

    private final Rune rune;
    private final GameVersion gameVersion;
    private final Attributes attributes;

    RuneDefinition(Rune rune, GameVersion gameVersion, Attributes attributes) {
        this.rune = Objects.requireNonNull(rune, "rune");
        this.gameVersion = Objects.requireNonNull(gameVersion, "gameVersion");
        this.attributes = Objects.requireNonNull(attributes, "attributes");
    }

    public int id() {
        return rune.id();
    }

    public Rune rune() {
        return rune;
    }

    public GameVersion gameVersion() {
        return gameVersion;
    }

    public Optional<String> identifier() {
        return attributes.identifier();
    }

    public Optional<String> name() {
        return attributes.name();
    }

    public Optional<String> shortDescription() {
        return attributes.shortDescription();
    }

    public Optional<String> longDescription() {
        return attributes.longDescription();
    }

    public int pathId() {
        return attributes.pathId();
    }

    public Optional<String> pathIdentifier() {
        return attributes.pathIdentifier();
    }

    public Optional<String> pathName() {
        return attributes.pathName();
    }

    /** Returns the zero-based index of the slot in the path's {@code slots} array. */
    public int slotIndex() {
        return attributes.slotIndex();
    }

    /** Returns the zero-based index of this rune in its slot's {@code runes} array. */
    public int runeIndexInSlot() {
        return attributes.runeIndexInSlot();
    }
}
