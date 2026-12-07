package com.limelight.hub;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class HaWeckenTest {

    // ---------------------------------------------------------------- fehlendeEinstellung

    @Test
    public void fehlendeEinstellungBeidesOk() {
        assertNull(HaWecken.fehlendeEinstellung("http://192.168.68.111:8123", "token123"));
    }

    @Test
    public void fehlendeEinstellungLeerzeichenOk() {
        assertNull(HaWecken.fehlendeEinstellung("  http://192.168.68.111:8123  ", "  token123  "));
    }

    @Test
    public void fehlendeEinstellungUrlLeer() {
        assertEquals("url", HaWecken.fehlendeEinstellung("", "token123"));
        assertEquals("url", HaWecken.fehlendeEinstellung("   ", "token123"));
        assertEquals("url", HaWecken.fehlendeEinstellung(null, "token123"));
    }

    @Test
    public void fehlendeEinstellungTokenLeer() {
        assertEquals("token", HaWecken.fehlendeEinstellung("http://192.168.68.111:8123", ""));
        assertEquals("token", HaWecken.fehlendeEinstellung("http://192.168.68.111:8123", "   "));
        assertEquals("token", HaWecken.fehlendeEinstellung("http://192.168.68.111:8123", null));
    }

    @Test
    public void fehlendeEinstellungBeidesLeerUrlZuerst() {
        assertEquals("url", HaWecken.fehlendeEinstellung("", ""));
        assertEquals("url", HaWecken.fehlendeEinstellung(null, null));
    }

    // ---------------------------------------------------------------- dienstUrl

    @Test
    public void dienstUrlMitSchema() {
        assertEquals("http://192.168.68.111:8123/api/services/script/turn_on",
                HaWecken.dienstUrl("http://192.168.68.111:8123"));
    }

    @Test
    public void dienstUrlHttpsBleibt() {
        assertEquals("https://ha.example/api/services/script/turn_on",
                HaWecken.dienstUrl("https://ha.example"));
    }

    @Test
    public void dienstUrlOhneSchema() {
        assertEquals("http://192.168.68.111:8123/api/services/script/turn_on",
                HaWecken.dienstUrl("192.168.68.111:8123"));
    }

    @Test
    public void dienstUrlMitAbschliessendemSlash() {
        assertEquals("http://192.168.68.111:8123/api/services/script/turn_on",
                HaWecken.dienstUrl("http://192.168.68.111:8123/"));
        assertEquals("http://192.168.68.111:8123/api/services/script/turn_on",
                HaWecken.dienstUrl("192.168.68.111:8123/"));
    }

    @Test
    public void dienstUrlMitLeerzeichen() {
        assertEquals("http://192.168.68.111:8123/api/services/script/turn_on",
                HaWecken.dienstUrl(" 192.168.68.111:8123/ "));
        assertEquals("https://ha.example/api/services/script/turn_on",
                HaWecken.dienstUrl("  https://ha.example/  "));
    }

    @Test
    public void dienstUrlMehrereAbschliessendeSlash() {
        assertEquals("http://192.168.68.111:8123/api/services/script/turn_on",
                HaWecken.dienstUrl("http://192.168.68.111:8123///"));
    }

    // ---------------------------------------------------------------- koerper

    @Test
    public void koerperExakt() {
        assertEquals("{\"entity_id\":\"script.amd_pc_wecken\"}", HaWecken.koerper());
    }

    // ---------------------------------------------------------------- deuteAntwort

    @Test
    public void deuteAntwortOk() {
        assertNull(HaWecken.deuteAntwort(200));
        assertNull(HaWecken.deuteAntwort(201));
    }

    @Test
    public void deuteAntwortToken() {
        assertEquals("token", HaWecken.deuteAntwort(401));
        assertEquals("token", HaWecken.deuteAntwort(403));
    }

    @Test
    public void deuteAntwortSkript() {
        assertEquals("skript", HaWecken.deuteAntwort(404));
    }

    @Test
    public void deuteAntwortFehler() {
        assertEquals("fehler", HaWecken.deuteAntwort(500));
        assertEquals("fehler", HaWecken.deuteAntwort(0));
        assertEquals("fehler", HaWecken.deuteAntwort(503));
    }
}
