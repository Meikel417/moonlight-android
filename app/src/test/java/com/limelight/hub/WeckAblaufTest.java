package com.limelight.hub;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class WeckAblaufTest {

    // ---------------------------------------------------------------- naechster: Regel 1

    @Test
    public void zielOnlineVerbindet() {
        assertEquals(WeckAblauf.Schritt.VERBINDEN,
                WeckAblauf.naechster(true, false, false, false, false, 0, 0));
    }

    @Test
    public void zielOnlineSchlaegtAlles() {
        // Zielrechner online, auch mit laufendem Partner, Winboot und Zeitüberschreitung
        assertEquals(WeckAblauf.Schritt.VERBINDEN,
                WeckAblauf.naechster(true, true, true, true, true, 9999, 9999));
    }

    // ---------------------------------------------------------------- naechster: Regel 2

    @Test
    public void winbootGesendetWartet() {
        assertEquals(WeckAblauf.Schritt.WARTEN,
                WeckAblauf.naechster(false, false, false, true, true, 0, 0));
    }

    @Test
    public void winbootGrenze300WartetNoch() {
        assertEquals(WeckAblauf.Schritt.WARTEN,
                WeckAblauf.naechster(false, false, false, true, true, 0, 300));
    }

    @Test
    public void winbootGrenze301ZeitUm() {
        assertEquals(WeckAblauf.Schritt.ZEIT_UM,
                WeckAblauf.naechster(false, false, false, true, true, 0, 301));
    }

    @Test
    public void winbootGesendetUndPartnerLaeuftWartetNichtWinboot() {
        assertEquals(WeckAblauf.Schritt.WARTEN,
                WeckAblauf.naechster(false, true, true, true, true, 0, 10));
    }

    // ---------------------------------------------------------------- naechster: Regel 3

    @Test
    public void partnerLaeuftOhneWinbootFaehigkeit() {
        assertEquals(WeckAblauf.Schritt.PARTNER_LAEUFT,
                WeckAblauf.naechster(false, true, false, false, false, 0, 0));
    }

    @Test
    public void partnerLaeuftMitWinbootNichtGeweckt() {
        assertEquals(WeckAblauf.Schritt.FRAGE_WINBOOT,
                WeckAblauf.naechster(false, true, true, false, false, 0, 0));
    }

    @Test
    public void partnerLaeuftMitWinbootGeweckt() {
        assertEquals(WeckAblauf.Schritt.WINBOOT,
                WeckAblauf.naechster(false, true, true, true, false, 0, 0));
    }

    // ---------------------------------------------------------------- naechster: Regel 4

    @Test
    public void nichtGewecktWeckt() {
        assertEquals(WeckAblauf.Schritt.WECKEN,
                WeckAblauf.naechster(false, false, false, false, false, 0, 0));
    }

    // ---------------------------------------------------------------- naechster: Regel 5

    @Test
    public void geweckt240WartetNoch() {
        assertEquals(WeckAblauf.Schritt.WARTEN,
                WeckAblauf.naechster(false, false, false, true, false, 240, 0));
    }

    @Test
    public void geweckt241ZeitUm() {
        assertEquals(WeckAblauf.Schritt.ZEIT_UM,
                WeckAblauf.naechster(false, false, false, true, false, 241, 0));
    }

    @Test
    public void geweckt0Wartet() {
        assertEquals(WeckAblauf.Schritt.WARTEN,
                WeckAblauf.naechster(false, false, false, true, false, 0, 0));
    }

    // ---------------------------------------------------------------- gleicheMac

    @Test
    public void gleicheMacGleich() {
        assertTrue(WeckAblauf.gleicheMac("AA:BB:CC:DD:EE:FF", "AA:BB:CC:DD:EE:FF"));
    }

    @Test
    public void gleicheMacNullFalsch() {
        assertFalse(WeckAblauf.gleicheMac(null, "AA:BB:CC:DD:EE:FF"));
        assertFalse(WeckAblauf.gleicheMac("AA:BB:CC:DD:EE:FF", null));
        assertFalse(WeckAblauf.gleicheMac(null, null));
    }

    @Test
    public void gleicheMacLeerFalsch() {
        assertFalse(WeckAblauf.gleicheMac("", "AA:BB:CC:DD:EE:FF"));
        assertFalse(WeckAblauf.gleicheMac("AA:BB:CC:DD:EE:FF", "   "));
        assertFalse(WeckAblauf.gleicheMac("", ""));
    }

    @Test
    public void gleicheMacNullMacFalsch() {
        assertFalse(WeckAblauf.gleicheMac("00:00:00:00:00:00", "00:00:00:00:00:00"));
        assertFalse(WeckAblauf.gleicheMac("00:00:00:00:00:00", "00-00-00-00-00-00"));
    }

    @Test
    public void gleicheMacGrossKleinEgal() {
        assertTrue(WeckAblauf.gleicheMac("aa:bb:cc:dd:ee:ff", "AA:BB:CC:DD:EE:FF"));
    }

    @Test
    public void gleicheMacBindestrichUndDoppelpunktGleichwertig() {
        assertTrue(WeckAblauf.gleicheMac("AA-BB-CC-DD-EE-FF", "AA:BB:CC:DD:EE:FF"));
        assertTrue(WeckAblauf.gleicheMac("aa-bb-cc-dd-ee-ff", "AA:BB:CC:DD:EE:FF"));
    }

    @Test
    public void gleicheMacVerschiedenFalsch() {
        assertFalse(WeckAblauf.gleicheMac("AA:BB:CC:DD:EE:FF", "AA:BB:CC:DD:EE:00"));
    }
}
