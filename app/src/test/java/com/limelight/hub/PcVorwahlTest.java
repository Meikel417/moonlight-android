package com.limelight.hub;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class PcVorwahlTest {

    static class Pc {
        final String name;
        final boolean an;

        Pc(String name, boolean an) {
            this.name = name;
            this.an = an;
        }

        @Override
        public String toString() {
            return name;
        }
    }

    private static final PcVorwahl.Online<Pc> ONLINE = pc -> pc.an;

    private static List<Pc> liste(Pc... pcs) {
        return Arrays.asList(pcs);
    }

    // ---------------------------------------------------------------- antippen

    @Test public void antippenLeer() {
        PcVorwahl.Ergebnis<Pc> e = PcVorwahl.antippen(Collections.<Pc>emptyList(), ONLINE);
        assertNull(e.direkt);
        assertTrue(e.auswahl.isEmpty());
    }

    @Test public void antippenEinPcOffline() {
        Pc a = new Pc("A", false);
        PcVorwahl.Ergebnis<Pc> e = PcVorwahl.antippen(liste(a), ONLINE);
        assertEquals(a, e.direkt);
        assertTrue(e.auswahl.isEmpty());
    }

    @Test public void antippenEinVonZweiOnline() {
        Pc a = new Pc("A", false);
        Pc b = new Pc("B", true);
        PcVorwahl.Ergebnis<Pc> e = PcVorwahl.antippen(liste(a, b), ONLINE);
        assertEquals(b, e.direkt);
        assertTrue(e.auswahl.isEmpty());
    }

    @Test public void antippenZweiVonDreiOnline() {
        Pc a = new Pc("A", true);
        Pc b = new Pc("B", false);
        Pc c = new Pc("C", true);
        PcVorwahl.Ergebnis<Pc> e = PcVorwahl.antippen(liste(a, b, c), ONLINE);
        assertNull(e.direkt);
        assertEquals(Arrays.asList(a, c), e.auswahl);
    }

    @Test public void antippenKeinerVonZweiOnline() {
        Pc a = new Pc("A", false);
        Pc b = new Pc("B", false);
        PcVorwahl.Ergebnis<Pc> e = PcVorwahl.antippen(liste(a, b), ONLINE);
        assertNull(e.direkt);
        assertEquals(Arrays.asList(a, b), e.auswahl);
    }

    // ---------------------------------------------------------------- andere

    @Test public void andereEinVonZweiOnlineGibtAnderen() {
        Pc a = new Pc("A", true);
        Pc b = new Pc("B", false);
        PcVorwahl.Ergebnis<Pc> e = PcVorwahl.andere(liste(a, b), ONLINE);
        assertEquals(b, e.direkt);
        assertTrue(e.auswahl.isEmpty());
    }

    @Test public void andereEinVonDreiOnlineGibtZweiZurAuswahl() {
        Pc a = new Pc("A", true);
        Pc b = new Pc("B", false);
        Pc c = new Pc("C", false);
        PcVorwahl.Ergebnis<Pc> e = PcVorwahl.andere(liste(a, b, c), ONLINE);
        assertNull(e.direkt);
        assertEquals(Arrays.asList(b, c), e.auswahl);
    }

    @Test public void andereKeinOnlineGibtAlle() {
        Pc a = new Pc("A", false);
        Pc b = new Pc("B", false);
        PcVorwahl.Ergebnis<Pc> e = PcVorwahl.andere(liste(a, b), ONLINE);
        assertNull(e.direkt);
        assertEquals(Arrays.asList(a, b), e.auswahl);
    }

    @Test public void andereNurEinPcOnlineLeer() {
        Pc a = new Pc("A", true);
        PcVorwahl.Ergebnis<Pc> e = PcVorwahl.andere(liste(a), ONLINE);
        assertNull(e.direkt);
        assertTrue(e.auswahl.isEmpty());
    }
}
