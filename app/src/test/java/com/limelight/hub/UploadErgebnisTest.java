package com.limelight.hub;

import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class UploadErgebnisTest {

    private static JSONObject o(String roh) throws Exception {
        return new JSONObject(roh);
    }

    @Test
    public void einzeldateiAntwort() throws Exception {
        UploadErgebnis e = UploadErgebnis.aus(o("{\"ok\":true,\"name\":\"a.pdf\"}"));
        assertEquals("a.pdf", e.name);
        assertEquals(1, e.namen.size());
        assertEquals("a.pdf", e.namen.get(0));
        assertTrue(e.uebersprungen.isEmpty());
        assertFalse(e.warZip());
    }

    @Test
    public void zipAntwort() throws Exception {
        UploadErgebnis e = UploadErgebnis.aus(o(
                "{\"ok\":true,\"name\":\"a.pdf\",\"namen\":[\"a.pdf\",\"b.jpg\"],\"uebersprungen\":[\"c.txt\"]}"));
        assertEquals("a.pdf", e.name);
        assertEquals(2, e.namen.size());
        assertEquals("a.pdf", e.namen.get(0));
        assertEquals("b.jpg", e.namen.get(1));
        assertEquals(1, e.uebersprungen.size());
        assertEquals("c.txt", e.uebersprungen.get(0));
        assertTrue(e.warZip());
    }

    @Test
    public void zipOhneUebersprungen() throws Exception {
        UploadErgebnis e = UploadErgebnis.aus(o(
                "{\"ok\":true,\"name\":\"a.pdf\",\"namen\":[\"a.pdf\"],\"uebersprungen\":[]}"));
        assertEquals(1, e.namen.size());
        assertTrue(e.uebersprungen.isEmpty());
        assertTrue(e.warZip());
    }

    @Test
    public void zipOhneUebersprungenFeld() throws Exception {
        UploadErgebnis e = UploadErgebnis.aus(o("{\"ok\":true,\"name\":\"a.pdf\",\"namen\":[\"a.pdf\"]}"));
        assertNotNull(e.uebersprungen);
        assertTrue(e.uebersprungen.isEmpty());
        assertTrue(e.warZip());
    }

    @Test
    public void fehlendeFelderSindLeerNichtNull() throws Exception {
        UploadErgebnis e = UploadErgebnis.aus(o("{\"ok\":true}"));
        assertEquals("", e.name);
        assertNotNull(e.namen);
        assertTrue(e.namen.isEmpty());
        assertNotNull(e.uebersprungen);
        assertTrue(e.uebersprungen.isEmpty());
        assertFalse(e.warZip());
    }

    @Test
    public void leeresJsonIstNichtNull() throws Exception {
        UploadErgebnis e = UploadErgebnis.aus(o("{}"));
        assertNotNull(e.namen);
        assertNotNull(e.uebersprungen);
        assertEquals("", e.name);
    }
}
