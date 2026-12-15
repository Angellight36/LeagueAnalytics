package com.angellight.leagueanalytics.http;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import com.angellight.leagueanalytics.model.DataDragonDataset;
import com.angellight.leagueanalytics.model.MatchDataset;

/** Validates HTTP requests and delegates routing, inspection, and rendering. */
final class ExplorerHttpHandler implements HttpHandler {
    private static final int DEFAULT_PAGE_SIZE = 25;
    private static final int MAX_PAGE_SIZE = 100;

    private final MatchDataset matchDataset;
    private final DataDragonDataset dataDragonDataset;
    private final ExplorerController controller;
    private final ObjectInspector inspector = new ObjectInspector();
    private final HtmlPageRenderer htmlRenderer = new HtmlPageRenderer();
    private final JsonPageRenderer jsonRenderer = new JsonPageRenderer();

    ExplorerHttpHandler(MatchDataset matchDataset, DataDragonDataset dataDragonDataset) {
        this.matchDataset = matchDataset;
        this.dataDragonDataset = dataDragonDataset;
        controller = new ExplorerController(matchDataset, dataDragonDataset);
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        boolean api = exchange.getRequestURI().getRawPath().equals("/api")
                || exchange.getRequestURI().getRawPath().startsWith("/api/");
        try {
            if (!exchange.getRequestMethod().equals("GET")) {
                exchange.getResponseHeaders().set("Allow", "GET");
                sendError(exchange, api, 405, "Only GET requests are supported.");
                return;
            }

            List<String> path = decodePath(exchange.getRequestURI().getRawPath(), api);
            Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
            validateQuery(path, query);
            int pageNumber = parsePositiveInteger(query.get("page"), "page", 1);
            int pageSize = parsePositiveInteger(query.get("pageSize"), "pageSize", DEFAULT_PAGE_SIZE);
            if (pageSize > MAX_PAGE_SIZE) {
                throw new ExplorerRequestException(400, "pageSize must not exceed " + MAX_PAGE_SIZE + ".");
            }

            ExplorerPage page = controller.resolve(path, query);
            String prefix = api ? "/api" : "";
            String baseUrl = paginationBaseUrl(prefix + page.path(), query);
            InspectionContext context = new InspectionContext(pageNumber, pageSize, baseUrl, api);
            Map<String, Object> inspection = inspector.inspectRoot(page.nodeName(), page.value(), context);

            if (api) {
                send(exchange, 200, "application/json; charset=utf-8", jsonRenderer.render(page, inspection, context));
            } else {
                byte[] body = JsonPageRenderer.toUtf8(
                        htmlRenderer.render(page, inspection, matchDataset, dataDragonDataset, context));
                send(exchange, 200, "text/html; charset=utf-8", body);
            }
        } catch (ExplorerRequestException exception) {
            sendError(exchange, api, exception.statusCode(), exception.getMessage());
        } catch (IllegalArgumentException exception) {
            sendError(exchange, api, 400, "The request contains an invalid path or query value.");
        } catch (RuntimeException exception) {
            sendError(exchange, api, 500, "The explorer could not render this request.");
        } finally {
            exchange.close();
        }
    }

    private void sendError(HttpExchange exchange, boolean api, int status, String message) throws IOException {
        if (api) {
            send(exchange, status, "application/json; charset=utf-8", jsonRenderer.renderError(status, message));
        } else {
            send(exchange, status, "text/html; charset=utf-8", JsonPageRenderer.toUtf8(htmlRenderer.renderError(message)));
        }
    }

    private static void send(HttpExchange exchange, int status, String contentType, byte[] body) throws IOException {
        Headers headers = exchange.getResponseHeaders();
        headers.set("Content-Type", contentType);
        headers.set("X-Content-Type-Options", "nosniff");
        headers.set("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'; base-uri 'none'");
        exchange.sendResponseHeaders(status, body.length);
        exchange.getResponseBody().write(body);
    }

    private static List<String> decodePath(String rawPath, boolean api) throws ExplorerRequestException {
        String[] encodedSegments = rawPath.split("/", -1);
        List<String> segments = new ArrayList<>();
        for (int index = 1; index < encodedSegments.length; index++) {
            if (encodedSegments[index].isEmpty()) {
                if (index != encodedSegments.length - 1) {
                    throw new ExplorerRequestException(404, "Explorer route was not found.");
                }
                continue;
            }
            try {
                segments.add(URLDecoder.decode(encodedSegments[index].replace("+", "%2B"), StandardCharsets.UTF_8));
            } catch (IllegalArgumentException exception) {
                throw new ExplorerRequestException(400, "The URL contains an invalid path escape.");
            }
        }
        if (api) {
            if (segments.isEmpty() || !segments.getFirst().equals("api")) {
                throw new ExplorerRequestException(404, "Explorer route was not found.");
            }
            segments.removeFirst();
        }
        return List.copyOf(segments);
    }

    private static Map<String, String> parseQuery(String rawQuery) throws ExplorerRequestException {
        Map<String, String> query = new LinkedHashMap<>();
        if (rawQuery == null || rawQuery.isEmpty()) {
            return query;
        }
        for (String pair : rawQuery.split("&", -1)) {
            if (pair.isEmpty()) {
                throw new ExplorerRequestException(400, "The query string contains an empty parameter.");
            }
            int separator = pair.indexOf('=');
            String encodedName = separator < 0 ? pair : pair.substring(0, separator);
            String encodedValue = separator < 0 ? "" : pair.substring(separator + 1);
            try {
                String name = URLDecoder.decode(encodedName, StandardCharsets.UTF_8);
                String value = URLDecoder.decode(encodedValue, StandardCharsets.UTF_8);
                if (query.containsKey(name)) {
                    throw new ExplorerRequestException(400, "Query parameters must not be repeated.");
                }
                query.put(name, value);
            } catch (IllegalArgumentException exception) {
                throw new ExplorerRequestException(400, "The query string contains an invalid escape.");
            }
        }
        return query;
    }

    private static void validateQuery(List<String> path, Map<String, String> query) throws ExplorerRequestException {
        boolean playerDirectory = path.equals(List.of("players"));
        for (String name : query.keySet()) {
            if (!name.equals("page") && !name.equals("pageSize") && !(playerDirectory && name.equals("q"))) {
                throw new ExplorerRequestException(400, "Unsupported query parameter: " + name);
            }
        }
    }

    private static int parsePositiveInteger(String value, String name, int defaultValue)
            throws ExplorerRequestException {
        if (value == null) {
            return defaultValue;
        }
        try {
            int parsed = Integer.parseInt(value);
            if (parsed > 0) {
                return parsed;
            }
        } catch (NumberFormatException exception) {
            throw new ExplorerRequestException(400, name + " must be a positive integer.");
        }
        throw new ExplorerRequestException(400, name + " must be a positive integer.");
    }

    private static String paginationBaseUrl(String path, Map<String, String> query) {
        List<String> parameters = new ArrayList<>();
        if (query.containsKey("q")) {
            parameters.add("q=" + ObjectInspector.encodePathSegment(query.get("q")));
        }
        if (query.containsKey("pageSize")) {
            parameters.add("pageSize=" + query.get("pageSize"));
        }
        return path + (parameters.isEmpty() ? "" : "?" + String.join("&", parameters));
    }
}
