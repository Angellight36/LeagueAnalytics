package com.angellight.leagueanalytics.archive;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.zip.GZIPOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.angellight.leagueanalytics.archive.DataDragonArchiveLoader.LoadResult;
import com.angellight.leagueanalytics.model.ChampionDefinition;
import com.angellight.leagueanalytics.model.GameVersion;
import com.angellight.leagueanalytics.model.ItemDefinition;

class DataDragonArchiveLoaderTest {
    @Test
    void loadsCompressedDefinitionsAndPreservesMissingEmptyZeroAndRepeatedValues(@TempDir Path archiveDirectory)
            throws IOException {
        writeMetadata(archiveDirectory);
        writeVersionFiles(archiveDirectory, "1.0.0", championJson(), itemJson(), runeJson());

        LoadResult result = new DataDragonArchiveLoader().load(archiveDirectory);
        GameVersion version = result.dataset().findGameVersion("1.0.0").orElseThrow();
        ChampionDefinition champion = version.findChampionDefinition(266).orElseThrow();
        ItemDefinition boots = version.findItemDefinition(1001).orElseThrow();
        ItemDefinition recipe = version.findItemDefinition(3000).orElseThrow();

        assertEquals(List.of("1.0.0"), result.report().loadedVersions());
        assertEquals(2, result.report().championDefinitions());
        assertEquals(2, result.report().itemDefinitions());
        assertEquals(1, result.report().runeDefinitions());
        assertEquals(Optional.of(""), champion.displayName());
        assertEquals(Optional.of(List.of()), champion.tags());
        assertEquals(java.math.BigDecimal.ZERO, champion.baseStatistics().orElseThrow().get("hp"));
        assertEquals(java.math.BigDecimal.valueOf(114.5),
                champion.growthStatistics().orElseThrow().get("hpperlevel"));
        assertTrue(version.findChampionDefinition(777).orElseThrow().baseStatistics().isEmpty());
        assertEquals(Optional.of(""), boots.name());
        assertEquals(OptionalLong.of(0), boots.gold().orElseThrow().basePrice());
        assertEquals(Optional.of(false), boots.gold().orElseThrow().purchasable());
        assertEquals(Optional.of(List.of()), boots.tags());
        assertEquals(Optional.of(List.of()), boots.recipeComponentIds());
        assertEquals(Optional.empty(), boots.description());
        assertEquals(List.of(1001, 1001), recipe.recipeComponentIds().orElseThrow().subList(0, 2));
        assertEquals(List.of(boots, boots), recipe.recipeComponents());
        assertEquals(List.of(9999), recipe.unresolvedRecipeComponentIds());
        assertEquals(Optional.of(""), version.findRuneDefinition(8112).orElseThrow().name());
        assertEquals(Optional.of(""), version.findRuneDefinition(8112).orElseThrow().shortDescription());
        assertEquals(0, version.findRuneDefinition(8112).orElseThrow().slotIndex());
        assertEquals(0, version.findRuneDefinition(8112).orElseThrow().runeIndexInSlot());
        assertEquals(Optional.of(version), result.dataset().resolveGameVersion("14.1.1"));
        assertTrue(result.dataset().resolveGameVersion("99.9.9").isEmpty());
        assertEquals(OptionalInt.of(2), result.dataset().findPatchMapping("14.1.1").orElseThrow().matchCount());
        assertEquals(Optional.of(version), result.dataset().latestVersion());
        assertEquals(2, result.report().unresolvedReferences().size());
        assertTrue(result.report().rejectedFiles().isEmpty());
    }

    @Test
    void rejectsAnEntireInvalidDefinitionFileBeforeRegisteringItsEarlierRecords(@TempDir Path archiveDirectory)
            throws IOException {
        writeMetadata(archiveDirectory);
        writeCompressed(archiveDirectory, "1.0.0/en_US/champion.json.gz", """
                {"data":{"valid":{"key":"266","id":"Aatrox"},"invalid":{"key":"nope"}}}
                """);
        writeCompressed(archiveDirectory, "1.0.0/en_US/item.json.gz", itemJson());
        writeCompressed(archiveDirectory, "1.0.0/en_US/runesReforged.json.gz", runeJson());

        LoadResult result = new DataDragonArchiveLoader().load(archiveDirectory);

        assertEquals(0, result.report().championDefinitions());
        assertEquals(2, result.report().itemDefinitions());
        assertEquals(1, result.report().runeDefinitions());
        assertEquals(1, result.report().rejectedFiles().size());
        assertTrue(result.report().rejectedFiles().getFirst().fileName().endsWith("champion.json.gz"));
        assertTrue(result.dataset().champions().isEmpty());
    }

    @Test
    void loadsTheActualLocalArchiveWhenItIsAvailable() throws IOException {
        Path archiveDirectory = Path.of("riot_data", "datadragon");
        assumeTrue(Files.isDirectory(archiveDirectory), "The raw Data Dragon archive is not present.");

        LoadResult result = new DataDragonArchiveLoader().load(archiveDirectory);

        assertFalse(result.report().loadedVersions().isEmpty());
        assertTrue(result.report().championDefinitions() > 0);
        assertTrue(result.report().itemDefinitions() > 0);
        assertTrue(result.report().runeDefinitions() > 0);
        assertTrue(result.report().unresolvedReferences().isEmpty());
        assertTrue(result.report().rejectedFiles().isEmpty());
    }

    private static void writeMetadata(Path root) throws IOException {
        writeCompressed(root, "versions.json.gz", "[\"2.0.0\",\"1.0.0\"]");
        writeCompressed(root, "patch_map.json.gz", """
                {
                  "latest":"1.0.0",
                  "gameVersions": {
                    "14.1.1":{"dataDragonVersion":"1.0.0","matchCount":2},
                    "99.9.9":{"dataDragonVersion":"2.0.0","matchCount":1}
                  }
                }
                """);
    }

    private static void writeVersionFiles(
            Path root, String version, String champions, String items, String runes) throws IOException {
        writeCompressed(root, version + "/en_US/champion.json.gz", champions);
        writeCompressed(root, version + "/en_US/item.json.gz", items);
        writeCompressed(root, version + "/en_US/runesReforged.json.gz", runes);
    }

    private static String championJson() {
        return """
                {
                  "data": {
                    "Aatrox": {
                      "key":"266","id":"Aatrox","name":"","title":"title","tags":[],
                      "stats":{"hp":0,"hpperlevel":114.5}
                    },
                    "MissingStats":{"key":"777","id":"MissingStats","name":"Name","title":"Title"}
                  }
                }
                """;
    }

    private static String itemJson() {
        return """
                {
                  "data": {
                    "1001": {
                      "name":"","gold":{"base":0,"total":0,"sell":0,"purchasable":false},
                      "stats":{},"tags":[],"maps":{},"from":[],"into":[]
                    },
                    "3000": {
                      "name":"Recipe","description":"text",
                      "gold":{"base":1,"total":2,"sell":0,"purchasable":true},
                      "stats":{"FlatPhysicalDamageMod":0.25},"tags":["Damage"],"maps":{"11":true},
                      "from":["1001","1001","9999"],"into":null
                    }
                  }
                }
                """;
    }

    private static String runeJson() {
        return """
                [
                  {
                    "id":8100,"key":"Domination","name":"Domination",
                    "slots":[{"runes":[{
                      "id":8112,"key":"Electrocute","name":"","shortDesc":"","longDesc":"full text"
                    }]}]
                  }
                ]
                """;
    }

    private static Path writeCompressed(Path root, String relativePath, String json) throws IOException {
        Path file = root.resolve(relativePath);
        Files.createDirectories(file.getParent());
        try (GZIPOutputStream gzip = new GZIPOutputStream(Files.newOutputStream(file))) {
            gzip.write(json.getBytes(StandardCharsets.UTF_8));
        }
        return file;
    }
}
