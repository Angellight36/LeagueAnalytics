package com.angellight.leagueanalytics.http;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import tools.jackson.databind.ObjectMapper;

/** Serializes inspection trees and never receives interconnected domain objects. */
final class JsonPageRenderer {
    private final ObjectMapper objectMapper = new ObjectMapper();

    byte[] render(ExplorerPage page, Map<String, Object> inspection, InspectionContext context) throws IOException {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("title", page.title());
        String url = context.pageBaseUrl();
        if (context.page() > 1) {
            url += (url.contains("?") ? "&" : "?") + "page=" + context.page();
        }
        response.put("url", url);
        response.put("object", inspection);
        return objectMapper.writeValueAsBytes(response);
    }

    byte[] renderError(int status, String message) throws IOException {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("status", status);
        response.put("error", message);
        return objectMapper.writeValueAsBytes(response);
    }

    static byte[] toUtf8(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }
}
