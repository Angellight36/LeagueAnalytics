package com.angellight.leagueanalytics.http;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.angellight.leagueanalytics.model.DataDragonDataset;
import com.angellight.leagueanalytics.model.MatchDataset;

/** Renders the inspection tree as small server-generated HTML pages. */
final class HtmlPageRenderer {
    String render(
            ExplorerPage page,
            Map<String, Object> inspection,
            MatchDataset matchDataset,
            DataDragonDataset dataDragonDataset,
            InspectionContext context) {
        StringBuilder html = new StringBuilder(8_192);
        html.append("<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\">");
        html.append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">");
        html.append("<title>").append(escape(page.title())).append(" · LeagueAnalytics</title>");
        html.append("<style>").append(STYLES).append("</style></head><body><header>");
        html.append("<h1>LeagueAnalytics Object Explorer</h1><nav>");
        link(html, "/", "Dataset");
        link(html, "/players", "Players (" + matchDataset.players().size() + ")");
        link(html, "/matches", "Matches (" + matchDataset.matches().size() + ")");
        link(html, "/datadragon", "Data Dragon (" + dataDragonDataset.gameVersions().size() + " versions)");
        link(html, "/champions", "Champions");
        link(html, "/items", "Items");
        link(html, "/runes", "Runes");
        html.append("</nav></header><main><div class=\"page-heading\"><h2>")
                .append(escape(page.title())).append("</h2>");
        String jsonUrl = "/api" + context.pageBaseUrl();
        if (context.page() > 1) {
            jsonUrl += (jsonUrl.contains("?") ? "&" : "?") + "page=" + context.page();
        }
        html.append("<a class=\"json-link\" href=\"").append(escape(jsonUrl)).append("\">JSON view</a></div>");
        if (page.path().equals("/players")) {
            renderPlayerSearch(html, page.searchTerm());
        }
        renderNode(html, inspection, true);
        html.append("</main></body></html>");
        return html.toString();
    }

    String renderError(String message) {
        return "<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\"><title>Request error</title>"
                + "<style>body{font:16px system-ui;margin:2rem;max-width:60rem}a{color:#075cab}</style></head><body>"
                + "<h1>Request error</h1><p>" + escape(message) + "</p><p><a href=\"/\">Return to dataset</a></p></body></html>";
    }

    private static void renderPlayerSearch(StringBuilder html, Optional<String> searchTerm) {
        html.append("<form class=\"search\" action=\"/players\" method=\"get\">");
        html.append("<label for=\"q\">Search by Riot ID or PUUID</label>");
        html.append("<input id=\"q\" name=\"q\" type=\"search\" value=\"")
                .append(escape(searchTerm.orElse(""))).append("\" maxlength=\"200\">");
        html.append("<button type=\"submit\">Search</button></form>");
    }

    @SuppressWarnings("unchecked")
    private static void renderNode(StringBuilder html, Map<String, Object> node, boolean root) {
        String kind = (String) node.get("kind");
        html.append(root ? "<section class=\"root-node\">" : "<section class=\"node\">");
        html.append("<div class=\"node-heading\"><strong>").append(escape((String) node.get("name")))
                .append("</strong><code>").append(escape((String) node.get("type"))).append("</code></div>");
        html.append("<div class=\"node-value\">");
        switch (kind) {
            case "value" -> renderScalar(html, node.get("value"));
            case "null" -> html.append("<span class=\"empty\">null</span>");
            case "reference" -> renderReference(html, node);
            case "optional" -> renderOptional(html, node);
            case "collection", "array" -> renderCollection(html, node);
            case "map" -> renderMap(html, node);
            case "object", "record" -> renderMembers(html, (List<Map<String, Object>>) node.get("members"));
            case "entry" -> {
                html.append("<dl class=\"members\">");
                renderNamedChild(html, (Map<String, Object>) node.get("key"));
                renderNamedChild(html, (Map<String, Object>) node.get("value"));
                html.append("</dl>");
            }
            case "cycle", "truncated", "unsupported", "error" -> html.append("<span class=\"empty\">")
                    .append(escape(String.valueOf(node.get("value")))).append("</span>");
            default -> html.append("<span class=\"empty\">Value omitted.</span>");
        }
        html.append("</div></section>");
    }

    @SuppressWarnings("unchecked")
    private static void renderOptional(StringBuilder html, Map<String, Object> node) {
        if (!Boolean.TRUE.equals(node.get("present"))) {
            html.append("<span class=\"empty\">not present</span>");
            return;
        }
        Map<String, Object> value = (Map<String, Object>) node.get("value");
        html.append("<span class=\"present\">present</span>");
        renderNode(html, value, false);
    }

    @SuppressWarnings("unchecked")
    private static void renderCollection(StringBuilder html, Map<String, Object> node) {
        int size = (int) node.get("size");
        int page = (int) node.get("page");
        int pageSize = (int) node.get("pageSize");
        html.append("<p class=\"collection-summary\">Size: ").append(size)
                .append(" · page ").append(page).append(" · ").append(pageSize).append(" per page</p>");
        List<Map<String, Object>> items = (List<Map<String, Object>>) node.get("items");
        if (items.isEmpty()) {
            html.append("<span class=\"empty\">empty collection on this page</span>");
        } else {
            html.append("<div class=\"collection-items\">");
            for (Map<String, Object> item : items) {
                renderNode(html, item, false);
            }
            html.append("</div>");
        }
        renderPagination(html, node);
    }

    @SuppressWarnings("unchecked")
    private static void renderMap(StringBuilder html, Map<String, Object> node) {
        int size = (int) node.get("size");
        html.append("<p class=\"collection-summary\">Size: ").append(size).append(" entries</p>");
        List<Map<String, Object>> entries = (List<Map<String, Object>>) node.get("entries");
        if (entries.isEmpty()) {
            html.append("<span class=\"empty\">empty map on this page</span>");
        } else {
            html.append("<div class=\"collection-items\">");
            for (Map<String, Object> entry : entries) {
                renderNode(html, entry, false);
            }
            html.append("</div>");
        }
        renderPagination(html, node);
    }

    @SuppressWarnings("unchecked")
    private static void renderPagination(StringBuilder html, Map<String, Object> node) {
        Object previousUrl = node.get("previousUrl");
        Object nextUrl = node.get("nextUrl");
        if (previousUrl == null && nextUrl == null) {
            return;
        }
        html.append("<div class=\"pagination\">");
        if (previousUrl != null) {
            html.append("<a href=\"").append(escape((String) previousUrl)).append("\">Previous page</a>");
        }
        if (nextUrl != null) {
            html.append("<a href=\"").append(escape((String) nextUrl)).append("\">Next page</a>");
        }
        html.append("</div>");
    }

    private static void renderMembers(StringBuilder html, List<Map<String, Object>> members) {
        html.append("<dl class=\"members\">");
        for (Map<String, Object> member : members) {
            renderNamedChild(html, member);
        }
        html.append("</dl>");
    }

    private static void renderNamedChild(StringBuilder html, Map<String, Object> child) {
        html.append("<div class=\"member\"><dt><span>").append(escape((String) child.get("name")))
                .append("</span><small>").append(escape((String) child.get("type")))
                .append("</small></dt><dd>");
        renderContents(html, child);
        html.append("</dd></div>");
    }

    @SuppressWarnings("unchecked")
    private static void renderContents(StringBuilder html, Map<String, Object> node) {
        String kind = (String) node.get("kind");
        switch (kind) {
            case "value" -> renderScalar(html, node.get("value"));
            case "null" -> html.append("<span class=\"empty\">null</span>");
            case "reference" -> renderReference(html, node);
            case "optional" -> renderOptional(html, node);
            case "collection", "array" -> renderCollection(html, node);
            case "map" -> renderMap(html, node);
            case "object", "record" -> renderMembers(html, (List<Map<String, Object>>) node.get("members"));
            case "entry" -> {
                html.append("<dl class=\"members\">");
                renderNamedChild(html, (Map<String, Object>) node.get("key"));
                renderNamedChild(html, (Map<String, Object>) node.get("value"));
                html.append("</dl>");
            }
            case "cycle", "truncated", "unsupported", "error" -> html.append("<span class=\"empty\">")
                    .append(escape(String.valueOf(node.get("value")))).append("</span>");
            default -> html.append("<span class=\"empty\">Value omitted.</span>");
        }
    }

    private static void renderReference(StringBuilder html, Map<String, Object> node) {
        html.append("<a href=\"").append(escape((String) node.get("url"))).append("\">")
                .append(escape((String) node.get("id"))).append("</a>");
    }

    private static void renderScalar(StringBuilder html, Object value) {
        String rendered = String.valueOf(value);
        if (rendered.isEmpty()) {
            html.append("<code>\"\"</code> <span class=\"empty\">(empty string)</span>");
        } else {
            html.append("<code>").append(escape(rendered)).append("</code>");
        }
    }

    private static void link(StringBuilder html, String href, String text) {
        html.append("<a href=\"").append(escape(href)).append("\">").append(escape(text)).append("</a>");
    }

    static String escape(String value) {
        StringBuilder escaped = new StringBuilder(value.length());
        for (int index = 0; index < value.length(); index++) {
            switch (value.charAt(index)) {
                case '&' -> escaped.append("&amp;");
                case '<' -> escaped.append("&lt;");
                case '>' -> escaped.append("&gt;");
                case '"' -> escaped.append("&quot;");
                case '\'' -> escaped.append("&#39;");
                default -> escaped.append(value.charAt(index));
            }
        }
        return escaped.toString();
    }

    private static final String STYLES = """
            :root{color-scheme:light dark;font-family:system-ui,sans-serif}body{margin:0;background:#f5f7fa;color:#17202a}
            header{padding:1rem 2rem;background:#182230;color:white}header h1{font-size:1.35rem;margin:0 0 .7rem}
            nav{display:flex;gap:1rem;flex-wrap:wrap}nav a{color:#cde3ff}main{max-width:1100px;margin:1.5rem auto;padding:0 1rem}
            .page-heading{display:flex;align-items:center;justify-content:space-between;gap:1rem}.page-heading h2{margin:.4rem 0}
            .json-link,a{color:#075cab}.search{display:flex;align-items:center;gap:.6rem;flex-wrap:wrap;margin:1rem 0;padding:1rem;background:white;border-radius:.5rem}
            input,button{font:inherit;padding:.45rem .65rem}.node,.root-node{background:white;border:1px solid #d8dee8;border-radius:.5rem;margin:.65rem 0;padding:.8rem;overflow-wrap:anywhere}
            .node-heading{display:flex;gap:.8rem;align-items:baseline;margin-bottom:.5rem}.node-heading code,small{color:#667085;font-size:.82rem}
            .members{display:grid;grid-template-columns:minmax(11rem, .35fr) 1fr;gap:.45rem .8rem;margin:.4rem 0}
            .member{display:contents}.member dt{padding:.45rem 0;font-weight:600}.member dt small{display:block;font-weight:400}.member dd{margin:0;padding:.45rem 0;border-bottom:1px solid #edf0f4;min-width:0}
            .node-value{min-width:0}.collection-summary,.empty{color:#667085}.collection-items{padding-left:.5rem}.pagination{display:flex;gap:1rem;margin:.8rem 0}
            .present{color:#357a38;font-size:.85rem}.empty{font-style:italic}code{white-space:pre-wrap;overflow-wrap:anywhere}
            @media(max-width:650px){header{padding:1rem}.members{grid-template-columns:1fr;gap:0}.member dt{padding-bottom:0}.member dd{padding-top:.25rem}}
            """;
}
