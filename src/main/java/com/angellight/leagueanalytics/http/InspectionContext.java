package com.angellight.leagueanalytics.http;

import java.util.Objects;

/** Carries request-local pagination and URL information while building an inspection tree. */
record InspectionContext(int page, int pageSize, String pageBaseUrl, boolean api) {
    InspectionContext {
        if (page < 1 || pageSize < 1) {
            throw new IllegalArgumentException("Page and page size must be positive.");
        }
        Objects.requireNonNull(pageBaseUrl, "pageBaseUrl");
    }

    String pageUrl(int targetPage) {
        return pageBaseUrl + (pageBaseUrl.contains("?") ? "&" : "?") + "page=" + targetPage;
    }
}
