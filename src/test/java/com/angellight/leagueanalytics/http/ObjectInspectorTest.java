package com.angellight.leagueanalytics.http;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies the inspector's value support, recursion limits, and method restrictions. */
public final class ObjectInspectorTest {
    @Test
    void inspectsScalarOptionalRecordArrayCollectionMapAndNullValues() {
        ObjectInspector inspector = new ObjectInspector();
        InspectionContext context = new InspectionContext(1, 25, "/api/test", true);
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("empty", "");
        map.put("missing", null);
        int[] array = {0, 1, 2};
        InspectorRecord record = new InspectorRecord(
                0,
                Optional.empty(),
                Instant.parse("2026-01-01T00:00:00Z"),
                Duration.ofSeconds(12),
                array,
                List.of("first", "second"),
                map,
                null,
                FixtureMode.READY);

        Map<String, Object> inspected = inspector.inspectRoot("record", record, context);

        assertEquals("record", inspected.get("kind"));
        List<?> members = (List<?>) inspected.get("members");
        assertEquals(0, member(members, "zero").get("value"));
        assertEquals(false, member(members, "missingOptional").get("present"));
        assertEquals("value", ((Map<?, ?>) member(members, "timestamp")).get("kind"));
        assertEquals("value", ((Map<?, ?>) member(members, "duration")).get("kind"));
        assertEquals("array", member(members, "array").get("kind"));
        assertEquals(3, member(members, "array").get("size"));
        assertEquals("collection", member(members, "collection").get("kind"));
        assertEquals("map", member(members, "map").get("kind"));
        assertEquals("null", member(members, "nullValue").get("kind"));
        assertEquals("READY", member(members, "mode").get("value"));
    }

    @Test
    void detectsCyclesAndStopsAtTheEmbeddedDepthLimit() {
        ObjectInspector inspector = new ObjectInspector();
        InspectionContext context = new InspectionContext(1, 25, "/api/test", true);
        List<Object> cycle = new ArrayList<>();
        cycle.add(cycle);
        Map<String, Object> inspectedCycle = inspector.inspectRoot("cycle", cycle, context);
        List<?> cycleItems = (List<?>) inspectedCycle.get("items");
        assertEquals("cycle", ((Map<?, ?>) cycleItems.getFirst()).get("kind"));

        Object deeplyNested = "end";
        for (int index = 0; index < 12; index++) {
            deeplyNested = List.of(deeplyNested);
        }
        Map<String, Object> inspectedDepth = inspector.inspectRoot("nested", deeplyNested, context);
        assertTrue(containsKind(inspectedDepth, "truncated"));
    }

    @Test
    void doesNotInvokeMethodsOnUnrecognizedObjects() {
        DangerousObject.invocations = 0;
        ObjectInspector inspector = new ObjectInspector();
        InspectionContext context = new InspectionContext(1, 25, "/api/test", true);

        Map<String, Object> inspected = inspector.inspectRoot("danger", new DangerousObject(), context);

        assertEquals("unsupported", inspected.get("kind"));
        assertEquals(0, DangerousObject.invocations);
        assertFalse(inspected.containsKey("members"));
    }

    private static Map<?, ?> member(List<?> members, String name) {
        for (Object member : members) {
            Map<?, ?> value = (Map<?, ?>) member;
            if (value.get("name").equals(name)) {
                return value;
            }
        }
        throw new AssertionError("Missing member " + name);
    }

    private static boolean containsKind(Object value, String kind) {
        if (value instanceof Map<?, ?> map) {
            if (kind.equals(map.get("kind"))) {
                return true;
            }
            for (Object child : map.values()) {
                if (containsKind(child, kind)) {
                    return true;
                }
            }
        }
        if (value instanceof Iterable<?> iterable) {
            for (Object child : iterable) {
                if (containsKind(child, kind)) {
                    return true;
                }
            }
        }
        return false;
    }

    private enum FixtureMode {
        READY
    }

    private record InspectorRecord(
            int zero,
            Optional<String> missingOptional,
            Instant timestamp,
            Duration duration,
            int[] array,
            List<String> collection,
            Map<String, Object> map,
            Object nullValue,
            FixtureMode mode) {
    }

    private static final class DangerousObject {
        private static int invocations;

        public String revealSecret() {
            invocations++;
            return "secret";
        }
    }
}
