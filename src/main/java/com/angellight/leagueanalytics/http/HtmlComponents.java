package com.angellight.leagueanalytics.http;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;

import com.angellight.leagueanalytics.model.ChampionDefinition;
import com.angellight.leagueanalytics.model.Match;
import com.angellight.leagueanalytics.model.Participant;
import com.angellight.leagueanalytics.model.Player;

/** Shared safe HTML fragments and readable labels for domain pages. */
final class HtmlComponents {
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter
            .ofPattern("MMM d, yyyy · HH:mm 'UTC'", Locale.ROOT)
            .withZone(ZoneOffset.UTC);

    private HtmlComponents() {
    }

    static void sectionStart(StringBuilder html, String title) {
        html.append("<section class=\"surface\"><h3>");
        text(html, title);
        html.append("</h3>");
    }

    static void sectionEnd(StringBuilder html) {
        html.append("</section>");
    }

    static void field(StringBuilder html, String label, String value) {
        html.append("<div class=\"field\"><dt>");
        text(html, label);
        html.append("</dt><dd>");
        text(html, value);
        html.append("</dd></div>");
    }

    static void linkedField(StringBuilder html, String label, String href, String value) {
        html.append("<div class=\"field\"><dt>");
        text(html, label);
        html.append("</dt><dd>");
        link(html, href, value);
        html.append("</dd></div>");
    }

    static void link(StringBuilder html, String href, String label) {
        html.append("<a href=\"");
        attribute(html, href);
        html.append("\">");
        text(html, label);
        html.append("</a>");
    }

    static void badge(StringBuilder html, String value) {
        html.append("<span class=\"badge\">");
        text(html, value);
        html.append("</span>");
    }

    static void code(StringBuilder html, String value) {
        html.append("<code>");
        text(html, value);
        html.append("</code>");
    }

    static void text(StringBuilder html, String value) {
        html.append(escape(value));
    }

    static void attribute(StringBuilder html, String value) {
        html.append(escape(value));
    }

    static String playerLabel(Player player) {
        if (!player.isPersistent()) {
            return "BOT participant #" + player.localParticipantId().orElseThrow();
        }
        Optional<String> name = player.latestGameName();
        Optional<String> tagline = player.latestTagline();
        if (name.filter(value -> !value.isBlank()).isPresent()) {
            String displayName = name.orElseThrow();
            return tagline.filter(value -> !value.isBlank())
                    .map(value -> displayName + "#" + value).orElse(displayName);
        }
        return "Player · " + abbreviate(player.puuid());
    }

    static String participantPlayerLabel(Participant participant) {
        if (!participant.player().isPersistent()) {
            return "BOT participant #" + participant.participantId();
        }
        if (participant.gameName().filter(value -> !value.isBlank()).isPresent()) {
            String name = participant.gameName().orElseThrow();
            String tagline = participant.tagline().filter(value -> !value.isBlank()).orElse("");
            return tagline.isEmpty() ? name : name + "#" + tagline;
        }
        return playerLabel(participant.player());
    }

    static String championLabel(Participant participant) {
        Optional<ChampionDefinition> definition = participant.championDefinition();
        if (definition.isPresent() && definition.orElseThrow().displayName().isPresent()) {
            return definition.orElseThrow().displayName().orElseThrow();
        }
        if (!participant.championName().isBlank()) {
            return participant.championName();
        }
        return "Champion #" + participant.championId();
    }

    static String participantLabel(Participant participant) {
        return participantPlayerLabel(participant) + " — " + championLabel(participant);
    }

    static String playerUrl(Player player) {
        if (player.isPersistent()) {
            return "/players/" + ObjectInspector.encodePathSegment(player.puuid());
        }
        return "/bot-identities/" + ObjectInspector.encodePathSegment(player.localMatchId().orElseThrow())
                + "/" + player.localParticipantId().orElseThrow();
    }

    static String participantUrl(Participant participant) {
        return "/matches/" + ObjectInspector.encodePathSegment(participant.match().matchId())
                + "/participants/" + participant.participantId();
    }

    static String matchUrl(Match match) {
        return "/matches/" + ObjectInspector.encodePathSegment(match.matchId());
    }

    static String date(Optional<Instant> instant) {
        return instant.map(DATE_FORMAT::format).orElse("Date not recorded");
    }

    static String matchDate(Match match) {
        return date(match.gameStartTimestamp().or(() -> match.gameCreationTimestamp())
                .or(() -> match.gameEndTimestamp()));
    }

    static String matchLabel(Match match) {
        return match.gameMode().isBlank() ? match.matchId() : match.gameMode() + " · " + match.matchId();
    }

    static String optionalText(Optional<String> value) {
        if (value.isEmpty()) {
            return "Not recorded";
        }
        String text = value.orElseThrow();
        if (text.isEmpty()) {
            return "Empty string";
        }
        return text.isBlank() ? "Whitespace only" : text;
    }

    static String optionalList(Optional<? extends Collection<?>> value) {
        if (value.isEmpty()) {
            return "Not recorded";
        }
        Collection<?> entries = value.orElseThrow();
        if (entries.isEmpty()) {
            return "No entries";
        }
        return entries.stream().map(String::valueOf).collect(Collectors.joining(", "));
    }

    static String duration(Duration duration) {
        long seconds = duration.getSeconds();
        if (seconds >= 3600) {
            return seconds / 3600 + "h " + (seconds % 3600) / 60 + "m";
        }
        if (seconds >= 60) {
            return seconds / 60 + "m " + seconds % 60 + "s";
        }
        return seconds + "s";
    }

    static String integer(long value) {
        return NumberFormat.getIntegerInstance(Locale.ROOT).format(value);
    }

    static String decimal(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    static String result(Participant participant) {
        if (participant.placement().isPresent()) {
            return "Placement " + participant.placement().getAsInt();
        }
        if (participant.win().isPresent()) {
            return participant.win().orElseThrow() ? "Win" : "Loss";
        }
        return "No result recorded";
    }

    static String humanize(String value) {
        if (value == null || value.isEmpty()) {
            return "Details";
        }
        String readable = value.replaceAll("([a-z0-9])([A-Z])", "$1 $2")
                .replace('_', ' ')
                .replaceAll("([A-Z])([A-Z][a-z])", "$1 $2");
        readable = readable.toLowerCase(Locale.ROOT);
        StringBuilder result = new StringBuilder(readable.length());
        boolean uppercase = true;
        for (int index = 0; index < readable.length(); index++) {
            char character = readable.charAt(index);
            result.append(uppercase ? Character.toUpperCase(character) : character);
            uppercase = Character.isWhitespace(character);
        }
        return result.toString();
    }

    static String abbreviate(String value) {
        if (value.length() <= 18) {
            return value;
        }
        return value.substring(0, 8) + "…" + value.substring(value.length() - 6);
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
}
