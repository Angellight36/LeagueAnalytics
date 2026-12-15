package com.angellight.leagueanalytics.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;

import org.junit.jupiter.api.Test;

class DataDragonDatasetTest {
    @Test
    void sharesCanonicalIdentitiesAcrossVersionsAndKeepsDefinitionsBidirectional() {
        DataDragonDataset dataset = new DataDragonDataset();
        GameVersion firstVersion = dataset.registerGameVersion("15.20.1");
        GameVersion secondVersion = dataset.registerGameVersion("16.1.1");

        ChampionDefinition firstChampion = dataset.registerChampionDefinition(
                firstVersion, 266, championAttributes("Aatrox"));
        ChampionDefinition secondChampion = dataset.registerChampionDefinition(
                secondVersion, 266, championAttributes("Aatrox, the Darkin Blade"));
        ItemDefinition firstItem = dataset.registerItemDefinition(
                firstVersion, 3031, itemAttributes("Infinity Edge", Optional.empty(), Optional.empty()));
        ItemDefinition secondItem = dataset.registerItemDefinition(
                secondVersion, 3031, itemAttributes("Infinity Edge", Optional.empty(), Optional.empty()));
        RuneDefinition firstRune = dataset.registerRuneDefinition(firstVersion, 8112, runeAttributes("Electrocute"));
        RuneDefinition secondRune = dataset.registerRuneDefinition(secondVersion, 8112, runeAttributes("Electrocute"));

        assertSame(firstChampion.champion(), secondChampion.champion());
        assertNotSame(firstChampion, secondChampion);
        assertSame(firstItem.item(), secondItem.item());
        assertNotSame(firstItem, secondItem);
        assertSame(firstRune.rune(), secondRune.rune());
        assertNotSame(firstRune, secondRune);

        assertSame(firstChampion, firstVersion.findChampionDefinition(266).orElseThrow());
        assertSame(secondChampion, firstChampion.champion().findDefinition("16.1.1").orElseThrow());
        assertSame(firstItem, firstVersion.findItemDefinition(3031).orElseThrow());
        assertSame(secondItem, firstItem.item().findDefinition("16.1.1").orElseThrow());
        assertSame(firstRune, firstVersion.findRuneDefinition(8112).orElseThrow());
        assertSame(secondRune, firstRune.rune().findDefinition("16.1.1").orElseThrow());
        assertEquals(1, dataset.champions().size());
        assertEquals(1, dataset.items().size());
        assertEquals(1, dataset.runes().size());
    }

    @Test
    void resolvesRepeatedRecipesOnlyAgainstTheirOwnVersionAndReportsMissingTargets() {
        DataDragonDataset dataset = new DataDragonDataset();
        GameVersion firstVersion = dataset.registerGameVersion("15.20.1");
        GameVersion secondVersion = dataset.registerGameVersion("16.1.1");
        ItemDefinition component = dataset.registerItemDefinition(
                firstVersion, 1001, itemAttributes("Boots", Optional.empty(), Optional.empty()));
        ItemDefinition firstRecipe = dataset.registerItemDefinition(
                firstVersion, 3000, itemAttributes("Recipe", Optional.of(List.of(1001, 1001, 9000)), Optional.empty()));
        ItemDefinition secondRecipe = dataset.registerItemDefinition(
                secondVersion, 3000, itemAttributes("Recipe", Optional.of(List.of(1001, 1001)), Optional.empty()));

        assertEquals(List.of(component, component), firstRecipe.recipeComponents());
        assertEquals(List.of(9000), firstRecipe.unresolvedRecipeComponentIds());
        assertEquals(List.of(), secondRecipe.recipeComponents());
        assertEquals(List.of(1001, 1001), secondRecipe.unresolvedRecipeComponentIds());
        assertSame(firstVersion, firstRecipe.recipeComponents().getFirst().gameVersion());
    }

    @Test
    void exposesUnmodifiableLiveViewsAndPreservesEmptyAndZeroAttributes() {
        DataDragonDataset dataset = new DataDragonDataset();
        GameVersion version = dataset.registerGameVersion("16.1.1");
        Item item = dataset.registerItemDefinition(version, 1001, new ItemDefinition.Attributes(
                Optional.of(""),
                Optional.empty(),
                Optional.of(new ItemDefinition.GoldPricing(
                        OptionalLong.of(0), OptionalLong.empty(), OptionalLong.of(0), Optional.of(false))),
                Optional.of(Map.of()),
                Optional.of(List.of()),
                Optional.of(Map.of()),
                Optional.of(List.of()),
                Optional.empty())).item();
        var liveDefinitions = item.definitions();
        var liveItems = dataset.items();

        GameVersion earlierVersion = dataset.registerGameVersion("15.20.1");
        dataset.registerItemDefinition(
                earlierVersion, 1001, itemAttributes("Boots", Optional.empty(), Optional.empty()));
        dataset.registerItemDefinition(
                version, 1002, itemAttributes("Second item", Optional.empty(), Optional.empty()));

        assertEquals(2, liveItems.size());
        assertEquals(2, liveDefinitions.size());
        assertEquals(Optional.of(""), item.findDefinition("16.1.1").orElseThrow().name());
        assertEquals(OptionalLong.of(0), item.findDefinition("16.1.1").orElseThrow().gold().orElseThrow().basePrice());
        assertEquals(Optional.of(List.of()), item.findDefinition("16.1.1").orElseThrow().tags());
        assertEquals(Optional.empty(), item.findDefinition("16.1.1").orElseThrow().description());
        assertThrows(UnsupportedOperationException.class, () -> dataset.items().clear());
        assertThrows(UnsupportedOperationException.class, () -> liveDefinitions.clear());
    }

    @Test
    void rejectsDuplicateDefinitionsAndForeignVersionReferencesBeforeChangingCollections() {
        DataDragonDataset dataset = new DataDragonDataset();
        GameVersion version = dataset.registerGameVersion("16.1.1");
        GameVersion foreignVersion = new DataDragonDataset().registerGameVersion("16.1.1");
        dataset.registerItemDefinition(version, 1001, itemAttributes("Boots", Optional.empty(), Optional.empty()));

        assertThrows(IllegalArgumentException.class, () -> dataset.registerItemDefinition(
                version, 1001, itemAttributes("Duplicate", Optional.empty(), Optional.empty())));
        assertThrows(IllegalArgumentException.class, () -> dataset.registerItemDefinition(
                foreignVersion, 1002, itemAttributes("Foreign", Optional.empty(), Optional.empty())));

        assertEquals(1, dataset.items().size());
        assertEquals(1, version.itemDefinitions().size());
    }

    private static ChampionDefinition.Attributes championAttributes(String name) {
        return new ChampionDefinition.Attributes(
                Optional.of("Aatrox"),
                Optional.of(name),
                Optional.of("the Darkin Blade"),
                Optional.of(List.of("Fighter")),
                Optional.of(Map.of("hp", BigDecimal.valueOf(650))),
                Optional.of(Map.of("hpperlevel", BigDecimal.valueOf(114))));
    }

    private static ItemDefinition.Attributes itemAttributes(
            String name, Optional<List<Integer>> components, Optional<List<Integer>> upgrades) {
        return new ItemDefinition.Attributes(
                Optional.of(name),
                Optional.of("description"),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                components,
                upgrades);
    }

    private static RuneDefinition.Attributes runeAttributes(String name) {
        return new RuneDefinition.Attributes(
                Optional.of("Electrocute"),
                Optional.of(name),
                Optional.of("short"),
                Optional.of("long"),
                8100,
                Optional.of("Domination"),
                Optional.of("Domination"),
                0,
                0);
    }
}
