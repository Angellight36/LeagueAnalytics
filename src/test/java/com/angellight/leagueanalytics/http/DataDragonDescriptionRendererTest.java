package com.angellight.leagueanalytics.http;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies that Data Dragon formatting remains useful without accepting arbitrary markup. */
public final class DataDragonDescriptionRendererTest {
    @Test
    void keepsSupportedFormattingAndEscapesUntrustedMarkup() {
        StringBuilder html = new StringBuilder();

        DataDragonDescriptionRenderer.render(html,
                "<mainText><b>Damage</b> &amp; <span style='color:red' onclick='run()'>slow</span>"
                        + "</mainText><script>alert(1)</script><img src=x onerror=run()>");

        String rendered = html.toString();
        assertTrue(rendered.contains("<span><strong>Damage</strong> &amp; <span>slow</span></span>"));
        assertTrue(rendered.contains("&lt;script&gt;alert(1)&lt;/script&gt;"));
        assertTrue(rendered.contains("&lt;img src=x onerror=run()&gt;"));
        assertFalse(rendered.contains("<script>"));
        assertFalse(rendered.contains("<img"));
        assertFalse(rendered.contains("onclick="));
        assertFalse(rendered.contains("style="));
    }
}
