package com.angellight.leagueanalytics;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

/** Verifies that the application entry point starts and prints its status. */
public final class LeagueAnalyticsSmokeTest {
    private LeagueAnalyticsSmokeTest() {
    }

    public static void main(String[] args) {
        PrintStream console = System.out;
        ByteArrayOutputStream output = new ByteArrayOutputStream();

        try (PrintStream captured = new PrintStream(output, true, StandardCharsets.UTF_8)) {
            System.setOut(captured);
            LeagueAnalytics.main(new String[0]);
        } finally {
            System.setOut(console);
        }

        String status = output.toString(StandardCharsets.UTF_8).strip();
        if (!"League Analytics is ready.".equals(status)) {
            throw new AssertionError("Unexpected startup output: " + status);
        }
        System.out.println("Startup smoke test passed.");
    }
}
