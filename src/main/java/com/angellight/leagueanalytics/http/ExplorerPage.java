package com.angellight.leagueanalytics.http;

import java.util.Optional;

/** Holds the domain value and route metadata selected for one explorer page. */
record ExplorerPage(String title, String nodeName, Object value, String path, Optional<String> searchTerm) {
}
