package com.angellight.leagueanalytics.http;

/** Describes a client request that is invalid or addresses an object that does not exist. */
final class ExplorerRequestException extends Exception {
    private final int statusCode;

    ExplorerRequestException(int statusCode, String message) {
        super(message);
        this.statusCode = statusCode;
    }

    int statusCode() {
        return statusCode;
    }
}
