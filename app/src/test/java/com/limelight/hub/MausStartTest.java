package com.limelight.hub;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class MausStartTest {
    @Test public void nullGibtTouchpad() {
        assertEquals(2, MausStart.startModus(null));
    }
    @Test public void alterWertGibtTouchpad() {
        assertEquals(2, MausStart.startModus("0"));
    }
    @Test public void touchpadWertGibtTouchpad() {
        assertEquals(2, MausStart.startModus("2"));
    }
    @Test public void ungueltigerWertGibtTouchpad() {
        assertEquals(2, MausStart.startModus("x"));
    }
}
