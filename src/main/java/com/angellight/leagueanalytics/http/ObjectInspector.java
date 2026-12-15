package com.angellight.leagueanalytics.http;

import java.lang.reflect.Array;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.Set;

import com.angellight.leagueanalytics.model.Champion;
import com.angellight.leagueanalytics.model.ChampionDefinition;
import com.angellight.leagueanalytics.model.DataDragonDataset;
import com.angellight.leagueanalytics.model.GameVersion;
import com.angellight.leagueanalytics.model.Item;
import com.angellight.leagueanalytics.model.ItemDefinition;
import com.angellight.leagueanalytics.model.Match;
import com.angellight.leagueanalytics.model.MatchDataset;
import com.angellight.leagueanalytics.model.Participant;
import com.angellight.leagueanalytics.model.Player;
import com.angellight.leagueanalytics.model.Rune;
import com.angellight.leagueanalytics.model.RuneDefinition;
import com.angellight.leagueanalytics.model.MatchTimeline;
import com.angellight.leagueanalytics.model.TimelineFrame;

/** Builds a safe, paginated tree containing approved model values and links to domain objects. */
final class ObjectInspector {
    private static final int MAX_DEPTH = 8;
    // Only these domain types and accessor names may execute during an inspection.
    private static final Map<Class<?>, Set<String>> DOMAIN_ACCESSORS = Map.ofEntries(
            Map.entry(MatchDataset.class, Set.of("players", "matches")),
            Map.entry(Player.class, Set.of(
                    "puuid", "identityType", "isPersistent", "identityId", "localMatchId",
                    "localParticipantId", "latestGameName", "latestTagline", "participants")),
            Map.entry(Match.class, Set.of(
                    "matchId", "gameId", "gameCreationTimestamp", "gameStartTimestamp", "gameEndTimestamp",
                    "gameDuration", "gameVersion", "gameMode", "gameType", "endOfGameResult", "mapId",
                    "queueId", "platformId", "tournamentCode", "dataDragonVersion", "participants", "timeline")),
            Map.entry(Participant.class, Set.of(
                    "player", "match", "participantId", "gameName", "tagline", "statistics", "championId",
                    "championName", "championLevel", "teamId", "playerSubteamId", "teamPosition",
                    "individualPosition", "lane", "role", "win", "placement", "kills", "deaths", "assists",
                    "goldEarned", "goldSpent", "laneMinionsKilled", "neutralMinionsKilled", "inventorySlots",
                    "championDefinition", "itemDefinitions", "perks", "runeDefinitions")),
            Map.entry(DataDragonDataset.class, Set.of(
                    "gameVersions", "latestVersion", "latestVersionNumber", "patchMappings", "champions", "items", "runes")),
            Map.entry(GameVersion.class, Set.of(
                    "versionNumber", "championDefinitions", "itemDefinitions", "runeDefinitions")),
            Map.entry(Champion.class, Set.of("id", "definitions")),
            Map.entry(ChampionDefinition.class, Set.of(
                    "id", "champion", "gameVersion", "identifier", "displayName", "title", "tags",
                    "baseStatistics", "growthStatistics")),
            Map.entry(Item.class, Set.of("id", "definitions")),
            Map.entry(ItemDefinition.class, Set.of(
                    "id", "item", "gameVersion", "name", "description", "gold", "statistics", "tags",
                    "mapAvailability", "recipeComponentIds", "upgradeItemIds", "recipeComponents", "upgrades",
                    "unresolvedRecipeComponentIds", "unresolvedUpgradeItemIds")),
            Map.entry(Rune.class, Set.of("id", "definitions")),
            Map.entry(RuneDefinition.class, Set.of(
                    "id", "rune", "gameVersion", "identifier", "name", "shortDescription", "longDescription",
                    "pathId", "pathIdentifier", "pathName", "slotIndex", "runeIndexInSlot")),
            Map.entry(MatchTimeline.class, Set.of(
                    "match", "dataVersion", "metadataParticipantPuuids", "metadataFields", "gameId",
                    "frameIntervalMillis", "endOfGameResult", "participants", "findParticipant",
                    "infoFields", "frames")),
            Map.entry(TimelineFrame.class, Set.of(
                    "timeline", "index", "timestampMillis", "participantFrames", "findParticipantFrame",
                    "events", "fields")));
    private static final Set<String> OBJECT_METHODS = Set.of(
            "getClass", "toString", "hashCode", "equals", "clone", "finalize",
            "notify", "notifyAll", "wait");

    Map<String, Object> inspectRoot(String name, Object value, InspectionContext context) {
        if (value != null && DOMAIN_ACCESSORS.containsKey(value.getClass())) {
            return inspectDomainObject(name, value, context);
        }
        return inspectValue(name, value, 0, context, new IdentityHashMap<>());
    }

    private Map<String, Object> inspectValue(
            String name,
            Object value,
            int depth,
            InspectionContext context,
            IdentityHashMap<Object, Boolean> ancestors) {
        if (depth > MAX_DEPTH) {
            return node(name, typeName(value), "truncated", "Maximum embedded inspection depth reached.");
        }
        if (value == null) {
            return node(name, "null", "null", null);
        }
        if (isScalar(value)) {
            return node(name, typeName(value), "value", scalarValue(value));
        }
        if (value instanceof Optional<?> optional) {
            Map<String, Object> result = node(name, "Optional", "optional", null);
            result.put("present", optional.isPresent());
            if (optional.isPresent()) {
                result.put("value", inspectValue("value", optional.orElseThrow(), depth + 1, context, ancestors));
            }
            return result;
        }
        if (value instanceof OptionalInt optional) {
            return inspectPrimitiveOptional(name, "OptionalInt", optional.isPresent(),
                    optional.isPresent() ? optional.getAsInt() : null, depth, context, ancestors);
        }
        if (value instanceof OptionalLong optional) {
            return inspectPrimitiveOptional(name, "OptionalLong", optional.isPresent(),
                    optional.isPresent() ? optional.getAsLong() : null, depth, context, ancestors);
        }
        if (value instanceof OptionalDouble optional) {
            return inspectPrimitiveOptional(name, "OptionalDouble", optional.isPresent(),
                    optional.isPresent() ? optional.getAsDouble() : null, depth, context, ancestors);
        }
        if (DOMAIN_ACCESSORS.containsKey(value.getClass())) {
            return referenceNode(name, value, context.api());
        }
        if (value.getClass().isArray()) {
            return inspectArray(name, value, depth, context, ancestors);
        }
        if (value instanceof Collection<?> collection) {
            return inspectCollection(name, collection, depth, context, ancestors);
        }
        if (value instanceof Map<?, ?> map) {
            return inspectMap(name, map, depth, context, ancestors);
        }
        if (value.getClass().isRecord()) {
            return inspectRecord(name, value, depth, context, ancestors);
        }
        return node(name, typeName(value), "unsupported", "Value type is not permitted for inspection.");
    }

    private Map<String, Object> inspectPrimitiveOptional(
            String name,
            String type,
            boolean present,
            Object value,
            int depth,
            InspectionContext context,
            IdentityHashMap<Object, Boolean> ancestors) {
        Map<String, Object> result = node(name, type, "optional", null);
        result.put("present", present);
        if (present) {
            result.put("value", inspectValue("value", value, depth + 1, context, ancestors));
        }
        return result;
    }

    private Map<String, Object> inspectDomainObject(String name, Object value, InspectionContext context) {
        Map<String, Object> result = node(name, typeName(value), "object", null);
        DomainReference reference = domainReference(value, context.api());
        result.put("id", reference.id());
        result.put("url", reference.url());
        result.put("members", inspectDomainMembers(value, 0, context, new IdentityHashMap<>()));
        return result;
    }

    private Map<String, Object> inspectArray(
            String name,
            Object array,
            int depth,
            InspectionContext context,
            IdentityHashMap<Object, Boolean> ancestors) {
        Map<String, Object> result = node(name, typeName(array), "array", null);
        int length = Array.getLength(array);
        addPageInformation(result, length, context);
        if (enter(array, ancestors)) {
            return cycleNode(name, typeName(array));
        }
        try {
            List<Object> items = new ArrayList<>();
            int start = pageStart(length, context);
            int end = (int) Math.min(length, (long) start + context.pageSize());
            for (int index = start; index < end; index++) {
                items.add(inspectValue("[" + index + "]", Array.get(array, index), depth + 1, context, ancestors));
            }
            result.put("items", items);
        } finally {
            ancestors.remove(array);
        }
        return result;
    }

    private Map<String, Object> inspectCollection(
            String name,
            Collection<?> collection,
            int depth,
            InspectionContext context,
            IdentityHashMap<Object, Boolean> ancestors) {
        Map<String, Object> result = node(name, typeName(collection), "collection", null);
        int size = collection.size();
        addPageInformation(result, size, context);
        if (enter(collection, ancestors)) {
            return cycleNode(name, typeName(collection));
        }
        try {
            int start = pageStart(size, context);
            int end = (int) Math.min(size, (long) start + context.pageSize());
            List<Object> items = new ArrayList<>(Math.max(0, end - start));
            int index = 0;
            for (Object item : collection) {
                if (index >= end) {
                    break;
                }
                if (index >= start) {
                    items.add(inspectValue("[" + index + "]", item, depth + 1, context, ancestors));
                }
                index++;
            }
            result.put("items", items);
        } finally {
            ancestors.remove(collection);
        }
        return result;
    }

    private Map<String, Object> inspectMap(
            String name,
            Map<?, ?> map,
            int depth,
            InspectionContext context,
            IdentityHashMap<Object, Boolean> ancestors) {
        Map<String, Object> result = node(name, typeName(map), "map", null);
        int size = map.size();
        addPageInformation(result, size, context);
        if (enter(map, ancestors)) {
            return cycleNode(name, typeName(map));
        }
        try {
            int start = pageStart(size, context);
            int end = (int) Math.min(size, (long) start + context.pageSize());
            List<Object> entries = new ArrayList<>(Math.max(0, end - start));
            int index = 0;
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (index >= end) {
                    break;
                }
                if (index >= start) {
                    Map<String, Object> inspectedEntry = node("[" + index + "]", "Map.Entry", "entry", null);
                    inspectedEntry.put("key", inspectValue("key", entry.getKey(), depth + 1, context, ancestors));
                    inspectedEntry.put("value", inspectValue("value", entry.getValue(), depth + 1, context, ancestors));
                    entries.add(inspectedEntry);
                }
                index++;
            }
            result.put("entries", entries);
        } finally {
            ancestors.remove(map);
        }
        return result;
    }

    private Map<String, Object> inspectRecord(
            String name,
            Object record,
            int depth,
            InspectionContext context,
            IdentityHashMap<Object, Boolean> ancestors) {
        if (enter(record, ancestors)) {
            return cycleNode(name, typeName(record));
        }
        try {
            List<Object> members = new ArrayList<>();
            for (var component : record.getClass().getRecordComponents()) {
                try {
                    Object componentValue = component.getAccessor().invoke(record);
                    members.add(inspectValue(component.getName(), componentValue, depth + 1, context, ancestors));
                } catch (IllegalAccessException | InvocationTargetException exception) {
                    members.add(errorNode(component.getName(), component.getType().getTypeName()));
                }
            }
            Map<String, Object> result = node(name, typeName(record), "record", null);
            result.put("members", members);
            return result;
        } finally {
            ancestors.remove(record);
        }
    }

    private List<Object> inspectDomainMembers(
            Object value,
            int depth,
            InspectionContext context,
            IdentityHashMap<Object, Boolean> ancestors) {
        Set<String> permittedAccessors = DOMAIN_ACCESSORS.get(value.getClass());
        List<Method> accessors = new ArrayList<>();
        for (Method method : value.getClass().getDeclaredMethods()) {
            int modifiers = method.getModifiers();
            if (permittedAccessors.contains(method.getName())
                    && Modifier.isPublic(modifiers)
                    && !Modifier.isStatic(modifiers)
                    && !method.isSynthetic()
                    && method.getParameterCount() == 0
                    && method.getReturnType() != void.class
                    && !OBJECT_METHODS.contains(method.getName())) {
                accessors.add(method);
            }
        }
        accessors.sort(Comparator.comparing(Method::getName));

        List<Object> members = new ArrayList<>(accessors.size());
        for (Method accessor : accessors) {
            try {
                Object memberValue = accessor.invoke(value);
                members.add(inspectValue(
                        accessor.getName(), memberValue, depth + 1, context, ancestors));
            } catch (IllegalAccessException | InvocationTargetException exception) {
                members.add(errorNode(accessor.getName(), accessor.getReturnType().getTypeName()));
            }
        }
        return members;
    }

    private static void addPageInformation(Map<String, Object> result, int size, InspectionContext context) {
        result.put("size", size);
        result.put("page", context.page());
        result.put("pageSize", context.pageSize());
        if (context.page() > 1) {
            result.put("previousUrl", context.pageUrl(context.page() - 1));
        }
        if ((long) pageStart(size, context) + context.pageSize() < size) {
            result.put("nextUrl", context.pageUrl(context.page() + 1));
        }
    }

    private static int pageStart(int size, InspectionContext context) {
        return (int) Math.min(size, (long) (context.page() - 1) * context.pageSize());
    }

    private static boolean enter(Object value, IdentityHashMap<Object, Boolean> ancestors) {
        if (ancestors.containsKey(value)) {
            return true;
        }
        ancestors.put(value, Boolean.TRUE);
        return false;
    }

    private static Map<String, Object> referenceNode(String name, Object value, boolean api) {
        DomainReference reference = domainReference(value, api);
        Map<String, Object> result = node(name, typeName(value), "reference", null);
        result.put("id", reference.id());
        result.put("url", reference.url());
        return result;
    }

    private static DomainReference domainReference(Object value, boolean api) {
        String prefix = api ? "/api" : "";
        if (value instanceof MatchDataset) {
            return new DomainReference("dataset", prefix + "/");
        }
        if (value instanceof DataDragonDataset) {
            return new DomainReference("dataDragon", prefix + "/datadragon");
        }
        if (value instanceof GameVersion version) {
            String path = "/datadragon/versions/" + encodePathSegment(version.versionNumber());
            return new DomainReference(version.versionNumber(), prefix + path);
        }
        if (value instanceof Champion champion) {
            return new DomainReference(Integer.toString(champion.id()), prefix + "/champions/" + champion.id());
        }
        if (value instanceof ChampionDefinition definition) {
            String path = "/champions/" + definition.id() + "/definitions/"
                    + encodePathSegment(definition.gameVersion().versionNumber());
            return new DomainReference(definition.id() + "/" + definition.gameVersion().versionNumber(), prefix + path);
        }
        if (value instanceof Item item) {
            return new DomainReference(Integer.toString(item.id()), prefix + "/items/" + item.id());
        }
        if (value instanceof ItemDefinition definition) {
            String path = "/items/" + definition.id() + "/definitions/"
                    + encodePathSegment(definition.gameVersion().versionNumber());
            return new DomainReference(definition.id() + "/" + definition.gameVersion().versionNumber(), prefix + path);
        }
        if (value instanceof Rune rune) {
            return new DomainReference(Integer.toString(rune.id()), prefix + "/runes/" + rune.id());
        }
        if (value instanceof RuneDefinition definition) {
            String path = "/runes/" + definition.id() + "/definitions/"
                    + encodePathSegment(definition.gameVersion().versionNumber());
            return new DomainReference(definition.id() + "/" + definition.gameVersion().versionNumber(), prefix + path);
        }
        if (value instanceof Player player) {
            if (!player.isPersistent()) {
                String matchId = player.localMatchId().orElseThrow();
                int participantId = player.localParticipantId().orElseThrow();
                String url = prefix + "/bot-identities/" + encodePathSegment(matchId) + "/" + participantId;
                return new DomainReference(player.identityId(), url);
            }
            return new DomainReference(player.puuid(), prefix + "/players/" + encodePathSegment(player.puuid()));
        }
        if (value instanceof Match match) {
            return new DomainReference(match.matchId(), prefix + "/matches/" + encodePathSegment(match.matchId()));
        }
        if (value instanceof Participant participant) {
            String matchId = participant.match().matchId();
            String url = prefix + "/matches/" + encodePathSegment(matchId)
                    + "/participants/" + participant.participantId();
            return new DomainReference(matchId + "/" + participant.participantId(), url);
        }
        if (value instanceof MatchTimeline timeline) {
            String matchId = timeline.match().matchId();
            String url = prefix + "/matches/" + encodePathSegment(matchId) + "/timeline";
            return new DomainReference(matchId + "/timeline", url);
        }
        if (value instanceof TimelineFrame frame) {
            String matchId = frame.timeline().match().matchId();
            String url = prefix + "/matches/" + encodePathSegment(matchId)
                    + "/timeline/frames/" + frame.index();
            return new DomainReference(matchId + "/timeline/frames/" + frame.index(), url);
        }
        throw new IllegalArgumentException("Unrecognized domain reference type: " + value.getClass().getTypeName());
    }

    static String encodePathSegment(String value) {
        byte[] bytes = value.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        StringBuilder encoded = new StringBuilder(bytes.length);
        for (byte currentByte : bytes) {
            int character = currentByte & 0xff;
            if ((character >= 'A' && character <= 'Z')
                    || (character >= 'a' && character <= 'z')
                    || (character >= '0' && character <= '9')
                    || character == '-' || character == '.' || character == '_' || character == '~') {
                encoded.append((char) character);
            } else {
                encoded.append('%');
                encoded.append(Character.toUpperCase(Character.forDigit(character >>> 4, 16)));
                encoded.append(Character.toUpperCase(Character.forDigit(character & 0xf, 16)));
            }
        }
        return encoded.toString();
    }

    private static Map<String, Object> cycleNode(String name, String type) {
        return node(name, type, "cycle", "Circular embedded value omitted.");
    }

    private static Map<String, Object> errorNode(String name, String type) {
        return node(name, type, "error", "Accessor could not be read.");
    }

    private static Map<String, Object> node(String name, String type, String kind, Object value) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("name", name);
        result.put("type", type);
        result.put("kind", kind);
        if (kind.equals("value") || kind.equals("null") || kind.equals("truncated")
                || kind.equals("unsupported") || kind.equals("cycle") || kind.equals("error")) {
            result.put("value", value);
        }
        return result;
    }

    private static boolean isScalar(Object value) {
        Class<?> type = value.getClass();
        return value instanceof String
                || value instanceof BigDecimal
                || type == boolean.class || type == Boolean.class
                || type == byte.class || type == Byte.class
                || type == short.class || type == Short.class
                || type == int.class || type == Integer.class
                || type == long.class || type == Long.class
                || type == float.class || type == Float.class
                || type == double.class || type == Double.class
                || type == char.class || type == Character.class
                || value instanceof Enum<?> || value instanceof Instant || value instanceof Duration;
    }

    private static Object scalarValue(Object value) {
        if (value instanceof Instant || value instanceof Duration || value instanceof Enum<?> || value instanceof Character) {
            return value.toString();
        }
        return value;
    }

    private static String typeName(Object value) {
        if (value == null) {
            return "null";
        }
        if (value.getClass().isArray()) {
            return value.getClass().getComponentType().getTypeName() + "[]";
        }
        return value.getClass().getTypeName();
    }

    private record DomainReference(String id, String url) {
    }
}
