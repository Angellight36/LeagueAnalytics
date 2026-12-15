package com.angellight.leagueanalytics.archive;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;

import com.angellight.leagueanalytics.model.ChampionDefinition;
import com.angellight.leagueanalytics.model.DataDragonDataset;
import com.angellight.leagueanalytics.model.GameVersion;
import com.angellight.leagueanalytics.model.ItemDefinition;
import com.angellight.leagueanalytics.model.RuneDefinition;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Loads versioned champion, item, and rune definitions from the local Data Dragon archive. */
public final class DataDragonArchiveLoader {
    private static final String LOCALE = "en_US";
    private static final Pattern VERSION_DIRECTORY = Pattern.compile("\\d+(?:\\.\\d+)+");

    private final ObjectMapper objectMapper = new ObjectMapper();

    /** Identifies a source file rejected before its definitions were registered. */
    public record RejectedFile(String fileName, String reason) {
        public RejectedFile {
            Objects.requireNonNull(fileName, "fileName");
            Objects.requireNonNull(reason, "reason");
        }
    }

    /** Identifies an archived relation whose exact target definition was not present. */
    public record UnresolvedReference(String source, String target) {
        public UnresolvedReference {
            Objects.requireNonNull(source, "source");
            Objects.requireNonNull(target, "target");
        }
    }

    /** Summarizes the definitions loaded from one local archive. */
    public record LoadReport(
            int filesDiscovered,
            List<String> loadedVersions,
            int championIdentities,
            int championDefinitions,
            int itemIdentities,
            int itemDefinitions,
            int runeIdentities,
            int runeDefinitions,
            List<UnresolvedReference> unresolvedReferences,
            List<RejectedFile> rejectedFiles,
            Duration elapsed) {

        public LoadReport {
            loadedVersions = List.copyOf(loadedVersions);
            unresolvedReferences = List.copyOf(unresolvedReferences);
            rejectedFiles = List.copyOf(rejectedFiles);
            Objects.requireNonNull(elapsed, "elapsed");
        }
    }

    /** Pairs the canonical dataset with its archive diagnostics. */
    public record LoadResult(DataDragonDataset dataset, LoadReport report) {
        public LoadResult {
            Objects.requireNonNull(dataset, "dataset");
            Objects.requireNonNull(report, "report");
        }
    }

    private record ParsedChampion(int id, ChampionDefinition.Attributes attributes) {
    }

    private record ParsedItem(int id, ItemDefinition.Attributes attributes) {
    }

    private record ParsedRune(int id, RuneDefinition.Attributes attributes) {
    }

    /**
     * Reads the archive's compressed patch metadata and each locally available three-part version.
     *
     * <p>Each data file is parsed completely before any of its definitions are registered. Missing
     * or malformed files are reported independently so other versions and data types can load.</p>
     *
     * @throws IOException if the archive path cannot be listed as a directory
     */
    public LoadResult load(Path archiveDirectory) throws IOException {
        Objects.requireNonNull(archiveDirectory, "archiveDirectory");
        long startTime = System.nanoTime();
        if (!Files.isDirectory(archiveDirectory)) {
            throw new IOException("Data Dragon archive path is not a directory: " + archiveDirectory);
        }

        DataDragonDataset dataset = new DataDragonDataset();
        List<RejectedFile> rejectedFiles = new ArrayList<>();
        int filesDiscovered = 0;
        List<String> publishedVersions = List.of();
        Path versionsFile = archiveDirectory.resolve("versions.json.gz");
        if (Files.isRegularFile(versionsFile)) {
            filesDiscovered++;
            try {
                publishedVersions = parsePublishedVersions(readJson(versionsFile));
            } catch (IOException exception) {
                rejectedFiles.add(rejected(archiveDirectory, versionsFile, "could not read gzip file", exception));
            } catch (JacksonException exception) {
                rejectedFiles.add(rejected(archiveDirectory, versionsFile, "malformed JSON", exception));
            } catch (RecordException exception) {
                rejectedFiles.add(rejected(archiveDirectory, versionsFile, exception.getMessage(), null));
            }
        } else {
            rejectedFiles.add(rejected(archiveDirectory, versionsFile, "required archive metadata file is missing", null));
        }

        Path patchMapFile = archiveDirectory.resolve("patch_map.json.gz");
        if (Files.isRegularFile(patchMapFile)) {
            filesDiscovered++;
            try {
                PatchMetadata metadata = parsePatchMetadata(readJson(patchMapFile));
                dataset.registerPatchMetadata(metadata.latestVersion(), metadata.mappings());
            } catch (IOException exception) {
                rejectedFiles.add(rejected(archiveDirectory, patchMapFile, "could not read gzip file", exception));
            } catch (JacksonException exception) {
                rejectedFiles.add(rejected(archiveDirectory, patchMapFile, "malformed JSON", exception));
            } catch (RecordException | IllegalArgumentException exception) {
                rejectedFiles.add(rejected(archiveDirectory, patchMapFile, exception.getMessage(), null));
            }
        } else {
            rejectedFiles.add(rejected(archiveDirectory, patchMapFile, "required patch mapping file is missing", null));
        }

        Map<String, Integer> versionOrder = new HashMap<>();
        for (int index = 0; index < publishedVersions.size(); index++) {
            versionOrder.put(publishedVersions.get(index), index);
        }
        List<Path> versionDirectories;
        try (Stream<Path> paths = Files.list(archiveDirectory)) {
            versionDirectories = paths
                    .filter(Files::isDirectory)
                    .filter(path -> VERSION_DIRECTORY.matcher(path.getFileName().toString()).matches())
                    .sorted(Comparator
                            .comparingInt((Path path) -> versionOrder.getOrDefault(
                                    path.getFileName().toString(), Integer.MAX_VALUE))
                            .thenComparing(path -> path.getFileName().toString()))
                    .toList();
        }

        List<String> loadedVersions = new ArrayList<>();
        for (Path versionDirectory : versionDirectories) {
            String versionNumber = versionDirectory.getFileName().toString();
            GameVersion version = dataset.registerGameVersion(versionNumber);
            loadedVersions.add(versionNumber);
            Path localizedDirectory = versionDirectory.resolve(LOCALE);
            filesDiscovered += loadDefinitions(
                    archiveDirectory,
                    localizedDirectory.resolve("champion.json.gz"),
                    version,
                    rejectedFiles,
                    this::parseChampions,
                    (target, parsed) -> registerChampions(dataset, target, parsed));
            filesDiscovered += loadDefinitions(
                    archiveDirectory,
                    localizedDirectory.resolve("item.json.gz"),
                    version,
                    rejectedFiles,
                    this::parseItems,
                    (target, parsed) -> registerItems(dataset, target, parsed));
            filesDiscovered += loadDefinitions(
                    archiveDirectory,
                    localizedDirectory.resolve("runesReforged.json.gz"),
                    version,
                    rejectedFiles,
                    this::parseRunes,
                    (target, parsed) -> registerRunes(dataset, target, parsed));
        }

        List<UnresolvedReference> unresolvedReferences = findUnresolvedReferences(dataset);
        LoadReport report = new LoadReport(
                filesDiscovered,
                loadedVersions,
                dataset.champions().size(),
                definitionCountChampion(dataset),
                dataset.items().size(),
                definitionCountItems(dataset),
                dataset.runes().size(),
                definitionCountRunes(dataset),
                unresolvedReferences,
                rejectedFiles,
                Duration.ofNanos(System.nanoTime() - startTime));
        return new LoadResult(dataset, report);
    }

    private <T> int loadDefinitions(
            Path archiveDirectory,
            Path file,
            GameVersion version,
            List<RejectedFile> rejectedFiles,
            JsonFileParser<T> parser,
            DefinitionRegistrar<T> registrar) {
        if (!Files.isRegularFile(file)) {
            rejectedFiles.add(rejected(archiveDirectory, file, "required version data file is missing", null));
            return 0;
        }
        try {
            List<T> parsed = parser.parse(file);
            registrar.register(version, parsed);
            return 1;
        } catch (IOException exception) {
            rejectedFiles.add(rejected(archiveDirectory, file, "could not read gzip file", exception));
        } catch (JacksonException exception) {
            rejectedFiles.add(rejected(archiveDirectory, file, "malformed JSON", exception));
        } catch (RecordException | IllegalArgumentException exception) {
            rejectedFiles.add(rejected(archiveDirectory, file, exception.getMessage(), null));
        }
        return 1;
    }

    private List<ParsedChampion> parseChampions(Path file) throws IOException, JacksonException, RecordException {
        JsonNode root = readJson(file);
        JsonNode data = requireObject(requiredField(root, "data", "champion.data"), "champion.data");
        List<ParsedChampion> champions = new ArrayList<>();
        Set<Integer> ids = new HashSet<>();
        for (Map.Entry<String, JsonNode> entry : data.properties()) {
            String location = "champion.data." + entry.getKey();
            JsonNode champion = requireObject(entry.getValue(), location);
            int id = requiredPositiveId(champion.get("key"), location + ".key");
            if (!ids.add(id)) {
                throw new RecordException("duplicate champion ID " + id);
            }
            Optional<Map<String, BigDecimal>> stats = optionalNumberMap(champion, "stats", location + ".stats");
            Optional<Map<String, BigDecimal>> baseStatistics = stats.map(values -> filterStatistics(values, false));
            Optional<Map<String, BigDecimal>> growthStatistics = stats.map(values -> filterStatistics(values, true));
            ChampionDefinition.Attributes attributes = new ChampionDefinition.Attributes(
                    optionalText(champion, "id", location + ".id"),
                    optionalText(champion, "name", location + ".name"),
                    optionalText(champion, "title", location + ".title"),
                    optionalTextArray(champion, "tags", location + ".tags"),
                    baseStatistics,
                    growthStatistics);
            champions.add(new ParsedChampion(id, attributes));
        }
        return List.copyOf(champions);
    }

    private List<ParsedItem> parseItems(Path file) throws IOException, JacksonException, RecordException {
        JsonNode root = readJson(file);
        JsonNode data = requireObject(requiredField(root, "data", "item.data"), "item.data");
        List<ParsedItem> items = new ArrayList<>();
        Set<Integer> ids = new HashSet<>();
        for (Map.Entry<String, JsonNode> entry : data.properties()) {
            String location = "item.data." + entry.getKey();
            JsonNode item = requireObject(entry.getValue(), location);
            int id = positiveId(entry.getKey(), location + " item ID");
            if (!ids.add(id)) {
                throw new RecordException("duplicate item ID " + id);
            }
            ItemDefinition.Attributes attributes = new ItemDefinition.Attributes(
                    optionalText(item, "name", location + ".name"),
                    optionalText(item, "description", location + ".description"),
                    optionalGold(item, location + ".gold"),
                    optionalNumberMap(item, "stats", location + ".stats"),
                    optionalTextArray(item, "tags", location + ".tags"),
                    optionalBooleanMap(item, "maps", location + ".maps"),
                    optionalPositiveIntArray(item, "from", location + ".from"),
                    optionalPositiveIntArray(item, "into", location + ".into"));
            items.add(new ParsedItem(id, attributes));
        }
        return List.copyOf(items);
    }

    private List<ParsedRune> parseRunes(Path file) throws IOException, JacksonException, RecordException {
        JsonNode root = readJson(file);
        if (root == null || !root.isArray()) {
            throw new RecordException("runesReforged root must be an array");
        }
        List<ParsedRune> runes = new ArrayList<>();
        Set<Integer> ids = new HashSet<>();
        for (int pathIndex = 0; pathIndex < root.size(); pathIndex++) {
            String pathLocation = "runesReforged[" + pathIndex + "]";
            JsonNode path = requireObject(root.get(pathIndex), pathLocation);
            int pathId = requiredPositiveId(path.get("id"), pathLocation + ".id");
            Optional<String> pathIdentifier = optionalText(path, "key", pathLocation + ".key");
            Optional<String> pathName = optionalText(path, "name", pathLocation + ".name");
            JsonNode slots = requiredArray(path, "slots", pathLocation + ".slots");
            for (int slotIndex = 0; slotIndex < slots.size(); slotIndex++) {
                String slotLocation = pathLocation + ".slots[" + slotIndex + "]";
                JsonNode slot = requireObject(slots.get(slotIndex), slotLocation);
                JsonNode runeArray = requiredArray(slot, "runes", slotLocation + ".runes");
                for (int runeIndex = 0; runeIndex < runeArray.size(); runeIndex++) {
                    String location = slotLocation + ".runes[" + runeIndex + "]";
                    JsonNode rune = requireObject(runeArray.get(runeIndex), location);
                    int id = requiredPositiveId(rune.get("id"), location + ".id");
                    if (!ids.add(id)) {
                        throw new RecordException("duplicate rune ID " + id);
                    }
                    RuneDefinition.Attributes attributes = new RuneDefinition.Attributes(
                            optionalText(rune, "key", location + ".key"),
                            optionalText(rune, "name", location + ".name"),
                            optionalText(rune, "shortDesc", location + ".shortDesc"),
                            optionalText(rune, "longDesc", location + ".longDesc"),
                            pathId,
                            pathIdentifier,
                            pathName,
                            slotIndex,
                            runeIndex);
                    runes.add(new ParsedRune(id, attributes));
                }
            }
        }
        return List.copyOf(runes);
    }

    private static void registerChampions(
            DataDragonDataset dataset, GameVersion version, List<ParsedChampion> champions) {
        for (ParsedChampion champion : champions) {
            dataset.registerChampionDefinition(version, champion.id(), champion.attributes());
        }
    }

    private static void registerItems(DataDragonDataset dataset, GameVersion version, List<ParsedItem> items) {
        for (ParsedItem item : items) {
            dataset.registerItemDefinition(version, item.id(), item.attributes());
        }
    }

    private static void registerRunes(DataDragonDataset dataset, GameVersion version, List<ParsedRune> runes) {
        for (ParsedRune rune : runes) {
            dataset.registerRuneDefinition(version, rune.id(), rune.attributes());
        }
    }

    private JsonNode readJson(Path file) throws IOException, JacksonException {
        try (GZIPInputStream input = new GZIPInputStream(Files.newInputStream(file))) {
            return objectMapper.readTree(input);
        }
    }

    private static List<String> parsePublishedVersions(JsonNode root) throws RecordException {
        if (root == null || !root.isArray()) {
            throw new RecordException("versions root must be an array");
        }
        List<String> versions = new ArrayList<>();
        Set<String> uniqueVersions = new HashSet<>();
        for (int index = 0; index < root.size(); index++) {
            JsonNode version = root.get(index);
            if (version == null || !version.isString() || version.stringValue().isBlank()) {
                throw new RecordException("versions[" + index + "] must be a nonblank string");
            }
            String versionNumber = version.stringValue();
            if (!uniqueVersions.add(versionNumber)) {
                throw new RecordException("duplicate published version " + versionNumber);
            }
            versions.add(versionNumber);
        }
        return List.copyOf(versions);
    }

    private static PatchMetadata parsePatchMetadata(JsonNode root) throws RecordException {
        JsonNode object = requireObject(root, "patch_map");
        String latestVersion = requiredText(object, "latest", "patch_map.latest");
        JsonNode mappings = requireObject(
                requiredField(object, "gameVersions", "patch_map.gameVersions"),
                "patch_map.gameVersions");
        Map<String, DataDragonDataset.PatchMapping> parsedMappings = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> entry : mappings.properties()) {
            String location = "patch_map.gameVersions." + entry.getKey();
            JsonNode mapping = requireObject(entry.getValue(), location);
            String dataDragonVersion = requiredText(mapping, "dataDragonVersion", location + ".dataDragonVersion");
            OptionalInt matchCount = optionalNonnegativeInt(mapping, "matchCount", location + ".matchCount");
            parsedMappings.put(
                    entry.getKey(), new DataDragonDataset.PatchMapping(dataDragonVersion, matchCount));
        }
        return new PatchMetadata(
                latestVersion,
                java.util.Collections.unmodifiableMap(new LinkedHashMap<>(parsedMappings)));
    }

    private static Optional<ItemDefinition.GoldPricing> optionalGold(JsonNode item, String location)
            throws RecordException {
        JsonNode gold = optionalField(item, "gold");
        if (gold == null) {
            return Optional.empty();
        }
        JsonNode object = requireObject(gold, location);
        return Optional.of(new ItemDefinition.GoldPricing(
                optionalNonnegativeLong(object, "base", location + ".base"),
                optionalNonnegativeLong(object, "total", location + ".total"),
                optionalNonnegativeLong(object, "sell", location + ".sell"),
                optionalBoolean(object, "purchasable", location + ".purchasable")));
    }

    private static Optional<String> optionalText(JsonNode parent, String name, String location)
            throws RecordException {
        JsonNode value = optionalField(parent, name);
        if (value == null) {
            return Optional.empty();
        }
        if (!value.isString()) {
            throw new RecordException(location + " must be a string or null");
        }
        return Optional.of(value.stringValue());
    }

    private static String requiredText(JsonNode parent, String name, String location) throws RecordException {
        JsonNode value = requiredField(parent, name, location);
        if (!value.isString() || value.stringValue().isBlank()) {
            throw new RecordException(location + " must be a nonblank string");
        }
        return value.stringValue();
    }

    private static Optional<List<String>> optionalTextArray(JsonNode parent, String name, String location)
            throws RecordException {
        JsonNode value = optionalField(parent, name);
        if (value == null) {
            return Optional.empty();
        }
        if (!value.isArray()) {
            throw new RecordException(location + " must be an array or null");
        }
        List<String> strings = new ArrayList<>(value.size());
        for (int index = 0; index < value.size(); index++) {
            JsonNode item = value.get(index);
            if (item == null || !item.isString()) {
                throw new RecordException(location + "[" + index + "] must be a string");
            }
            strings.add(item.stringValue());
        }
        return Optional.of(List.copyOf(strings));
    }

    private static Optional<List<Integer>> optionalPositiveIntArray(JsonNode parent, String name, String location)
            throws RecordException {
        JsonNode value = optionalField(parent, name);
        if (value == null) {
            return Optional.empty();
        }
        if (!value.isArray()) {
            throw new RecordException(location + " must be an array or null");
        }
        List<Integer> ids = new ArrayList<>(value.size());
        for (int index = 0; index < value.size(); index++) {
            ids.add(requiredPositiveId(value.get(index), location + "[" + index + "]"));
        }
        return Optional.of(List.copyOf(ids));
    }

    private static Optional<Map<String, BigDecimal>> optionalNumberMap(JsonNode parent, String name, String location)
            throws RecordException {
        JsonNode value = optionalField(parent, name);
        if (value == null) {
            return Optional.empty();
        }
        JsonNode object = requireObject(value, location);
        Map<String, BigDecimal> numbers = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> entry : object.properties()) {
            if (entry.getValue() == null || !entry.getValue().isNumber()) {
                throw new RecordException(location + "." + entry.getKey() + " must be numeric");
            }
            try {
                numbers.put(entry.getKey(), new BigDecimal(entry.getValue().toString()));
            } catch (NumberFormatException exception) {
                throw new RecordException(location + "." + entry.getKey() + " is not a finite decimal");
            }
        }
        return Optional.of(Collections.unmodifiableMap(numbers));
    }

    private static Optional<Map<String, Boolean>> optionalBooleanMap(JsonNode parent, String name, String location)
            throws RecordException {
        JsonNode value = optionalField(parent, name);
        if (value == null) {
            return Optional.empty();
        }
        JsonNode object = requireObject(value, location);
        Map<String, Boolean> booleans = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> entry : object.properties()) {
            if (entry.getValue() == null || !entry.getValue().isBoolean()) {
                throw new RecordException(location + "." + entry.getKey() + " must be a boolean");
            }
            booleans.put(entry.getKey(), entry.getValue().booleanValue());
        }
        return Optional.of(Collections.unmodifiableMap(booleans));
    }

    private static Map<String, BigDecimal> filterStatistics(Map<String, BigDecimal> statistics, boolean growth) {
        Map<String, BigDecimal> filtered = new LinkedHashMap<>();
        for (Map.Entry<String, BigDecimal> entry : statistics.entrySet()) {
            if (entry.getKey().toLowerCase(java.util.Locale.ROOT).endsWith("perlevel") == growth) {
                filtered.put(entry.getKey(), entry.getValue());
            }
        }
        return Collections.unmodifiableMap(filtered);
    }

    private static OptionalLong optionalNonnegativeLong(JsonNode parent, String name, String location)
            throws RecordException {
        JsonNode value = optionalField(parent, name);
        if (value == null) {
            return OptionalLong.empty();
        }
        if (!value.isIntegralNumber() || !value.canConvertToLong()) {
            throw new RecordException(location + " must be a 64-bit integer or null");
        }
        long number = value.longValue();
        if (number < 0) {
            throw new RecordException(location + " must not be negative");
        }
        return OptionalLong.of(number);
    }

    private static Optional<Boolean> optionalBoolean(JsonNode parent, String name, String location)
            throws RecordException {
        JsonNode value = optionalField(parent, name);
        if (value == null) {
            return Optional.empty();
        }
        if (!value.isBoolean()) {
            throw new RecordException(location + " must be a boolean or null");
        }
        return Optional.of(value.booleanValue());
    }

    private static OptionalInt optionalNonnegativeInt(JsonNode parent, String name, String location)
            throws RecordException {
        JsonNode value = optionalField(parent, name);
        if (value == null) {
            return OptionalInt.empty();
        }
        int number = requiredPositiveOrZeroId(value, location);
        return OptionalInt.of(number);
    }

    private static int requiredPositiveId(JsonNode value, String location) throws RecordException {
        int id;
        if (value != null && value.isString()) {
            id = positiveId(value.stringValue(), location);
        } else if (value != null && value.isIntegralNumber() && value.canConvertToInt()) {
            id = value.intValue();
            if (id <= 0) {
                throw new RecordException(location + " must be positive");
            }
        } else {
            throw new RecordException(location + " must be a positive integer or numeric string");
        }
        return id;
    }

    private static int requiredPositiveOrZeroId(JsonNode value, String location) throws RecordException {
        if (value != null && value.isIntegralNumber() && value.canConvertToInt() && value.intValue() >= 0) {
            return value.intValue();
        }
        throw new RecordException(location + " must be a nonnegative 32-bit integer");
    }

    private static int positiveId(String value, String location) throws RecordException {
        try {
            int id = Integer.parseInt(value);
            if (id > 0) {
                return id;
            }
        } catch (NumberFormatException exception) {
            throw new RecordException(location + " must be a positive integer");
        }
        throw new RecordException(location + " must be a positive integer");
    }

    private static JsonNode requiredArray(JsonNode parent, String name, String location) throws RecordException {
        JsonNode value = requiredField(parent, name, location);
        if (!value.isArray()) {
            throw new RecordException(location + " must be an array");
        }
        return value;
    }

    private static JsonNode requireObject(JsonNode value, String location) throws RecordException {
        if (value == null || !value.isObject()) {
            throw new RecordException(location + " must be an object");
        }
        return value;
    }

    private static JsonNode requiredField(JsonNode parent, String name, String location) throws RecordException {
        JsonNode value = parent.get(name);
        if (value == null) {
            throw new RecordException("missing required field " + location);
        }
        if (value.isNull()) {
            throw new RecordException("required field " + location + " is null");
        }
        return value;
    }

    private static JsonNode optionalField(JsonNode parent, String name) {
        JsonNode value = parent.get(name);
        return value == null || value.isNull() ? null : value;
    }

    private static List<UnresolvedReference> findUnresolvedReferences(DataDragonDataset dataset) {
        List<UnresolvedReference> unresolved = new ArrayList<>();
        for (GameVersion version : dataset.gameVersions()) {
            for (ItemDefinition item : version.itemDefinitions()) {
                for (int id : item.unresolvedRecipeComponentIds()) {
                    unresolved.add(new UnresolvedReference(
                            version.versionNumber() + "/items/" + item.id() + "/from", Integer.toString(id)));
                }
                for (int id : item.unresolvedUpgradeItemIds()) {
                    unresolved.add(new UnresolvedReference(
                            version.versionNumber() + "/items/" + item.id() + "/into", Integer.toString(id)));
                }
            }
        }
        for (Map.Entry<String, DataDragonDataset.PatchMapping> entry : dataset.patchMappings().entrySet()) {
            if (dataset.findGameVersion(entry.getValue().dataDragonVersion()).isEmpty()) {
                unresolved.add(new UnresolvedReference(
                        "patch_map.gameVersions." + entry.getKey(), entry.getValue().dataDragonVersion()));
            }
        }
        dataset.latestVersionNumber().filter(version -> dataset.findGameVersion(version).isEmpty()).ifPresent(version ->
                unresolved.add(new UnresolvedReference("patch_map.latest", version)));
        return List.copyOf(unresolved);
    }

    private static int definitionCountChampion(DataDragonDataset dataset) {
        return dataset.gameVersions().stream().mapToInt(version -> version.championDefinitions().size()).sum();
    }

    private static int definitionCountItems(DataDragonDataset dataset) {
        return dataset.gameVersions().stream().mapToInt(version -> version.itemDefinitions().size()).sum();
    }

    private static int definitionCountRunes(DataDragonDataset dataset) {
        return dataset.gameVersions().stream().mapToInt(version -> version.runeDefinitions().size()).sum();
    }

    private static RejectedFile rejected(Path archiveDirectory, Path file, String reason, Exception exception) {
        String location = archiveDirectory.relativize(file).toString().replace('\\', '/');
        String detail = exception == null || exception.getMessage() == null ? "" : ": " + exception.getMessage();
        String oneLineReason = reason + detail;
        return new RejectedFile(location, oneLineReason.replace('\n', ' ').replace('\r', ' '));
    }

    private record PatchMetadata(String latestVersion, Map<String, DataDragonDataset.PatchMapping> mappings) {
    }

    @FunctionalInterface
    private interface JsonFileParser<T> {
        List<T> parse(Path path) throws IOException, JacksonException, RecordException;
    }

    @FunctionalInterface
    private interface DefinitionRegistrar<T> {
        void register(GameVersion version, List<T> definitions);
    }

    private static final class RecordException extends Exception {
        private RecordException(String message) {
            super(message);
        }
    }
}
