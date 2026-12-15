package com.angellight.leagueanalytics.http;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Renders a small allowlist of Data Dragon description markup without accepting source attributes. */
final class DataDragonDescriptionRenderer {
    private static final Pattern TAG = Pattern.compile("<\\s*(/?)\\s*([a-zA-Z][a-zA-Z0-9]*)\\b[^>]*>");

    private DataDragonDescriptionRenderer() {
    }

    static void render(StringBuilder html, String description) {
        Matcher matcher = TAG.matcher(description);
        int cursor = 0;
        while (matcher.find()) {
            appendText(html, description.substring(cursor, matcher.start()));
            String tagName = matcher.group(2).toLowerCase(Locale.ROOT);
            String tag = safeTag(tagName);
            if (tag == null) {
                HtmlComponents.text(html, matcher.group());
            } else if (tagName.equals("br")) {
                html.append("<br>");
            } else if (matcher.group(1).isEmpty()) {
                html.append('<').append(tag).append('>');
            } else {
                html.append("</").append(tag).append('>');
            }
            cursor = matcher.end();
        }
        appendText(html, description.substring(cursor));
    }

    static String plainText(String source) {
        String withoutTags = source.replaceAll("(?i)<br\\s*/?>", " ").replaceAll("<[^>]*>", " ");
        return decodeBasicEntities(withoutTags).replaceAll("\\s+", " ").trim();
    }

    private static void appendText(StringBuilder html, String source) {
        HtmlComponents.text(html, decodeBasicEntities(source));
    }

    private static String safeTag(String sourceName) {
        return switch (sourceName) {
            case "b", "strong" -> "strong";
            case "i", "em" -> "em";
            case "u" -> "u";
            case "p" -> "p";
            case "div" -> "div";
            case "span", "font" -> "span";
            case "br" -> "br";
            case "maintext", "stats", "rules", "passive", "active", "flavortext",
                    "ornnbonus", "keyword", "raritycommon", "rarityepic", "raritylegendary",
                    "raritymythic", "scalehealth", "scalemana", "scalearmor", "scalemr",
                    "scalead", "scaleap", "scaleas", "scalecrit", "scalecdr", "physicaldamage",
                    "magicdamage", "truedamage", "healing", "shield", "omnivamp", "lifesteal" -> "span";
            case "attention", "speed" -> "strong";
            default -> null;
        };
    }

    private static String decodeBasicEntities(String source) {
        return source.replace("&nbsp;", "\u00a0")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'");
    }
}
