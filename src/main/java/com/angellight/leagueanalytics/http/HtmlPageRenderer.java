package com.angellight.leagueanalytics.http;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.angellight.leagueanalytics.model.DataDragonDataset;
import com.angellight.leagueanalytics.model.MatchDataset;

/** Renders a shared HTML shell around dedicated domain views or the generic inspector fallback. */
final class HtmlPageRenderer {
    private final DomainPageRenderer domainRenderer = new DomainPageRenderer();

    String render(
            ExplorerPage page,
            Map<String, Object> inspection,
            MatchDataset matchDataset,
            DataDragonDataset dataDragonDataset,
            InspectionContext context) {
        boolean dedicated = domainRenderer.supports(page);
        String title = dedicated ? domainRenderer.title(page) : page.title();
        StringBuilder html = new StringBuilder(12_000);
        html.append("<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\">");
        html.append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">");
        html.append("<meta name=\"color-scheme\" content=\"light dark\">");
        html.append("<title>").append(escape(title)).append(" · LeagueAnalytics</title>");
        html.append("<style>").append(STYLES).append("</style></head><body><header class=\"app-header\">");
        html.append("<a class=\"brand\" href=\"/\"><span class=\"brand-mark\">LA</span>")
                .append("<span>LeagueAnalytics<small>Match data explorer</small></span></a><nav class=\"top-nav\">");
        link(html, "/", "Dataset");
        link(html, "/players", "Players · " + matchDataset.players().size());
        link(html, "/matches", "Matches · " + matchDataset.matches().size());
        link(html, "/datadragon", "Data Dragon · " + dataDragonDataset.gameVersions().size());
        link(html, "/champions", "Champions");
        link(html, "/items", "Items");
        link(html, "/runes", "Runes");
        html.append("</nav></header><main>");

        domainRenderer.renderBreadcrumbs(html, page);
        html.append("<div class=\"page-heading\"><div><p class=\"eyebrow\">League of Legends data</p><h1>")
                .append(escape(title)).append("</h1></div>");
        String jsonUrl = "/api" + context.pageBaseUrl();
        if (context.page() > 1) {
            jsonUrl += (jsonUrl.contains("?") ? "&" : "?") + "page=" + context.page();
        }
        html.append("<a class=\"button-link secondary-button\" href=\"")
                .append(escape(jsonUrl)).append("\">Raw JSON</a></div>");

        if (page.path().equals("/players")) {
            renderPlayerSearch(html, page.searchTerm());
        }
        if (!domainRenderer.render(html, page, inspection, matchDataset, dataDragonDataset, context)) {
            html.append("<section class=\"surface fallback-view\"><h2>Object inspector</h2>");
            renderNode(html, inspection, true);
            html.append("</section>");
        } else {
            html.append("<details class=\"debug-view\"><summary>Detailed object inspector</summary>")
                    .append("<p class=\"muted\">This view exposes the raw fields and collection shapes used by the JSON API.</p>");
            renderNode(html, inspection, true);
            html.append("</details>");
        }
        html.append("</main></body></html>");
        return html.toString();
    }

    String renderError(String message) {
        return "<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\"><meta name=\"color-scheme\" content=\"light dark\">"
                + "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\"><title>Request error</title>"
                + "<style>body{font:16px system-ui;margin:2rem;max-width:60rem}a{color:#2d72c7}</style></head><body>"
                + "<h1>Request error</h1><p>" + escape(message) + "</p><p><a href=\"/\">Return to dataset</a></p></body></html>";
    }

    private static void renderPlayerSearch(StringBuilder html, Optional<String> searchTerm) {
        html.append("<form class=\"search surface\" action=\"/players\" method=\"get\">");
        html.append("<label for=\"q\">Search players</label><div><input id=\"q\" name=\"q\" type=\"search\"")
                .append(" placeholder=\"Riot ID or PUUID\" value=\"")
                .append(escape(searchTerm.orElse(""))).append("\" maxlength=\"200\">");
        html.append("<button class=\"button-link\" type=\"submit\">Search</button></div></form>");
    }

    @SuppressWarnings("unchecked")
    private static void renderNode(StringBuilder html, Map<String, Object> node, boolean root) {
        String kind = (String) node.get("kind");
        html.append(root ? "<section class=\"root-node\">" : "<section class=\"node\">");
        html.append("<div class=\"node-heading\"><strong>")
                .append(escape(HtmlComponents.humanize((String) node.get("name"))))
                .append("</strong><code class=\"type-hint\">").append(escape((String) node.get("type")))
                .append("</code></div><div class=\"node-value\">");
        switch (kind) {
            case "value" -> renderScalar(html, node.get("value"));
            case "null" -> html.append("<span class=\"muted\">Not recorded</span>");
            case "reference" -> renderReference(html, node);
            case "optional" -> renderOptional(html, node);
            case "collection", "array" -> renderCollection(html, node);
            case "map" -> renderMap(html, node);
            case "object", "record" -> renderMembers(html, (List<Map<String, Object>>) node.get("members"));
            case "entry" -> {
                html.append("<div class=\"field-grid\">");
                renderNamedChild(html, (Map<String, Object>) node.get("key"));
                renderNamedChild(html, (Map<String, Object>) node.get("value"));
                html.append("</div>");
            }
            case "cycle", "truncated", "unsupported", "error" -> html.append("<span class=\"muted\">")
                    .append(escape(String.valueOf(node.get("value")))).append("</span>");
            default -> html.append("<span class=\"muted\">Value omitted.</span>");
        }
        html.append("</div></section>");
    }

    @SuppressWarnings("unchecked")
    private static void renderOptional(StringBuilder html, Map<String, Object> node) {
        if (!Boolean.TRUE.equals(node.get("present"))) {
            html.append("<span class=\"muted\">Not recorded</span>");
            return;
        }
        renderNode(html, (Map<String, Object>) node.get("value"), false);
    }

    @SuppressWarnings("unchecked")
    private static void renderCollection(StringBuilder html, Map<String, Object> node) {
        int size = (int) node.get("size");
        int page = (int) node.get("page");
        int pageSize = (int) node.get("pageSize");
        html.append("<p class=\"collection-summary\">").append(size).append(" entries");
        if (size > pageSize || page > 1) {
            html.append(" · page ").append(page);
        }
        html.append("</p>");
        List<Map<String, Object>> items = (List<Map<String, Object>>) node.get("items");
        if (items.isEmpty()) {
            html.append("<p class=\"empty-state\">No entries on this page.</p>");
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
        html.append("<p class=\"collection-summary\">").append(size).append(" entries</p>");
        List<Map<String, Object>> entries = (List<Map<String, Object>>) node.get("entries");
        if (entries.isEmpty()) {
            html.append("<p class=\"empty-state\">No entries.</p>");
            return;
        }
        html.append("<div class=\"table-wrap\"><table><thead><tr><th>Key</th><th>Value</th></tr></thead><tbody>");
        for (Map<String, Object> entry : entries) {
            html.append("<tr><td>");
            renderContents(html, (Map<String, Object>) entry.get("key"));
            html.append("</td><td>");
            renderContents(html, (Map<String, Object>) entry.get("value"));
            html.append("</td></tr>");
        }
        html.append("</tbody></table></div>");
        renderPagination(html, node);
    }

    @SuppressWarnings("unchecked")
    private static void renderPagination(StringBuilder html, Map<String, Object> node) {
        Object previousUrl = node.get("previousUrl");
        Object nextUrl = node.get("nextUrl");
        if (previousUrl == null && nextUrl == null) {
            return;
        }
        html.append("<nav class=\"pagination\" aria-label=\"Inspector pages\">");
        if (previousUrl instanceof String url) {
            link(html, url, "← Previous");
        } else {
            html.append("<span></span>");
        }
        if (nextUrl instanceof String url) {
            link(html, url, "Next →");
        }
        html.append("</nav>");
    }

    @SuppressWarnings("unchecked")
    private static void renderMembers(StringBuilder html, List<Map<String, Object>> members) {
        html.append("<dl class=\"members\">");
        for (Map<String, Object> member : members) {
            renderNamedChild(html, member);
        }
        html.append("</dl>");
    }

    @SuppressWarnings("unchecked")
    private static void renderNamedChild(StringBuilder html, Map<String, Object> child) {
        html.append("<div class=\"member\"><dt><span>")
                .append(escape(HtmlComponents.humanize((String) child.get("name"))))
                .append("</span><small class=\"type-hint\">").append(escape((String) child.get("type")))
                .append("</small></dt><dd>");
        renderContents(html, child);
        html.append("</dd></div>");
    }

    @SuppressWarnings("unchecked")
    private static void renderContents(StringBuilder html, Map<String, Object> node) {
        String kind = (String) node.get("kind");
        switch (kind) {
            case "value" -> renderScalar(html, node.get("value"));
            case "null" -> html.append("<span class=\"muted\">Not recorded</span>");
            case "reference" -> renderReference(html, node);
            case "optional" -> renderOptional(html, node);
            case "collection", "array" -> renderCollection(html, node);
            case "map" -> renderMap(html, node);
            case "object", "record" -> renderMembers(html, (List<Map<String, Object>>) node.get("members"));
            case "entry" -> {
                html.append("<div class=\"field-grid\">");
                renderNamedChild(html, (Map<String, Object>) node.get("key"));
                renderNamedChild(html, (Map<String, Object>) node.get("value"));
                html.append("</div>");
            }
            case "cycle", "truncated", "unsupported", "error" -> html.append("<span class=\"muted\">")
                    .append(escape(String.valueOf(node.get("value")))).append("</span>");
            default -> html.append("<span class=\"muted\">Value omitted.</span>");
        }
    }

    private static void renderReference(StringBuilder html, Map<String, Object> node) {
        link(html, (String) node.get("url"), String.valueOf(node.get("id")));
    }

    private static void renderScalar(StringBuilder html, Object value) {
        String rendered = String.valueOf(value);
        if (rendered.isEmpty()) {
            html.append("<span class=\"muted\">Empty string</span>");
        } else {
            html.append("<span class=\"scalar\">").append(escape(rendered)).append("</span>");
        }
    }

    private static void link(StringBuilder html, String href, String text) {
        html.append("<a href=\"").append(escape(href)).append("\">").append(escape(text)).append("</a>");
    }

    static String escape(String value) {
        return HtmlComponents.escape(value);
    }

    private static final String STYLES = """
            :root{color-scheme:light dark;--bg:#f4f6fb;--surface:#fff;--surface-2:#f8faff;--text:#182230;
              --muted:#68778c;--line:#dce3ed;--accent:#245fc5;--accent-soft:#e8f0ff;--header:#132238;
              --shadow:0 8px 28px rgba(25,45,75,.07);font-family:Inter,ui-sans-serif,system-ui,-apple-system,"Segoe UI",sans-serif}
            @media(prefers-color-scheme:dark){:root{--bg:#101720;--surface:#182330;--surface-2:#202d3c;--text:#e7edf5;
              --muted:#a5b2c3;--line:#334153;--accent:#93baff;--accent-soft:#243957;--header:#0b121a;--shadow:0 8px 28px rgba(0,0,0,.18)}}
            *{box-sizing:border-box}body{margin:0;background:var(--bg);color:var(--text);line-height:1.5}
            a{color:var(--accent);text-decoration:none}a:hover{text-decoration:underline}a:focus-visible,button:focus-visible,input:focus-visible,summary:focus-visible{outline:3px solid var(--accent);outline-offset:2px}
            .app-header{background:var(--header);color:#f6f8fb;display:flex;align-items:center;justify-content:space-between;gap:2rem;padding:.85rem clamp(1rem,4vw,3.5rem);box-shadow:var(--shadow)}
            .brand{display:flex;align-items:center;gap:.7rem;color:#fff;font-weight:750;letter-spacing:.01em;white-space:nowrap}.brand:hover{text-decoration:none}
            .brand small{display:block;color:#b4c4d8;font-size:.72rem;font-weight:450}.brand-mark{display:grid;place-items:center;width:2.35rem;height:2.35rem;border-radius:.7rem;background:#315b91;color:#fff;font-size:.85rem}
            .top-nav{display:flex;gap:.35rem;flex-wrap:wrap;justify-content:flex-end}.top-nav a{padding:.48rem .65rem;color:#d5e1ef;border-radius:.5rem;font-size:.9rem}.top-nav a:hover{background:#ffffff16;color:#fff;text-decoration:none}
            main{width:min(1240px,100%);margin:0 auto;padding:1.25rem clamp(.8rem,3vw,2rem) 4rem}.breadcrumbs{display:flex;gap:.55rem;align-items:center;flex-wrap:wrap;margin:.25rem 0 1rem;color:var(--muted);font-size:.87rem}.crumb-separator{opacity:.55}
            .page-heading{display:flex;justify-content:space-between;align-items:end;gap:1rem;margin:0 0 1rem}.page-heading h1{font-size:clamp(1.6rem,3vw,2.3rem);line-height:1.15;letter-spacing:-.025em;margin:.1rem 0}.eyebrow{text-transform:uppercase;letter-spacing:.1em;font-size:.72rem;font-weight:700;color:var(--muted);margin:0 0 .2rem}
            .surface,.root-node{background:var(--surface);border:1px solid var(--line);border-radius:.9rem;padding:1.1rem 1.2rem;margin:1rem 0;box-shadow:var(--shadow)}
            .surface h3{font-size:1.08rem;margin:0 0 .85rem}.surface h4{margin:.4rem 0 .65rem}.lead{font-size:1.05rem;color:var(--muted);margin:.3rem 0 1.1rem}.muted,.secondary{color:var(--muted)}
            .welcome{padding:1.6rem clamp(1rem,4vw,2.5rem);border-radius:1rem;background:linear-gradient(120deg,var(--accent-soft),var(--surface));border:1px solid var(--line);margin:.6rem 0 1.1rem}.welcome p:last-child{font-size:1.1rem;max-width:50rem;margin:.45rem 0;color:var(--muted)}
            .metric-grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(150px,1fr));gap:.8rem;margin:1rem 0}.metric-grid.compact{grid-template-columns:repeat(auto-fit,minmax(135px,1fr))}
            .metric-card{background:var(--surface);border:1px solid var(--line);border-radius:.8rem;padding:.9rem 1rem;box-shadow:var(--shadow);min-width:0}.metric-label{display:block;color:var(--muted);font-size:.82rem}.metric-value{display:block;font-size:1.55rem;margin-top:.2rem;overflow-wrap:anywhere}.metric-value a{color:var(--text)}
            .link-grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(210px,1fr));gap:.75rem}.browse-card{display:flex;flex-direction:column;gap:.3rem;padding:1rem;border-radius:.7rem;border:1px solid var(--line);background:var(--surface-2);color:var(--text)}.browse-card span{font-size:.88rem;color:var(--muted)}.browse-card:hover{border-color:var(--accent);text-decoration:none}
            .button-link,button{display:inline-flex;align-items:center;justify-content:center;border:0;border-radius:.55rem;background:var(--accent);color:#fff;padding:.58rem .85rem;font:inherit;font-weight:650;cursor:pointer}.button-link:hover,button:hover{filter:brightness(1.08);text-decoration:none}.secondary-button{background:var(--surface);border:1px solid var(--line);color:var(--text)}
            .search{display:flex;justify-content:space-between;align-items:center;gap:1rem}.search label{font-weight:650}.search>div{display:flex;gap:.5rem;flex:1;max-width:34rem}.search input{width:100%;min-width:0;border:1px solid var(--line);border-radius:.5rem;padding:.58rem .7rem;background:var(--surface-2);color:var(--text);font:inherit}
            .detail-grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(min(100%,220px),1fr));gap:.55rem .8rem;margin:.4rem 0}.field{padding:.62rem .7rem;border-radius:.55rem;background:var(--surface-2);min-width:0}.field dt{font-size:.77rem;color:var(--muted);margin-bottom:.12rem}.field dd{margin:0;font-weight:560;overflow-wrap:anywhere}.compact-grid{grid-template-columns:repeat(auto-fit,minmax(150px,1fr))}
            .table-wrap{width:100%;overflow:auto;border:1px solid var(--line);border-radius:.65rem}table{border-collapse:collapse;width:100%;min-width:580px;background:var(--surface)}th,td{text-align:left;vertical-align:top;padding:.68rem .75rem;border-bottom:1px solid var(--line)}th{font-size:.76rem;text-transform:uppercase;letter-spacing:.06em;color:var(--muted);background:var(--surface-2);position:sticky;top:0}tbody tr:last-child td{border-bottom:0}tbody tr:hover{background:var(--surface-2)}
            .pagination{display:flex;justify-content:space-between;gap:1rem;margin:1rem 0}.pagination a{padding:.45rem .7rem;border:1px solid var(--line);background:var(--surface);border-radius:.5rem}
            .badge,.chip-list>*{display:inline-flex;align-items:center;background:var(--accent-soft);color:var(--text);padding:.24rem .55rem;border-radius:99px;font-size:.8rem;margin:.15rem}.empty-state{color:var(--muted);margin:.5rem 0}.description{line-height:1.75;max-width:75ch}.description p{margin:.3rem 0}.description strong{color:var(--text)}
            .relation-list{padding-left:1.5rem}.relation-list li{padding:.22rem 0}.unresolved{color:var(--muted)}.inventory-grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(150px,1fr));gap:.55rem}.inventory-slot{display:flex;flex-direction:column;gap:.25rem;padding:.65rem;border:1px solid var(--line);border-radius:.55rem;background:var(--surface-2);overflow-wrap:anywhere}.slot-label{font-size:.72rem;text-transform:uppercase;letter-spacing:.07em;color:var(--muted)}.item-chips{display:flex;gap:.25rem;flex-wrap:wrap}.participant-link{display:flex;flex-direction:column}.participant-name{font-weight:650}.secondary{font-size:.82rem}
            .identity-row,.hero{display:flex;align-items:center;justify-content:space-between;gap:1rem}.identity-row h3{margin:.1rem 0}.hero{padding:1.1rem 1.3rem;background:var(--accent-soft);border:1px solid var(--line);border-radius:.85rem;margin:.8rem 0}.hero-actions{display:flex;gap:.5rem;align-items:center}.rune-grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(210px,1fr));gap:.8rem}.rune-style{border:1px solid var(--line);border-radius:.65rem;padding:.8rem;background:var(--surface-2)}.rune-style ul{padding-left:1.25rem;margin:.3rem 0}.rune-style li{margin:.35rem 0}.chip-list{display:flex;flex-wrap:wrap;gap:.2rem}
            .detail-toggle,.debug-view{margin:1rem 0;border:1px solid var(--line);border-radius:.8rem;background:var(--surface);padding:.9rem 1rem}.detail-toggle summary,.debug-view summary{cursor:pointer;font-weight:650}.detail-toggle[open]>summary,.debug-view[open]>summary{margin-bottom:.8rem}.inline-detail{margin-top:.35rem}.field-grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(230px,1fr));gap:.7rem}.inline-detail .detail-grid{max-height:18rem;overflow:auto}
            .fallback-view{overflow:hidden}.root-node,.node{background:var(--surface-2);border:1px solid var(--line);border-radius:.55rem;margin:.6rem 0;padding:.75rem;overflow-wrap:anywhere}.node-heading{display:flex;align-items:baseline;gap:.6rem;margin-bottom:.45rem}.node-heading code,.type-hint{display:none}.debug-view .type-hint,.fallback-view .type-hint{display:inline;color:var(--muted);font-size:.75rem;font-weight:400}.members{display:grid;grid-template-columns:minmax(11rem,.35fr) 1fr;gap:.4rem .8rem;margin:.3rem 0}.member{display:contents}.member dt{padding:.48rem 0;font-weight:620}.member dt small{display:block;font-weight:400}.member dd{margin:0;padding:.48rem 0;border-bottom:1px solid var(--line);min-width:0}.node-value{min-width:0}.collection-summary{color:var(--muted);font-size:.84rem}.collection-items{padding-left:.5rem}.scalar{overflow-wrap:anywhere}.root-node .type-hint,.node .type-hint{white-space:normal}.debug-view{margin-top:1.5rem}.debug-view>.root-node{box-shadow:none}.debug-view .members{grid-template-columns:minmax(9rem,.3fr) 1fr}
            @media(max-width:720px){.app-header{align-items:flex-start;flex-direction:column;gap:.6rem}.top-nav{justify-content:flex-start}.page-heading{align-items:flex-start;flex-direction:column}.search{align-items:flex-start;flex-direction:column}.search>div{max-width:none;width:100%}.members{grid-template-columns:1fr;gap:0}.member dt{padding-bottom:0}.member dd{padding-top:.25rem}.identity-row,.hero{align-items:flex-start;flex-direction:column}.metric-grid{grid-template-columns:repeat(2,minmax(0,1fr))}}
            @media(max-width:390px){.metric-grid,.metric-grid.compact{grid-template-columns:1fr}.secondary-button{width:100%}}
            """;
}
