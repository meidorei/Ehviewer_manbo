package com.hippo.ehviewer.client.parser;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class EhHomeParserTest {
    private static long resetCost(String quota) throws Exception {
        String body = "<div class='homebox'>" + quota + "</div><div class='homebox'></div>"
                + "<div class='homebox'><table><tr><td>1</td></tr><tr><td>2</td></tr>"
                + "<tr><td>3</td></tr><tr><td>4</td></tr></table></div><div class='homebox'></div>"
                + "<div class='homebox'><div><table><tr><td>Power</td><td>0</td></tr></table></div></div>";
        return EhHomeParser.parse(body).resetCost();
    }

    private static String accountQuota(String cost) {
        return "<p>You are currently at <strong>10</strong> towards your account limit of "
                + "<strong>100</strong>.</p><p>You can reset your image quota by spending "
                + "<strong>" + cost + "</strong> GP.</p>";
    }

    @Test public void missingOrUnparseableCostIsUnknown() throws Exception {
        assertEquals(-1, EhHomeParser.parse("<html></html>").resetCost());
        assertEquals(-1, resetCost("<p>Unknown quota</p>"));
        assertEquals(-1, resetCost(accountQuota("unknown")));
    }

    @Test public void explicitZeroAndPositivePricesStayDistinct() throws Exception {
        assertEquals(0, resetCost(accountQuota("0")));
        assertEquals(1234, resetCost(accountQuota("1,234")));
        assertEquals(45, resetCost("<p>You are currently at <strong>10</strong> towards a limit of "
                + "<strong>100</strong>.</p><p>Reset Cost: <strong>45</strong> GP</p>"));
    }
}
