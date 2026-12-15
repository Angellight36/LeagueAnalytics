package com.angellight.leagueanalytics.http;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import com.angellight.leagueanalytics.model.Champion;
import com.angellight.leagueanalytics.model.ChampionDefinition;
import com.angellight.leagueanalytics.model.DataDragonDataset;
import com.angellight.leagueanalytics.model.GameVersion;
import com.angellight.leagueanalytics.model.Item;
import com.angellight.leagueanalytics.model.ItemDefinition;
import com.angellight.leagueanalytics.model.Match;
import com.angellight.leagueanalytics.model.MatchDataset;
import com.angellight.leagueanalytics.model.MatchTimeline;
import com.angellight.leagueanalytics.model.Participant;
import com.angellight.leagueanalytics.model.Player;
import com.angellight.leagueanalytics.model.Rune;
import com.angellight.leagueanalytics.model.RuneDefinition;
import com.angellight.leagueanalytics.model.TimelineEvent;
import com.angellight.leagueanalytics.model.TimelineFrame;
import com.angellight.leagueanalytics.model.TimelineParticipantFrame;

/** Renders known domain objects as purpose-built HTML while leaving JSON inspection unchanged. */
final class DomainPageRenderer {
    boolean supports(ExplorerPage page) {
        Object value = page.value();
        return value instanceof ExplorerController.DatasetOverview
                || value instanceof DataDragonDataset
                || value instanceof GameVersion
                || value instanceof Player
                || value instanceof Match
                || value instanceof Participant
                || value instanceof MatchTimeline
                || value instanceof TimelineFrame
                || value instanceof Champion
                || value instanceof ChampionDefinition
                || value instanceof Item
                || value instanceof ItemDefinition
                || value instanceof Rune
                || value instanceof RuneDefinition
                || value instanceof Collection<?> && isDirectory(page.path());
    }

    String title(ExplorerPage page) {
        Object value = page.value();
        if (value instanceof ExplorerController.DatasetOverview) {
            return "LeagueAnalytics data browser";
        }
        if (value instanceof DataDragonDataset) {
            return "Data Dragon";
        }
        if (value instanceof GameVersion version) {
            return "Game version " + version.versionNumber();
        }
        if (value instanceof Player player) {
            return HtmlComponents.playerLabel(player);
        }
        if (value instanceof Match match) {
            return HtmlComponents.matchLabel(match);
        }
        if (value instanceof Participant participant) {
            return HtmlComponents.participantLabel(participant);
        }
        if (value instanceof MatchTimeline timeline) {
            return "Timeline · " + HtmlComponents.matchLabel(timeline.match());
        }
        if (value instanceof TimelineFrame frame) {
            return "Timeline frame · " + HtmlComponents.duration(java.time.Duration.ofMillis(frame.timestampMillis()));
        }
        if (value instanceof Champion champion) {
            return championName(champion, null) + " · Champion";
        }
        if (value instanceof ChampionDefinition definition) {
            return definition.displayName().orElse("Champion #" + definition.id())
                    + " · " + definition.gameVersion().versionNumber();
        }
        if (value instanceof Item item) {
            return itemName(item, null) + " · Item";
        }
        if (value instanceof ItemDefinition definition) {
            return itemDefinitionDisplayName(definition)
                    + " · " + definition.gameVersion().versionNumber();
        }
        if (value instanceof Rune rune) {
            return runeName(rune, null) + " · Rune";
        }
        if (value instanceof RuneDefinition definition) {
            return definition.name().orElse("Rune #" + definition.id())
                    + " · " + definition.gameVersion().versionNumber();
        }
        if (page.path().equals("/players")) {
            return "Players";
        }
        if (page.path().equals("/matches")) {
            return "Matches";
        }
        if (page.path().equals("/champions")) {
            return "Champions";
        }
        if (page.path().equals("/items")) {
            return "Items";
        }
        if (page.path().equals("/runes")) {
            return "Runes";
        }
        if (page.path().equals("/datadragon/versions")) {
            return "Game versions";
        }
        return page.title();
    }

    void renderBreadcrumbs(StringBuilder html, ExplorerPage page) {
        List<Breadcrumb> breadcrumbs = new ArrayList<>();
        breadcrumbs.add(new Breadcrumb("Dataset", "/"));
        Object value = page.value();
        if (value instanceof Player player && !player.isPersistent()) {
            Match match = player.participants().iterator().next().match();
            breadcrumbs.add(new Breadcrumb("Matches", "/matches"));
            breadcrumbs.add(new Breadcrumb(match.matchId(), HtmlComponents.matchUrl(match)));
            breadcrumbs.add(new Breadcrumb(title(page), null));
        } else if (value instanceof Participant participant) {
            breadcrumbs.add(new Breadcrumb("Matches", "/matches"));
            breadcrumbs.add(new Breadcrumb(participant.match().matchId(),
                    HtmlComponents.matchUrl(participant.match())));
            breadcrumbs.add(new Breadcrumb(title(page), null));
        } else if (value instanceof Match match) {
            breadcrumbs.add(new Breadcrumb("Matches", "/matches"));
            breadcrumbs.add(new Breadcrumb(match.matchId(), null));
        } else if (value instanceof MatchTimeline timeline) {
            breadcrumbs.add(new Breadcrumb("Matches", "/matches"));
            breadcrumbs.add(new Breadcrumb(timeline.match().matchId(), HtmlComponents.matchUrl(timeline.match())));
            breadcrumbs.add(new Breadcrumb("Timeline", null));
        } else if (value instanceof TimelineFrame frame) {
            Match match = frame.timeline().match();
            breadcrumbs.add(new Breadcrumb("Matches", "/matches"));
            breadcrumbs.add(new Breadcrumb(match.matchId(), HtmlComponents.matchUrl(match)));
            breadcrumbs.add(new Breadcrumb("Timeline", HtmlComponents.matchUrl(match) + "/timeline"));
            breadcrumbs.add(new Breadcrumb(title(page), null));
        } else if (value instanceof Player player) {
            breadcrumbs.add(new Breadcrumb("Players", "/players"));
            breadcrumbs.add(new Breadcrumb(title(page), null));
        } else if (value instanceof Champion champion) {
            breadcrumbs.add(new Breadcrumb("Champions", "/champions"));
            breadcrumbs.add(new Breadcrumb(title(page), null));
        } else if (value instanceof ChampionDefinition definition) {
            breadcrumbs.add(new Breadcrumb("Champions", "/champions"));
            breadcrumbs.add(new Breadcrumb(championName(definition.champion(), definition.gameVersion()),
                    "/champions/" + definition.id()));
            breadcrumbs.add(new Breadcrumb(title(page), null));
        } else if (value instanceof Item item) {
            breadcrumbs.add(new Breadcrumb("Items", "/items"));
            breadcrumbs.add(new Breadcrumb(title(page), null));
        } else if (value instanceof ItemDefinition definition) {
            breadcrumbs.add(new Breadcrumb("Items", "/items"));
            breadcrumbs.add(new Breadcrumb(itemName(definition.item(), definition.gameVersion()),
                    "/items/" + definition.id()));
            breadcrumbs.add(new Breadcrumb(title(page), null));
        } else if (value instanceof Rune rune) {
            breadcrumbs.add(new Breadcrumb("Runes", "/runes"));
            breadcrumbs.add(new Breadcrumb(title(page), null));
        } else if (value instanceof RuneDefinition definition) {
            breadcrumbs.add(new Breadcrumb("Runes", "/runes"));
            breadcrumbs.add(new Breadcrumb(runeName(definition.rune(), definition.gameVersion()),
                    "/runes/" + definition.id()));
            breadcrumbs.add(new Breadcrumb(title(page), null));
        } else if (value instanceof DataDragonDataset) {
            breadcrumbs.add(new Breadcrumb("Data Dragon", null));
        } else if (value instanceof GameVersion version) {
            breadcrumbs.add(new Breadcrumb("Data Dragon", "/datadragon"));
            breadcrumbs.add(new Breadcrumb("Game versions", "/datadragon/versions"));
            breadcrumbs.add(new Breadcrumb(version.versionNumber(), null));
        } else if (isDirectory(page.path())) {
            breadcrumbs.add(new Breadcrumb(title(page), null));
        }

        html.append("<nav class=\"breadcrumbs\" aria-label=\"Breadcrumb\">");
        for (int index = 0; index < breadcrumbs.size(); index++) {
            if (index > 0) {
                html.append("<span class=\"crumb-separator\" aria-hidden=\"true\">/</span>");
            }
            Breadcrumb breadcrumb = breadcrumbs.get(index);
            if (breadcrumb.url() == null) {
                HtmlComponents.text(html, breadcrumb.label());
            } else {
                HtmlComponents.link(html, breadcrumb.url(), breadcrumb.label());
            }
        }
        html.append("</nav>");
    }

    boolean render(
            StringBuilder html,
            ExplorerPage page,
            Map<String, Object> inspection,
            MatchDataset matchDataset,
            DataDragonDataset dataDragonDataset,
            InspectionContext context) {
        Object value = page.value();
        if (value instanceof ExplorerController.DatasetOverview overview) {
            renderOverview(html, overview);
        } else if (value instanceof DataDragonDataset dataset) {
            renderDataDragon(html, dataset);
        } else if (value instanceof GameVersion version) {
            renderVersion(html, version, inspection, context);
        } else if (value instanceof Player player) {
            renderPlayer(html, player, inspection, context, dataDragonDataset);
        } else if (value instanceof Match match) {
            renderMatch(html, match, dataDragonDataset);
        } else if (value instanceof Participant participant) {
            renderParticipant(html, participant, dataDragonDataset);
        } else if (value instanceof MatchTimeline timeline) {
            renderTimeline(html, timeline, inspection, context);
        } else if (value instanceof TimelineFrame frame) {
            renderFrame(html, frame, dataDragonDataset);
        } else if (value instanceof Champion champion) {
            renderChampion(html, champion, dataDragonDataset);
        } else if (value instanceof ChampionDefinition definition) {
            renderChampionDefinition(html, definition);
        } else if (value instanceof Item item) {
            renderItem(html, item, dataDragonDataset);
        } else if (value instanceof ItemDefinition definition) {
            renderItemDefinition(html, definition);
        } else if (value instanceof Rune rune) {
            renderRune(html, rune, dataDragonDataset);
        } else if (value instanceof RuneDefinition definition) {
            renderRuneDefinition(html, definition);
        } else if (value instanceof Collection<?> collection && isDirectory(page.path())) {
            renderDirectory(html, page, collection, inspection, dataDragonDataset, context);
        } else {
            return false;
        }
        return true;
    }

    private static void renderOverview(StringBuilder html, ExplorerController.DatasetOverview overview) {
        int participantCount = 0;
        int botCount = 0;
        int timelineCount = 0;
        for (Match match : overview.matches()) {
            participantCount += match.participants().size();
            botCount += (int) match.participants().stream().filter(participant -> !participant.player().isPersistent()).count();
            timelineCount += match.timeline().isPresent() ? 1 : 0;
        }
        int championDefinitions = overview.dataDragon().gameVersions().stream()
                .mapToInt(version -> version.championDefinitions().size()).sum();
        int itemDefinitions = overview.dataDragon().gameVersions().stream()
                .mapToInt(version -> version.itemDefinitions().size()).sum();
        int runeDefinitions = overview.dataDragon().gameVersions().stream()
                .mapToInt(version -> version.runeDefinitions().size()).sum();

        html.append("<section class=\"welcome\"><p class=\"eyebrow\">League of Legends archive</p>")
                .append("<p>Explore match records, persistent player histories, historical definitions, and match timelines.</p></section>");
        html.append("<section class=\"metric-grid\">");
        metric(html, "Persistent players", HtmlComponents.integer(overview.players().size()), "/players");
        metric(html, "BOT participations", HtmlComponents.integer(botCount), "/matches");
        metric(html, "Matches", HtmlComponents.integer(overview.matches().size()), "/matches");
        metric(html, "Participants", HtmlComponents.integer(participantCount), "/matches");
        metric(html, "Loaded timelines", HtmlComponents.integer(timelineCount), "/matches");
        metric(html, "Data Dragon versions", HtmlComponents.integer(overview.dataDragon().gameVersions().size()),
                "/datadragon/versions");
        html.append("</section>");

        HtmlComponents.sectionStart(html, "Definition archive");
        html.append("<div class=\"metric-grid compact\">");
        metric(html, "Champion definitions", HtmlComponents.integer(championDefinitions), "/champions");
        metric(html, "Item definitions", HtmlComponents.integer(itemDefinitions), "/items");
        metric(html, "Rune definitions", HtmlComponents.integer(runeDefinitions), "/runes");
        html.append("</div>");
        HtmlComponents.sectionEnd(html);

        HtmlComponents.sectionStart(html, "Browse the archive");
        html.append("<div class=\"link-grid\">");
        browseCard(html, "/players", "Players", "Persistent identities and readable match histories");
        browseCard(html, "/matches", "Matches", "Participants, inventories, results, and timelines");
        browseCard(html, "/datadragon", "Data Dragon", "Historical champions, items, and runes");
        browseCard(html, "/champions", "Champions", "Champion identities and version history");
        browseCard(html, "/items", "Items", "Prices, statistics, recipes, and upgrades");
        browseCard(html, "/runes", "Runes", "Rune paths, slots, and descriptions");
        html.append("</div>");
        HtmlComponents.sectionEnd(html);
    }

    private static void renderDataDragon(StringBuilder html, DataDragonDataset dataset) {
        html.append("<p class=\"lead\">Version-specific definitions stay connected to one canonical identity. ");
        html.append("Match links use the exact archived patch mapping.</p>");
        html.append("<section class=\"metric-grid compact\">");
        metric(html, "Versions", HtmlComponents.integer(dataset.gameVersions().size()), "/datadragon/versions");
        metric(html, "Champions", HtmlComponents.integer(dataset.champions().size()), "/champions");
        metric(html, "Items", HtmlComponents.integer(dataset.items().size()), "/items");
        metric(html, "Runes", HtmlComponents.integer(dataset.runes().size()), "/runes");
        html.append("</section>");
        dataset.latestVersion().ifPresent(version -> {
            HtmlComponents.sectionStart(html, "Latest archived version");
            HtmlComponents.link(html, "/datadragon/versions/"
                    + ObjectInspector.encodePathSegment(version.versionNumber()), version.versionNumber());
            HtmlComponents.sectionEnd(html);
        });
        HtmlComponents.sectionStart(html, "Historical versions");
        html.append("<p class=\"muted\">Definitions resolve only within the exact version that supplied them.</p>");
        html.append("<a class=\"button-link\" href=\"/datadragon/versions\">Browse all versions</a>");
        HtmlComponents.sectionEnd(html);
    }

    private static void renderVersion(
            StringBuilder html, GameVersion version, Map<String, Object> inspection, InspectionContext context) {
        html.append("<p class=\"lead\">Definitions available in the archived Data Dragon version ");
        HtmlComponents.code(html, version.versionNumber());
        html.append(".</p><section class=\"metric-grid compact\">");
        metric(html, "Champions", HtmlComponents.integer(version.championDefinitions().size()), "/champions");
        metric(html, "Items", HtmlComponents.integer(version.itemDefinitions().size()), "/items");
        metric(html, "Runes", HtmlComponents.integer(version.runeDefinitions().size()), "/runes");
        html.append("</section>");
        HtmlComponents.sectionStart(html, "Directories");
        html.append("<div class=\"link-grid\">");
        browseCard(html, "/champions", "Champion identities", "Open an identity to see version history");
        browseCard(html, "/items", "Item identities", "Open an identity to inspect recipes by version");
        browseCard(html, "/runes", "Rune identities", "Open an identity to see historical definitions");
        html.append("</div>");
        HtmlComponents.sectionEnd(html);

        renderVersionChampions(html, version, inspection, context);
        renderVersionItems(html, version, inspection, context);
        renderVersionRunes(html, version, inspection, context);
    }

    private static void renderVersionChampions(
            StringBuilder html, GameVersion version, Map<String, Object> inspection, InspectionContext context) {
        List<ChampionDefinition> definitions = new ArrayList<>(version.championDefinitions());
        definitions.sort(Comparator.comparing(definition -> definition.displayName()
                .orElse("Champion #" + definition.id()).toLowerCase(Locale.ROOT)));
        HtmlComponents.sectionStart(html, "Champions in " + version.versionNumber());
        tableStart(html, "Champion", "Title", "Tags");
        for (ChampionDefinition definition : pageSlice(definitions, context)) {
            html.append("<tr><td>");
            HtmlComponents.link(html, championDefinitionUrl(definition),
                    definition.displayName().orElse("Champion #" + definition.id()));
            html.append("</td><td>");
            HtmlComponents.text(html, HtmlComponents.optionalText(definition.title()));
            html.append("</td><td>");
            HtmlComponents.text(html, HtmlComponents.optionalList(definition.tags()));
            html.append("</td></tr>");
        }
        tableEnd(html);
        renderPagination(html, memberInspection(inspection, "championDefinitions"));
        HtmlComponents.sectionEnd(html);
    }

    private static void renderVersionItems(
            StringBuilder html, GameVersion version, Map<String, Object> inspection, InspectionContext context) {
        List<ItemDefinition> definitions = new ArrayList<>(version.itemDefinitions());
        definitions.sort(Comparator.comparing(definition -> definition.name()
                .orElse("Item #" + definition.id()).toLowerCase(Locale.ROOT)));
        HtmlComponents.sectionStart(html, "Items in " + version.versionNumber());
        tableStart(html, "Item", "ID", "Purchase", "Sell");
        for (ItemDefinition definition : pageSlice(definitions, context)) {
            html.append("<tr><td>");
            HtmlComponents.link(html, itemDefinitionUrl(definition),
                    itemDefinitionDisplayName(definition));
            html.append("</td><td>").append(definition.id()).append("</td><td>");
            HtmlComponents.text(html, price(definition.gold(), Price.TOTAL));
            html.append("</td><td>");
            HtmlComponents.text(html, price(definition.gold(), Price.SELL));
            html.append("</td></tr>");
        }
        tableEnd(html);
        renderPagination(html, memberInspection(inspection, "itemDefinitions"));
        HtmlComponents.sectionEnd(html);
    }

    private static void renderVersionRunes(
            StringBuilder html, GameVersion version, Map<String, Object> inspection, InspectionContext context) {
        List<RuneDefinition> definitions = new ArrayList<>(version.runeDefinitions());
        definitions.sort(Comparator.comparing(definition -> definition.name()
                .orElse("Rune #" + definition.id()).toLowerCase(Locale.ROOT)));
        HtmlComponents.sectionStart(html, "Runes in " + version.versionNumber());
        tableStart(html, "Rune", "ID", "Path", "Slot");
        for (RuneDefinition definition : pageSlice(definitions, context)) {
            html.append("<tr><td>");
            HtmlComponents.link(html, runeDefinitionUrl(definition),
                    definition.name().orElse("Rune #" + definition.id()));
            html.append("</td><td>").append(definition.id()).append("</td><td>");
            HtmlComponents.text(html, HtmlComponents.optionalText(definition.pathName()));
            html.append("</td><td>").append(definition.slotIndex() + 1).append("</td></tr>");
        }
        tableEnd(html);
        renderPagination(html, memberInspection(inspection, "runeDefinitions"));
        HtmlComponents.sectionEnd(html);
    }

    private static void renderDirectory(
            StringBuilder html,
            ExplorerPage page,
            Collection<?> source,
            Map<String, Object> inspection,
            DataDragonDataset dataDragonDataset,
            InspectionContext context) {
        List<?> items = new ArrayList<>(source);
        String path = page.path();
        if (path.equals("/players")) {
            items.sort(Comparator.comparing(value -> HtmlComponents.playerLabel((Player) value)
                    .toLowerCase(Locale.ROOT)));
            renderPlayerDirectory(html, items, inspection, context);
        } else if (path.equals("/matches")) {
            items.sort(Comparator.comparing((Object value) -> ((Match) value).gameStartTimestamp().orElse(null),
                    Comparator.nullsLast(Comparator.reverseOrder())));
            renderMatchDirectory(html, items, inspection, context);
        } else if (path.equals("/champions")) {
            items.sort(Comparator.comparing(value -> championName((Champion) value, dataDragonDataset.latestVersion().orElse(null))
                    .toLowerCase(Locale.ROOT)));
            renderChampionDirectory(html, items, inspection, context, dataDragonDataset);
        } else if (path.equals("/items")) {
            items.sort(Comparator.comparing(value -> itemName((Item) value, dataDragonDataset.latestVersion().orElse(null))
                    .toLowerCase(Locale.ROOT)));
            renderItemDirectory(html, items, inspection, context, dataDragonDataset);
        } else if (path.equals("/runes")) {
            items.sort(Comparator.comparing(value -> runeName((Rune) value, dataDragonDataset.latestVersion().orElse(null))
                    .toLowerCase(Locale.ROOT)));
            renderRuneDirectory(html, items, inspection, context, dataDragonDataset);
        } else {
            items.sort(Comparator.comparing(value -> ((GameVersion) value).versionNumber(),
                    Comparator.reverseOrder()));
            renderVersionDirectory(html, items, inspection, context);
        }
    }

    private static void renderPlayerDirectory(
            StringBuilder html, List<?> players, Map<String, Object> inspection, InspectionContext context) {
        html.append("<p class=\"lead\">Persistent Riot identities are canonicalized by PUUID. BOT participations live on their match participants.</p>");
        tableStart(html, "Player", "PUUID", "Participations");
        for (Object value : pageSlice(players, context)) {
            Player player = (Player) value;
            html.append("<tr><td>");
            HtmlComponents.link(html, HtmlComponents.playerUrl(player), HtmlComponents.playerLabel(player));
            html.append("</td><td>");
            HtmlComponents.code(html, HtmlComponents.abbreviate(player.puuid()));
            html.append("</td><td>").append(player.participants().size()).append("</td></tr>");
        }
        tableEnd(html);
        renderPagination(html, inspection);
    }

    private static void renderMatchDirectory(
            StringBuilder html, List<?> matches, Map<String, Object> inspection, InspectionContext context) {
        tableStart(html, "Match", "Mode", "Date", "Duration", "Participants", "Timeline");
        for (Object value : pageSlice(matches, context)) {
            Match match = (Match) value;
            html.append("<tr><td>");
            HtmlComponents.link(html, HtmlComponents.matchUrl(match), match.matchId());
            html.append("</td><td>");
            HtmlComponents.text(html, emptyLabel(match.gameMode()));
            html.append("</td><td>");
            HtmlComponents.text(html, HtmlComponents.matchDate(match));
            html.append("</td><td>");
            HtmlComponents.text(html, HtmlComponents.duration(match.gameDuration()));
            html.append("</td><td>").append(match.participants().size()).append("</td><td>");
            HtmlComponents.text(html, match.timeline().isPresent() ? "Available" : "Not archived");
            html.append("</td></tr>");
        }
        tableEnd(html);
        renderPagination(html, inspection);
    }

    private static void renderChampionDirectory(
            StringBuilder html,
            List<?> champions,
            Map<String, Object> inspection,
            InspectionContext context,
            DataDragonDataset dataset) {
        tableStart(html, "Champion", "ID", "Tags", "Definitions");
        for (Object value : pageSlice(champions, context)) {
            Champion champion = (Champion) value;
            ChampionDefinition definition = latestChampion(champion.definitions(), dataset.latestVersion().orElse(null));
            html.append("<tr><td>");
            HtmlComponents.link(html, "/champions/" + champion.id(), championName(champion, dataset.latestVersion().orElse(null)));
            html.append("</td><td>").append(champion.id()).append("</td><td>");
            HtmlComponents.text(html, definition == null ? "Not recorded"
                    : HtmlComponents.optionalList(definition.tags()));
            html.append("</td><td>").append(champion.definitions().size()).append("</td></tr>");
        }
        tableEnd(html);
        renderPagination(html, inspection);
    }

    private static void renderItemDirectory(
            StringBuilder html,
            List<?> items,
            Map<String, Object> inspection,
            InspectionContext context,
            DataDragonDataset dataset) {
        tableStart(html, "Item", "ID", "Total price", "Purchasable", "Definitions");
        for (Object value : pageSlice(items, context)) {
            Item item = (Item) value;
            ItemDefinition definition = latestItem(item.definitions(), dataset.latestVersion().orElse(null));
            html.append("<tr><td>");
            HtmlComponents.link(html, "/items/" + item.id(), itemName(item, dataset.latestVersion().orElse(null)));
            html.append("</td><td>").append(item.id()).append("</td><td>");
            HtmlComponents.text(html, definition == null ? "Not recorded" : price(definition.gold(), Price.TOTAL));
            html.append("</td><td>");
            HtmlComponents.text(html, definition == null ? "Not recorded"
                    : definition.gold().flatMap(ItemDefinition.GoldPricing::purchasable)
                            .map(valueFlag -> valueFlag ? "Yes" : "No").orElse("Not recorded"));
            html.append("</td><td>").append(item.definitions().size()).append("</td></tr>");
        }
        tableEnd(html);
        renderPagination(html, inspection);
    }

    private static void renderRuneDirectory(
            StringBuilder html,
            List<?> runes,
            Map<String, Object> inspection,
            InspectionContext context,
            DataDragonDataset dataset) {
        tableStart(html, "Rune", "ID", "Path", "Definitions");
        for (Object value : pageSlice(runes, context)) {
            Rune rune = (Rune) value;
            RuneDefinition definition = latestRune(rune.definitions(), dataset.latestVersion().orElse(null));
            html.append("<tr><td>");
            HtmlComponents.link(html, "/runes/" + rune.id(), runeName(rune, dataset.latestVersion().orElse(null)));
            html.append("</td><td>").append(rune.id()).append("</td><td>");
            HtmlComponents.text(html, definition == null
                    ? "Not recorded" : HtmlComponents.optionalText(definition.pathName()));
            html.append("</td><td>").append(rune.definitions().size()).append("</td></tr>");
        }
        tableEnd(html);
        renderPagination(html, inspection);
    }

    private static void renderVersionDirectory(
            StringBuilder html, List<?> versions, Map<String, Object> inspection, InspectionContext context) {
        tableStart(html, "Version", "Champions", "Items", "Runes");
        for (Object value : pageSlice(versions, context)) {
            GameVersion version = (GameVersion) value;
            html.append("<tr><td>");
            HtmlComponents.link(html, "/datadragon/versions/"
                    + ObjectInspector.encodePathSegment(version.versionNumber()), version.versionNumber());
            html.append("</td><td>").append(version.championDefinitions().size())
                    .append("</td><td>").append(version.itemDefinitions().size())
                    .append("</td><td>").append(version.runeDefinitions().size()).append("</td></tr>");
        }
        tableEnd(html);
        renderPagination(html, inspection);
    }

    private static void renderPlayer(
            StringBuilder html,
            Player player,
            Map<String, Object> inspection,
            InspectionContext context,
            DataDragonDataset dataDragonDataset) {
        String identityLabel = player.isPersistent() ? "Persistent PUUID identity" : "Match-local BOT identity";
        HtmlComponents.sectionStart(html, "Identity");
        html.append("<dl class=\"detail-grid\">");
        HtmlComponents.field(html, "Riot ID", HtmlComponents.playerLabel(player));
        HtmlComponents.field(html, "Latest game name", HtmlComponents.optionalText(player.latestGameName()));
        HtmlComponents.field(html, "Latest tagline", HtmlComponents.optionalText(player.latestTagline()));
        HtmlComponents.field(html, "Identity type", player.identityType().name().replace('_', ' '));
        HtmlComponents.field(html, "PUUID", player.puuid());
        if (!player.isPersistent()) {
            HtmlComponents.linkedField(html, "Match", HtmlComponents.matchUrl(
                    player.participants().iterator().next().match()), player.localMatchId().orElseThrow());
            HtmlComponents.field(html, "Participant ID", Integer.toString(player.localParticipantId().orElseThrow()));
        }
        HtmlComponents.field(html, "Recorded participations", HtmlComponents.integer(player.participants().size()));
        html.append("</dl><p class=\"muted\">");
        HtmlComponents.text(html, identityLabel);
        html.append("</p>");
        HtmlComponents.sectionEnd(html);

        List<Participant> history = new ArrayList<>(player.participants());
        history.sort(Comparator.comparing((Participant participant) -> matchInstant(participant.match()),
                Comparator.nullsLast(Comparator.reverseOrder())));
        HtmlComponents.sectionStart(html, "Match history");
        tableStart(html, "Match", "Champion", "K/D/A", "Result", "Date");
        for (Participant participant : pageSlice(history, context)) {
            Match match = participant.match();
            html.append("<tr><td>");
            HtmlComponents.link(html, HtmlComponents.matchUrl(match), HtmlComponents.matchLabel(match));
            html.append("</td><td>");
            renderChampionLink(html, participant, dataDragonDataset);
            html.append("</td><td>");
            HtmlComponents.text(html, kda(participant));
            html.append("</td><td>");
            HtmlComponents.text(html, HtmlComponents.result(participant));
            html.append("</td><td>");
            HtmlComponents.text(html, HtmlComponents.matchDate(match));
            html.append("</td></tr>");
        }
        tableEnd(html);
        renderPagination(html, memberInspection(inspection, "participants"));
        HtmlComponents.sectionEnd(html);
    }

    private static void renderMatch(StringBuilder html, Match match, DataDragonDataset dataDragonDataset) {
        html.append("<section class=\"hero\"><div><p class=\"eyebrow\">Match ");
        HtmlComponents.code(html, match.matchId());
        html.append("</p><p class=\"lead\">");
        HtmlComponents.text(html, HtmlComponents.date(match.gameStartTimestamp()
                .or(() -> match.gameCreationTimestamp()).or(() -> match.gameEndTimestamp())));
        html.append(" · ");
        HtmlComponents.text(html, HtmlComponents.duration(match.gameDuration()));
        html.append("</p></div><div class=\"hero-actions\">");
        match.timeline().ifPresentOrElse(timeline -> HtmlComponents.link(
                html, HtmlComponents.matchUrl(match) + "/timeline", "Open timeline"),
                () -> HtmlComponents.badge(html, "Timeline not archived"));
        html.append("</div></section>");
        HtmlComponents.sectionStart(html, "Match details");
        html.append("<dl class=\"detail-grid\">");
        HtmlComponents.field(html, "Game mode", emptyLabel(match.gameMode()));
        HtmlComponents.field(html, "Queue ID", Integer.toString(match.queueId()));
        HtmlComponents.field(html, "Map ID", Integer.toString(match.mapId()));
        HtmlComponents.field(html, "Game version", emptyLabel(match.gameVersion()));
        HtmlComponents.field(html, "Data Dragon version", match.dataDragonVersion()
                .map(GameVersion::versionNumber).orElse("No exact mapping available"));
        HtmlComponents.field(html, "Game type", emptyLabel(match.gameType()));
        HtmlComponents.field(html, "End result", emptyLabel(match.endOfGameResult()));
        HtmlComponents.field(html, "Platform", emptyLabel(match.platformId()));
        HtmlComponents.field(html, "Game ID", Long.toString(match.gameId()));
        HtmlComponents.field(html, "Tournament code", emptyLabel(match.tournamentCode()));
        html.append("</dl>");
        HtmlComponents.sectionEnd(html);

        boolean hasSubteams = match.participants().stream().anyMatch(participant -> participant.playerSubteamId().isPresent());
        Map<String, List<Participant>> groups = new TreeMap<>();
        for (Participant participant : match.participants()) {
            String group = hasSubteams
                    ? participant.playerSubteamId().isPresent()
                            ? "Subteam " + participant.playerSubteamId().getAsInt() : "No subteam recorded"
                    : "Team " + participant.teamId();
            groups.computeIfAbsent(group, ignored -> new ArrayList<>()).add(participant);
        }
        if (groups.isEmpty()) {
            HtmlComponents.sectionStart(html, "Participants");
            html.append("<p class=\"empty-state\">This match has no participant records.</p>");
            HtmlComponents.sectionEnd(html);
            return;
        }
        for (Map.Entry<String, List<Participant>> group : groups.entrySet()) {
            HtmlComponents.sectionStart(html, group.getKey());
            renderParticipantTable(html, group.getValue(), dataDragonDataset);
            HtmlComponents.sectionEnd(html);
        }
    }

    private static void renderParticipant(StringBuilder html, Participant participant, DataDragonDataset dataset) {
        HtmlComponents.sectionStart(html, "Participant");
        html.append("<div class=\"identity-row\"><div><p class=\"eyebrow\">Match participation</p><h3>");
        HtmlComponents.link(html, HtmlComponents.playerUrl(participant.player()),
                HtmlComponents.participantPlayerLabel(participant));
        html.append(" · ");
        renderChampionLink(html, participant, dataset);
        html.append("</h3></div><div>");
        HtmlComponents.link(html, HtmlComponents.matchUrl(participant.match()),
                HtmlComponents.matchLabel(participant.match()));
        html.append("</div></div><dl class=\"detail-grid\">");
        HtmlComponents.field(html, "Participant ID", Integer.toString(participant.participantId()));
        HtmlComponents.field(html, "Team", Integer.toString(participant.teamId()));
        HtmlComponents.field(html, "Game name recorded in match", HtmlComponents.optionalText(participant.gameName()));
        HtmlComponents.field(html, "Tagline recorded in match", HtmlComponents.optionalText(participant.tagline()));
        HtmlComponents.field(html, "Position", HtmlComponents.optionalText(participant.teamPosition()));
        HtmlComponents.field(html, "Individual position", HtmlComponents.optionalText(participant.individualPosition()));
        HtmlComponents.field(html, "Lane", HtmlComponents.optionalText(participant.lane()));
        HtmlComponents.field(html, "Role", HtmlComponents.optionalText(participant.role()));
        HtmlComponents.field(html, "Placement / result", HtmlComponents.result(participant));
        html.append("</dl>");
        HtmlComponents.sectionEnd(html);

        html.append("<section class=\"metric-grid compact\">");
        metric(html, "K / D / A", kda(participant), null);
        metric(html, "Gold earned", HtmlComponents.integer(participant.goldEarned()), null);
        metric(html, "Gold spent", HtmlComponents.integer(participant.goldSpent()), null);
        metric(html, "Champion level", Integer.toString(participant.championLevel()), null);
        HtmlComponents.sectionEnd(html);

        HtmlComponents.sectionStart(html, "Final inventory");
        renderInventory(html, participant, dataset);
        HtmlComponents.sectionEnd(html);

        HtmlComponents.sectionStart(html, "Selected runes");
        renderRunes(html, participant);
        HtmlComponents.sectionEnd(html);

        HtmlComponents.sectionStart(html, "Timeline connection");
        Optional<MatchTimeline> timeline = participant.match().timeline();
        if (timeline.isEmpty()) {
            html.append("<p class=\"empty-state\">No timeline is available for this match.</p>");
        } else {
            int snapshots = (int) timeline.orElseThrow().frames().stream()
                    .filter(frame -> frame.findParticipantFrame(participant.participantId()).isPresent()).count();
            HtmlComponents.link(html, HtmlComponents.matchUrl(participant.match()) + "/timeline",
                    "View timeline · " + snapshots + " participant snapshots");
        }
        HtmlComponents.sectionEnd(html);
    }

    private static void renderParticipantTable(
            StringBuilder html, Collection<Participant> participants, DataDragonDataset dataset) {
        tableStart(html, "Participant", "K/D/A", "Gold", "Inventory", "Result");
        participants.stream().sorted(Comparator.comparingInt(Participant::participantId)).forEach(participant -> {
            html.append("<tr><td><a class=\"participant-link\" href=\"");
            HtmlComponents.attribute(html, HtmlComponents.participantUrl(participant));
            html.append("\"><span class=\"participant-name\">");
            HtmlComponents.text(html, HtmlComponents.participantPlayerLabel(participant));
            html.append("</span><span class=\"secondary\">");
            HtmlComponents.text(html, HtmlComponents.championLabel(participant));
            html.append("</span></a></td><td>");
            HtmlComponents.text(html, kda(participant));
            html.append("</td><td>");
            HtmlComponents.text(html, HtmlComponents.integer(participant.goldEarned()));
            html.append("</td><td>");
            renderInventoryCompact(html, participant, dataset);
            html.append("</td><td>");
            HtmlComponents.text(html, HtmlComponents.result(participant));
            html.append("</td></tr>");
        });
        tableEnd(html);
    }

    private static void renderInventory(StringBuilder html, Participant participant, DataDragonDataset dataset) {
        html.append("<div class=\"inventory-grid\">");
        List<Optional<ItemDefinition>> definitions = participant.itemDefinitions();
        for (int slot = 0; slot < participant.inventorySlots().size(); slot++) {
            int itemId = participant.inventorySlots().get(slot);
            Optional<ItemDefinition> definition = definitions.get(slot);
            html.append("<div class=\"inventory-slot\"><span class=\"slot-label\">Slot ").append(slot)
                    .append("</span>");
            if (itemId == 0) {
                HtmlComponents.text(html, "Empty");
            } else if (definition.isPresent()) {
                ItemDefinition item = definition.orElseThrow();
                HtmlComponents.link(html, itemDefinitionUrl(item), itemDefinitionDisplayName(item));
            } else {
                HtmlComponents.text(html, "Item #" + itemId + " · definition unavailable");
            }
            html.append("</div>");
        }
        html.append("</div>");
    }

    private static void renderInventoryCompact(StringBuilder html, Participant participant, DataDragonDataset dataset) {
        html.append("<span class=\"item-chips\">");
        List<Optional<ItemDefinition>> definitions = participant.itemDefinitions();
        boolean first = true;
        for (int slot = 0; slot < participant.inventorySlots().size(); slot++) {
            int id = participant.inventorySlots().get(slot);
            if (id == 0) {
                continue;
            }
            if (!first) {
                html.append("<span aria-hidden=\"true\"> · </span>");
            }
            first = false;
            Optional<ItemDefinition> definition = definitions.get(slot);
            if (definition.isPresent()) {
                ItemDefinition item = definition.orElseThrow();
                HtmlComponents.link(html, itemDefinitionUrl(item), item.name().orElse("#" + id));
            } else {
                HtmlComponents.text(html, "#" + id);
            }
        }
        if (first) {
            HtmlComponents.text(html, "No items recorded");
        }
        html.append("</span>");
    }

    private static void renderRunes(StringBuilder html, Participant participant) {
        if (participant.perks().isEmpty()) {
            html.append("<p class=\"empty-state\">Rune selections were not recorded.</p>");
            return;
        }
        Participant.Perks perks = participant.perks().orElseThrow();
        perks.styles().ifPresentOrElse(styles -> {
            html.append("<div class=\"rune-grid\">");
            List<Optional<RuneDefinition>> definitions = participant.runeDefinitions();
            int index = 0;
            for (Participant.RuneStyle style : styles) {
                html.append("<article class=\"rune-style\"><h4>");
                HtmlComponents.text(html, style.description().map(HtmlComponents::humanize).orElse("Rune style"));
                style.styleId().ifPresent(styleId -> {
                    html.append(" <span class=\"secondary\">· ").append(styleId).append("</span>");
                });
                html.append("</h4><ul>");
                if (style.selections().isPresent()) {
                    for (Participant.RuneSelection selection : style.selections().orElseThrow()) {
                        html.append("<li>");
                        if (selection.runeId().isEmpty()) {
                            HtmlComponents.text(html, "Rune selection not recorded");
                        } else if (selection.runeId().getAsInt() == 0) {
                            HtmlComponents.text(html, "No rune selected");
                        } else if (index < definitions.size() && definitions.get(index).isPresent()) {
                            RuneDefinition rune = definitions.get(index).orElseThrow();
                            HtmlComponents.link(html, runeDefinitionUrl(rune), rune.name().orElse("Rune #" + rune.id()));
                        } else {
                            HtmlComponents.text(html, "Rune #" + selection.runeId().getAsInt()
                                    + " · definition unavailable");
                        }
                        html.append("</li>");
                        index++;
                    }
                }
                html.append("</ul></article>");
            }
            html.append("</div>");
        }, () -> html.append("<p class=\"empty-state\">Rune style details are unavailable.</p>"));
        perks.statPerks().ifPresent(statPerks -> {
            HtmlComponents.sectionStart(html, "Stat shards");
            html.append("<div class=\"chip-list\">");
            statPerks.defense().ifPresent(id -> chip(html, "Defense " + id));
            statPerks.flex().ifPresent(id -> chip(html, "Flex " + id));
            statPerks.offense().ifPresent(id -> chip(html, "Offense " + id));
            html.append("</div>");
            HtmlComponents.sectionEnd(html);
        });
    }

    private static void renderChampion(StringBuilder html, Champion champion, DataDragonDataset dataset) {
        html.append("<p class=\"lead\">Canonical champion identity · ID ");
        html.append(champion.id()).append("</p>");
        HtmlComponents.sectionStart(html, "Historical definitions");
        tableStart(html, "Champion", "Title", "Tags", "Version");
        champion.definitions().stream()
                .sorted(Comparator.comparing((ChampionDefinition definition) -> definition.gameVersion().versionNumber())
                        .reversed())
                .forEach(definition -> {
                    html.append("<tr><td>");
                    HtmlComponents.link(html, championDefinitionUrl(definition),
                            definition.displayName().orElse("Champion #" + definition.id()));
                    html.append("</td><td>");
                    HtmlComponents.text(html, HtmlComponents.optionalText(definition.title()));
                    html.append("</td><td>");
                    HtmlComponents.text(html, HtmlComponents.optionalList(definition.tags()));
                    html.append("</td><td>");
                    HtmlComponents.text(html, definition.gameVersion().versionNumber());
                    html.append("</td></tr>");
                });
        tableEnd(html);
        HtmlComponents.sectionEnd(html);
    }

    private static void renderChampionDefinition(StringBuilder html, ChampionDefinition definition) {
        html.append("<p class=\"lead\">");
        HtmlComponents.text(html, definition.title().orElse("Champion definition"));
        html.append(" · version ");
        HtmlComponents.text(html, definition.gameVersion().versionNumber());
        html.append("</p>");
        HtmlComponents.sectionStart(html, "Identity");
        html.append("<dl class=\"detail-grid\">");
        HtmlComponents.field(html, "Champion ID", Integer.toString(definition.id()));
        HtmlComponents.linkedField(html, "Champion", "/champions/" + definition.id(),
                definition.displayName().orElse("Champion #" + definition.id()));
        HtmlComponents.field(html, "Identifier", HtmlComponents.optionalText(definition.identifier()));
        HtmlComponents.field(html, "Display name", HtmlComponents.optionalText(definition.displayName()));
        HtmlComponents.field(html, "Title", HtmlComponents.optionalText(definition.title()));
        HtmlComponents.field(html, "Tags", HtmlComponents.optionalList(definition.tags()));
        html.append("</dl>");
        HtmlComponents.sectionEnd(html);
        renderNumberMap(html, "Base statistics", definition.baseStatistics());
        renderNumberMap(html, "Growth per level", definition.growthStatistics());
    }

    private static void renderItem(StringBuilder html, Item item, DataDragonDataset dataset) {
        html.append("<p class=\"lead\">Canonical item identity · ID ");
        html.append(item.id()).append("</p>");
        HtmlComponents.sectionStart(html, "Historical definitions");
        tableStart(html, "Item", "Purchase", "Sell", "Purchasable", "Version");
        item.definitions().stream()
                .sorted(Comparator.comparing((ItemDefinition definition) -> definition.gameVersion().versionNumber())
                        .reversed())
                .forEach(definition -> {
                    html.append("<tr><td>");
                    HtmlComponents.link(html, itemDefinitionUrl(definition),
                            itemDefinitionDisplayName(definition));
                    html.append("</td><td>");
                    HtmlComponents.text(html, price(definition.gold(), Price.TOTAL));
                    html.append("</td><td>");
                    HtmlComponents.text(html, price(definition.gold(), Price.SELL));
                    html.append("</td><td>");
                    HtmlComponents.text(html, definition.gold().flatMap(ItemDefinition.GoldPricing::purchasable)
                            .map(value -> value ? "Yes" : "No").orElse("Not recorded"));
                    html.append("</td><td>");
                    HtmlComponents.text(html, definition.gameVersion().versionNumber());
                    html.append("</td></tr>");
                });
        tableEnd(html);
        HtmlComponents.sectionEnd(html);
    }

    private static void renderItemDefinition(StringBuilder html, ItemDefinition definition) {
        HtmlComponents.sectionStart(html, "Item details");
        html.append("<dl class=\"detail-grid\">");
        HtmlComponents.field(html, "Item ID", Integer.toString(definition.id()));
        HtmlComponents.linkedField(html, "Item", "/items/" + definition.id(),
                itemDefinitionDisplayName(definition));
        HtmlComponents.linkedField(html, "Version", gameVersionUrl(definition.gameVersion()),
                definition.gameVersion().versionNumber());
        HtmlComponents.field(html, "Base price", price(definition.gold(), Price.BASE));
        HtmlComponents.field(html, "Total purchase price", price(definition.gold(), Price.TOTAL));
        HtmlComponents.field(html, "Sell price", price(definition.gold(), Price.SELL));
        HtmlComponents.field(html, "Purchasable", definition.gold().flatMap(ItemDefinition.GoldPricing::purchasable)
                .map(value -> value ? "Yes" : "No").orElse("Not recorded"));
        HtmlComponents.field(html, "Tags", HtmlComponents.optionalList(definition.tags()));
        html.append("</dl>");
        definition.description().ifPresent(description -> {
            html.append("<div class=\"description\"><h4>Description</h4><div>");
            DataDragonDescriptionRenderer.render(html, description);
            html.append("</div></div>");
        });
        HtmlComponents.sectionEnd(html);
        renderNumberMap(html, "Item statistics", definition.statistics());
        renderBooleanMap(html, "Map availability", definition.mapAvailability());
        renderItemRelations(html, "Recipe components", definition.recipeComponents(),
                definition.unresolvedRecipeComponentIds(), definition.recipeComponentIds().isPresent());
        renderItemRelations(html, "Upgrades", definition.upgrades(),
                definition.unresolvedUpgradeItemIds(), definition.upgradeItemIds().isPresent());
    }

    private static void renderItemRelations(
            StringBuilder html, String title, List<ItemDefinition> resolved, List<Integer> unresolved, boolean recorded) {
        HtmlComponents.sectionStart(html, title);
        if (!recorded) {
            html.append("<p class=\"empty-state\">Not recorded for this definition.</p>");
        } else if (resolved.isEmpty() && unresolved.isEmpty()) {
            html.append("<p class=\"empty-state\">No entries.</p>");
        } else {
            html.append("<ol class=\"relation-list\">");
            for (ItemDefinition relation : resolved) {
                html.append("<li>");
                HtmlComponents.link(html, itemDefinitionUrl(relation),
                        itemDefinitionDisplayName(relation));
                html.append(" <span class=\"secondary\">· ")
                        .append(HtmlComponents.escape(relation.gameVersion().versionNumber()))
                        .append("</span></li>");
            }
            for (int id : unresolved) {
                html.append("<li class=\"unresolved\">Item #").append(id)
                        .append(" · definition unavailable in this version</li>");
            }
            html.append("</ol>");
        }
        HtmlComponents.sectionEnd(html);
    }

    private static void renderRune(StringBuilder html, Rune rune, DataDragonDataset dataset) {
        html.append("<p class=\"lead\">Canonical rune identity · ID ");
        html.append(rune.id()).append("</p>");
        HtmlComponents.sectionStart(html, "Historical definitions");
        tableStart(html, "Rune", "Path", "Slot", "Version");
        rune.definitions().stream()
                .sorted(Comparator.comparing((RuneDefinition definition) -> definition.gameVersion().versionNumber())
                        .reversed())
                .forEach(definition -> {
                    html.append("<tr><td>");
                    HtmlComponents.link(html, runeDefinitionUrl(definition),
                            definition.name().orElse("Rune #" + definition.id()));
                    html.append("</td><td>");
                    HtmlComponents.text(html, HtmlComponents.optionalText(definition.pathName()));
                    html.append("</td><td>").append(definition.slotIndex() + 1)
                            .append("</td><td>");
                    HtmlComponents.text(html, definition.gameVersion().versionNumber());
                    html.append("</td></tr>");
                });
        tableEnd(html);
        HtmlComponents.sectionEnd(html);
    }

    private static void renderRuneDefinition(StringBuilder html, RuneDefinition definition) {
        HtmlComponents.sectionStart(html, "Rune placement");
        html.append("<dl class=\"detail-grid\">");
        HtmlComponents.field(html, "Rune ID", Integer.toString(definition.id()));
        HtmlComponents.linkedField(html, "Rune", "/runes/" + definition.id(),
                definition.name().orElse("Rune #" + definition.id()));
        HtmlComponents.linkedField(html, "Version", gameVersionUrl(definition.gameVersion()),
                definition.gameVersion().versionNumber());
        HtmlComponents.field(html, "Path", HtmlComponents.optionalText(definition.pathName()));
        HtmlComponents.field(html, "Slot", Integer.toString(definition.slotIndex() + 1));
        HtmlComponents.field(html, "Rune position", Integer.toString(definition.runeIndexInSlot() + 1));
        HtmlComponents.field(html, "Identifier", HtmlComponents.optionalText(definition.identifier()));
        html.append("</dl>");
        definition.shortDescription().ifPresent(description -> {
            html.append("<h4>Short description</h4><div class=\"description\">");
            DataDragonDescriptionRenderer.render(html, description);
            html.append("</div>");
        });
        definition.longDescription().ifPresent(description -> {
            html.append("<h4>Details</h4><div class=\"description\">");
            DataDragonDescriptionRenderer.render(html, description);
            html.append("</div>");
        });
        HtmlComponents.sectionEnd(html);
    }

    private static void renderTimeline(
            StringBuilder html, MatchTimeline timeline, Map<String, Object> inspection, InspectionContext context) {
        Match match = timeline.match();
        HtmlComponents.sectionStart(html, "Timeline source");
        html.append("<dl class=\"detail-grid\">");
        HtmlComponents.linkedField(html, "Match", HtmlComponents.matchUrl(match),
                HtmlComponents.matchLabel(match));
        HtmlComponents.field(html, "Frames", HtmlComponents.integer(timeline.frames().size()));
        HtmlComponents.field(html, "Participants", HtmlComponents.integer(timeline.participants().size()));
        HtmlComponents.field(html, "Frame interval", timeline.frameIntervalMillis().isPresent()
                ? timeline.frameIntervalMillis().getAsLong() + " ms" : "Not recorded");
        HtmlComponents.field(html, "End result", emptyLabel(timeline.endOfGameResult()));
        html.append("</dl>");
        HtmlComponents.sectionEnd(html);

        List<TimelineFrame> frames = new ArrayList<>(timeline.frames());
        HtmlComponents.sectionStart(html, "Frames");
        tableStart(html, "Elapsed time", "Snapshots", "Events", "Open");
        for (TimelineFrame frame : pageSlice(frames, context)) {
            String url = HtmlComponents.matchUrl(match) + "/timeline/frames/" + frame.index();
            html.append("<tr><td>");
            HtmlComponents.link(html, url, HtmlComponents.duration(java.time.Duration.ofMillis(frame.timestampMillis())));
            html.append("</td><td>")
                    .append(frame.participantFrames().map(Map::size).orElse(0))
                    .append("</td><td>").append(frame.events().map(List::size).orElse(0))
                    .append("</td><td>");
            HtmlComponents.link(html, url, "Frame " + (frame.index() + 1));
            html.append("</td></tr>");
        }
        tableEnd(html);
        renderPagination(html, memberInspection(inspection, "frames"));
        HtmlComponents.sectionEnd(html);
    }

    private static void renderFrame(StringBuilder html, TimelineFrame frame, DataDragonDataset dataset) {
        Match match = frame.timeline().match();
        HtmlComponents.sectionStart(html, "Frame context");
        html.append("<dl class=\"detail-grid\">");
        HtmlComponents.linkedField(html, "Match", HtmlComponents.matchUrl(match), match.matchId());
        HtmlComponents.field(html, "Elapsed", HtmlComponents.duration(java.time.Duration.ofMillis(frame.timestampMillis())));
        HtmlComponents.field(html, "Frame number", Integer.toString(frame.index() + 1));
        html.append("</dl>");
        HtmlComponents.sectionEnd(html);

        HtmlComponents.sectionStart(html, "Participant snapshots");
        if (frame.participantFrames().isEmpty() || frame.participantFrames().orElseThrow().isEmpty()) {
            html.append("<p class=\"empty-state\">No participant snapshots are recorded in this frame.</p>");
        } else {
            tableStart(html, "Participant", "Level", "Gold", "Experience", "Minions", "Position");
            frame.participantFrames().orElseThrow().values().stream()
                    .sorted(Comparator.comparingInt(TimelineParticipantFrame::participantId))
                    .forEach(snapshot -> {
                        Participant participant = snapshot.participant();
                        Map<String, Object> fields = snapshot.fields();
                        html.append("<tr><td>");
                        HtmlComponents.link(html, HtmlComponents.participantUrl(participant),
                                HtmlComponents.participantLabel(participant));
                        html.append("</td><td>");
                        textField(html, fields, "level");
                        html.append("</td><td>");
                        textField(html, fields, "totalGold");
                        html.append("</td><td>");
                        textField(html, fields, "xp");
                        html.append("</td><td>");
                        textField(html, fields, "minionsKilled");
                        html.append("</td><td>");
                        Object position = fields.get("position");
                        HtmlComponents.text(html, position == null ? "Not recorded" : compactValue(position));
                        html.append("</td></tr>");
                    });
            tableEnd(html);
            html.append("<details class=\"detail-toggle\"><summary>All snapshot fields</summary><div class=\"field-grid\">");
            frame.participantFrames().orElseThrow().values().stream()
                    .sorted(Comparator.comparingInt(TimelineParticipantFrame::participantId))
                    .forEach(snapshot -> {
                        html.append("<div><h4>");
                        HtmlComponents.text(html, HtmlComponents.participantLabel(snapshot.participant()));
                        html.append("</h4>");
                        renderValueMap(html, snapshot.fields());
                        html.append("</div>");
                    });
            html.append("</div></details>");
        }
        HtmlComponents.sectionEnd(html);

        HtmlComponents.sectionStart(html, "Events");
        if (frame.events().isEmpty() || frame.events().orElseThrow().isEmpty()) {
            html.append("<p class=\"empty-state\">No events are recorded in this frame.</p>");
        } else {
            tableStart(html, "Time", "Event", "Participants", "Details");
            for (TimelineEvent event : frame.events().orElseThrow()) {
                html.append("<tr><td>");
                HtmlComponents.text(html, event.timestampMillis().isPresent()
                        ? HtmlComponents.duration(java.time.Duration.ofMillis(event.timestampMillis().getAsLong()))
                        : "Not recorded");
                html.append("</td><td><strong>");
                HtmlComponents.text(html, HtmlComponents.humanize(event.type()));
                html.append("</strong></td><td>");
                renderEventActors(html, event);
                html.append("</td><td>");
                renderEventKnownDetails(html, event, dataset, match);
                html.append("</td></tr>");
            }
            tableEnd(html);
        }
        HtmlComponents.sectionEnd(html);
    }

    private static void renderEventActors(StringBuilder html, TimelineEvent event) {
        if (event.participantReferences().isEmpty()) {
            HtmlComponents.text(html, "No participant actor recorded");
            return;
        }
        for (int index = 0; index < event.participantReferences().size(); index++) {
            TimelineEvent.ParticipantReference reference = event.participantReferences().get(index);
            if (index > 0) {
                html.append("<br>");
            }
            if (reference.participant().isPresent()) {
                Participant participant = reference.participant().orElseThrow();
                HtmlComponents.link(html, HtmlComponents.participantUrl(participant),
                        HtmlComponents.participantPlayerLabel(participant));
                html.append(" <span class=\"secondary\">(");
                HtmlComponents.text(html, HtmlComponents.humanize(reference.fieldName()));
                html.append(")</span>");
            } else {
                HtmlComponents.text(html, "Participant #" + reference.participantId() + " · unresolved");
            }
        }
    }

    private static void renderEventKnownDetails(
            StringBuilder html, TimelineEvent event, DataDragonDataset dataset, Match match) {
        Object itemId = event.fields().get("itemId");
        if (itemId instanceof BigDecimal number && number.intValue() > 0) {
            Optional<ItemDefinition> item = match.dataDragonVersion()
                    .flatMap(version -> version.findItemDefinition(number.intValue()));
            if (item.isPresent()) {
                HtmlComponents.link(html, itemDefinitionUrl(item.orElseThrow()),
                        itemDefinitionDisplayName(item.orElseThrow()));
            } else {
                HtmlComponents.text(html, "Item #" + number.intValue());
            }
        } else {
            HtmlComponents.text(html, "—");
        }
        html.append("<details class=\"inline-detail\"><summary>Source fields</summary>");
        renderValueMap(html, event.fields());
        html.append("</details>");
    }

    private static void renderNumberMap(
            StringBuilder html, String title, Optional<Map<String, BigDecimal>> values) {
        HtmlComponents.sectionStart(html, title);
        if (values.isEmpty()) {
            html.append("<p class=\"empty-state\">Not recorded.</p>");
        } else if (values.orElseThrow().isEmpty()) {
            html.append("<p class=\"empty-state\">No entries.</p>");
        } else {
            tableStart(html, "Attribute", "Value");
            values.orElseThrow().entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
                html.append("<tr><td>");
                HtmlComponents.text(html, HtmlComponents.humanize(entry.getKey()));
                html.append("</td><td>");
                HtmlComponents.text(html, HtmlComponents.decimal(entry.getValue()));
                html.append("</td></tr>");
            });
            tableEnd(html);
        }
        HtmlComponents.sectionEnd(html);
    }

    private static void renderBooleanMap(StringBuilder html, String title, Optional<Map<String, Boolean>> values) {
        HtmlComponents.sectionStart(html, title);
        if (values.isEmpty()) {
            html.append("<p class=\"empty-state\">Not recorded.</p>");
        } else if (values.orElseThrow().isEmpty()) {
            html.append("<p class=\"empty-state\">No entries.</p>");
        } else {
            tableStart(html, "Map", "Available");
            values.orElseThrow().entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
                html.append("<tr><td>");
                HtmlComponents.text(html, entry.getKey());
                html.append("</td><td>");
                HtmlComponents.text(html, entry.getValue() ? "Yes" : "No");
                html.append("</td></tr>");
            });
            tableEnd(html);
        }
        HtmlComponents.sectionEnd(html);
    }

    private static void renderValueMap(StringBuilder html, Map<String, ?> values) {
        if (values.isEmpty()) {
            html.append("<p class=\"empty-state\">No fields recorded.</p>");
            return;
        }
        html.append("<dl class=\"detail-grid compact-grid\">");
        values.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry ->
                HtmlComponents.field(html, HtmlComponents.humanize(entry.getKey()), compactValue(entry.getValue())));
        html.append("</dl>");
    }

    private static void renderChampionLink(StringBuilder html, Participant participant, DataDragonDataset dataset) {
        Optional<ChampionDefinition> definition = participant.championDefinition();
        if (definition.isPresent()) {
            HtmlComponents.link(html, championDefinitionUrl(definition.orElseThrow()),
                    HtmlComponents.championLabel(participant));
        } else if (dataset.findChampion(participant.championId()).isPresent()) {
            HtmlComponents.link(html, "/champions/" + participant.championId(), HtmlComponents.championLabel(participant));
        } else {
            HtmlComponents.text(html, HtmlComponents.championLabel(participant));
        }
    }

    private static String championName(Champion champion, GameVersion version) {
        Optional<ChampionDefinition> definition = version == null
                ? champion.definitions().stream().findFirst()
                : version.findChampionDefinition(champion.id());
        return definition.flatMap(ChampionDefinition::displayName).orElse("Champion #" + champion.id());
    }

    private static String itemName(Item item, GameVersion version) {
        Optional<ItemDefinition> definition = version == null
                ? item.definitions().stream().findFirst()
                : version.findItemDefinition(item.id());
        return definition.map(DomainPageRenderer::itemDefinitionDisplayName).orElse("Item #" + item.id());
    }

    private static String itemDefinitionDisplayName(ItemDefinition definition) {
        if (definition.name().isEmpty()) {
            return "Item #" + definition.id();
        }
        String plainName = DataDragonDescriptionRenderer.plainText(definition.name().orElseThrow());
        return plainName.isEmpty() ? "Empty item name · #" + definition.id() : plainName;
    }

    private static String runeName(Rune rune, GameVersion version) {
        Optional<RuneDefinition> definition = version == null
                ? rune.definitions().stream().findFirst()
                : version.findRuneDefinition(rune.id());
        return definition.flatMap(RuneDefinition::name).orElse("Rune #" + rune.id());
    }

    private static ChampionDefinition latestChampion(
            Collection<ChampionDefinition> definitions, GameVersion preferredVersion) {
        if (preferredVersion != null) {
            return definitions.stream().filter(definition -> definition.gameVersion() == preferredVersion)
                    .findFirst().orElseGet(() -> definitions.stream().findFirst().orElse(null));
        }
        return definitions.stream().findFirst().orElse(null);
    }

    private static ItemDefinition latestItem(Collection<ItemDefinition> definitions, GameVersion preferredVersion) {
        if (preferredVersion != null) {
            return definitions.stream().filter(definition -> definition.gameVersion() == preferredVersion)
                    .findFirst().orElseGet(() -> definitions.stream().findFirst().orElse(null));
        }
        return definitions.stream().findFirst().orElse(null);
    }

    private static RuneDefinition latestRune(Collection<RuneDefinition> definitions, GameVersion preferredVersion) {
        if (preferredVersion != null) {
            return definitions.stream().filter(definition -> definition.gameVersion() == preferredVersion)
                    .findFirst().orElseGet(() -> definitions.stream().findFirst().orElse(null));
        }
        return definitions.stream().findFirst().orElse(null);
    }

    private static String championDefinitionUrl(ChampionDefinition definition) {
        return "/champions/" + definition.id() + "/definitions/"
                + ObjectInspector.encodePathSegment(definition.gameVersion().versionNumber());
    }

    private static String itemDefinitionUrl(ItemDefinition definition) {
        return "/items/" + definition.id() + "/definitions/"
                + ObjectInspector.encodePathSegment(definition.gameVersion().versionNumber());
    }

    private static String runeDefinitionUrl(RuneDefinition definition) {
        return "/runes/" + definition.id() + "/definitions/"
                + ObjectInspector.encodePathSegment(definition.gameVersion().versionNumber());
    }

    private static String gameVersionUrl(GameVersion version) {
        return "/datadragon/versions/" + ObjectInspector.encodePathSegment(version.versionNumber());
    }

    private static String price(Optional<ItemDefinition.GoldPricing> gold, Price which) {
        if (gold.isEmpty()) {
            return "Not recorded";
        }
        Optional<java.util.OptionalLong> amount = switch (which) {
            case BASE -> Optional.of(gold.orElseThrow().basePrice());
            case TOTAL -> Optional.of(gold.orElseThrow().totalPrice());
            case SELL -> Optional.of(gold.orElseThrow().sellPrice());
        };
        return amount.orElseThrow().isPresent()
                ? HtmlComponents.integer(amount.orElseThrow().getAsLong())
                : "Not recorded";
    }

    private static String kda(Participant participant) {
        return participant.kills() + " / " + participant.deaths() + " / " + participant.assists();
    }

    private static String emptyLabel(String value) {
        if (value.isEmpty()) {
            return "Empty string";
        }
        return value.isBlank() ? "Whitespace only" : value;
    }

    private static String compactValue(Object value) {
        if (value == null) {
            return "Not recorded";
        }
        if (value instanceof Map<?, ?> map) {
            StringBuilder result = new StringBuilder();
            map.forEach((key, child) -> {
                if (result.length() > 0) {
                    result.append(" · ");
                }
                result.append(key).append(": ").append(compactValue(child));
            });
            return result.toString();
        }
        if (value instanceof Collection<?> collection) {
            return collection.stream().map(DomainPageRenderer::compactValue)
                    .reduce((left, right) -> left + ", " + right).orElse("No entries");
        }
        return String.valueOf(value);
    }

    private static void textField(StringBuilder html, Map<String, Object> fields, String key) {
        Object value = fields.get(key);
        HtmlComponents.text(html, value == null ? "—" : compactValue(value));
    }

    private static void tableStart(StringBuilder html, String... headers) {
        html.append("<div class=\"table-wrap\"><table><thead><tr>");
        for (String header : headers) {
            html.append("<th scope=\"col\">");
            HtmlComponents.text(html, header);
            html.append("</th>");
        }
        html.append("</tr></thead><tbody>");
    }

    private static void tableEnd(StringBuilder html) {
        html.append("</tbody></table></div>");
    }

    private static void renderPagination(StringBuilder html, Map<String, Object> inspection) {
        Object previous = inspection.get("previousUrl");
        Object next = inspection.get("nextUrl");
        if (previous == null && next == null) {
            return;
        }
        html.append("<nav class=\"pagination\" aria-label=\"Directory pages\">");
        if (previous instanceof String url) {
            HtmlComponents.link(html, url, "← Previous");
        } else {
            html.append("<span></span>");
        }
        if (next instanceof String url) {
            HtmlComponents.link(html, url, "Next →");
        }
        html.append("</nav>");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> memberInspection(Map<String, Object> inspection, String name) {
        Object members = inspection.get("members");
        if (members instanceof List<?> memberList) {
            for (Object value : memberList) {
                if (value instanceof Map<?, ?> member && name.equals(member.get("name"))) {
                    return (Map<String, Object>) member;
                }
            }
        }
        return Map.of();
    }

    private static <T> List<T> pageSlice(List<T> values, InspectionContext context) {
        int start = (int) Math.min(values.size(), (long) (context.page() - 1) * context.pageSize());
        int end = Math.min(values.size(), start + context.pageSize());
        return values.subList(start, end);
    }

    private static java.time.Instant matchInstant(Match match) {
        return match.gameStartTimestamp().or(() -> match.gameCreationTimestamp())
                .or(() -> match.gameEndTimestamp()).orElse(null);
    }

    private static void metric(StringBuilder html, String label, String value, String href) {
        html.append("<article class=\"metric-card\"><span class=\"metric-label\">");
        HtmlComponents.text(html, label);
        html.append("</span><strong class=\"metric-value\">");
        if (href != null) {
            HtmlComponents.link(html, href, value);
        } else {
            HtmlComponents.text(html, value);
        }
        html.append("</strong></article>");
    }

    private static void browseCard(StringBuilder html, String href, String title, String description) {
        html.append("<a class=\"browse-card\" href=\"");
        HtmlComponents.attribute(html, href);
        html.append("\"><strong>");
        HtmlComponents.text(html, title);
        html.append("</strong><span>");
        HtmlComponents.text(html, description);
        html.append("</span></a>");
    }

    private static void chip(StringBuilder html, String text) {
        html.append("<span class=\"badge\">");
        HtmlComponents.text(html, text);
        html.append("</span>");
    }

    private static boolean isDirectory(String path) {
        return path.equals("/players") || path.equals("/matches") || path.equals("/champions")
                || path.equals("/items") || path.equals("/runes") || path.equals("/datadragon/versions");
    }

    private enum Price {
        BASE,
        TOTAL,
        SELL
    }

    private record Breadcrumb(String label, String url) {
    }
}
