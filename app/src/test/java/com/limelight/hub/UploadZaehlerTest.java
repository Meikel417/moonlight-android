package com.limelight.hub;

import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class UploadZaehlerTest {

    private static UploadErgebnis ergebnis(String json) throws Exception {
        return UploadErgebnis.aus(new JSONObject(json));
    }

    @Test
    public void gesamtProzentBeiDreiDateien() throws Exception {
        UploadZaehler z = new UploadZaehler(3);
        z.starteDatei(2, "b.pdf");
        z.prozent(50);
        assertEquals(50, z.gesamtProzent());
    }

    @Test
    public void gesamtProzentStartUndEnde() throws Exception {
        UploadZaehler z = new UploadZaehler(2);
        z.starteDatei(1, "a.pdf");
        z.prozent(0);
        assertEquals(0, z.gesamtProzent());
        z.prozent(100);
        assertEquals(50, z.gesamtProzent());
        z.starteDatei(2, "b.pdf");
        z.prozent(100);
        assertEquals(100, z.gesamtProzent());
    }

    @Test
    public void gesamtProzentBeiNullDateien() {
        assertEquals(100, new UploadZaehler(0).gesamtProzent());
    }

    @Test
    public void zipZaehltUeberZweiZips() throws Exception {
        UploadZaehler z = new UploadZaehler(2);
        z.starteDatei(1, "a.zip");
        z.erfolg("a.zip", ergebnis(
                "{\"ok\":true,\"name\":\"a.pdf\",\"namen\":[\"a.pdf\",\"b.jpg\"],\"uebersprungen\":[\"c.txt\"]}"), true);
        z.starteDatei(2, "b.zip");
        z.erfolg("b.zip", ergebnis(
                "{\"ok\":true,\"name\":\"d.pdf\",\"namen\":[\"d.pdf\"],\"uebersprungen\":[\"e.txt\",\"f.txt\"]}"), true);

        assertEquals(2, z.gesendet());
        assertEquals(2, z.zipAnzahl());
        assertEquals(3, z.zipAbgelegt());
        assertEquals(3, z.zipUebersprungen());
    }

    @Test
    public void einzeldateiZaehltNichtAlsZip() throws Exception {
        UploadZaehler z = new UploadZaehler(1);
        z.erfolg("a.pdf", ergebnis("{\"ok\":true,\"name\":\"a.pdf\"}"), false);
        assertEquals(1, z.gesendet());
        assertEquals(0, z.zipAnzahl());
    }

    @Test
    public void fehlerUndUebersprungeneGetrennt() {
        UploadZaehler z = new UploadZaehler(3);
        z.fehler("x.pdf", "Netz weg");
        z.uebersprungen("y.exe");
        z.fehler("z.pdf", "PC-Fehler");

        assertEquals(Arrays.asList("x.pdf", "z.pdf"), z.fehlgeschlagen());
        assertEquals(Arrays.asList("y.exe"), z.uebersprungenListe());
        assertEquals("PC-Fehler", z.letzterFehler());
        assertEquals(0, z.gesendet());
    }

    @Test
    public void letzterFehlerIstNullOhneFehler() {
        assertNull(new UploadZaehler(1).letzterFehler());
    }

    @Test
    public void kopienSindUnabhaengig() {
        UploadZaehler z = new UploadZaehler(2);
        z.fehler("x.pdf", "Grund");
        z.uebersprungen("y.exe");

        List<String> f = z.fehlgeschlagen();
        List<String> u = z.uebersprungenListe();
        f.add("manuell");
        u.clear();

        assertEquals(Arrays.asList("x.pdf"), z.fehlgeschlagen());
        assertEquals(Arrays.asList("y.exe"), z.uebersprungenListe());
        assertTrue(!z.fehlgeschlagen().contains("manuell"));
    }

    @Test
    public void fertigFlag() {
        UploadZaehler z = new UploadZaehler(1);
        assertFalse(z.fertig());
        z.setzeFertig();
        assertTrue(z.fertig());
    }
}
