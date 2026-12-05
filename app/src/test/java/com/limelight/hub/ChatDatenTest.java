package com.limelight.hub;

import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;

public class ChatDatenTest {

    private static JSONObject o(String roh) throws Exception {
        return new JSONObject(roh);
    }

    @Test
    public void listeParsen() throws Exception {
        List<ChatDaten.ChatKurz> liste = ChatDaten.liste(o(
                "{\"chats\":[{\"id\":\"a1\",\"titel\":\"Erster\",\"geaendert\":\"2026-12-05T10:00:00\",\"letzte\":\"Hallo\"},"
                        + "{\"id\":\"b2\",\"titel\":\"Zweiter\",\"geaendert\":\"2026-12-04T09:00:00\",\"letzte\":\"\"}]}"));
        assertEquals(2, liste.size());
        assertEquals("a1", liste.get(0).id);
        assertEquals("Erster", liste.get(0).titel);
        assertEquals("2026-12-05T10:00:00", liste.get(0).geaendert);
        assertEquals("Hallo", liste.get(0).letzte);
        assertEquals("b2", liste.get(1).id);
        assertEquals("", liste.get(1).letzte);
    }

    @Test
    public void leereListe() throws Exception {
        assertEquals(0, ChatDaten.liste(o("{\"chats\":[]}")).size());
        assertEquals(0, ChatDaten.liste(o("{}")).size());
        assertEquals(0, ChatDaten.liste(o("{\"chats\":null}")).size());
    }

    @Test
    public void listeMitFehlendenFeldern() throws Exception {
        List<ChatDaten.ChatKurz> liste = ChatDaten.liste(o(
                "{\"chats\":[{\"id\":\"c3\"},{\"titel\":\"Nur Titel\"},{}]}"));
        assertEquals(3, liste.size());
        assertEquals("c3", liste.get(0).id);
        assertEquals("", liste.get(0).titel);
        assertEquals("", liste.get(0).geaendert);
        assertEquals("", liste.get(0).letzte);
        assertEquals("", liste.get(1).id);
        assertEquals("Nur Titel", liste.get(1).titel);
        assertEquals("", liste.get(2).id);
        assertEquals("", liste.get(2).titel);
    }

    @Test
    public void nachrichtenOhneClear() throws Exception {
        List<ChatDaten.Nachricht> n = ChatDaten.nachrichten(o(
                "{\"nachrichten\":[{\"rolle\":\"nutzer\",\"text\":\"Hi\",\"zeit\":\"2026-12-05T10:00:00\"},"
                        + "{\"rolle\":\"ki\",\"text\":\"Hallo!\",\"zeit\":\"2026-12-05T10:00:01\"}]}"));
        assertEquals(2, n.size());
        assertEquals("nutzer", n.get(0).rolle);
        assertEquals("Hi", n.get(0).text);
        assertEquals("ki", n.get(1).rolle);
        assertEquals(-1, ChatDaten.letzterClearIndex(n));
    }

    @Test
    public void nachrichtenMitEinemClear() throws Exception {
        List<ChatDaten.Nachricht> n = ChatDaten.nachrichten(o(
                "{\"nachrichten\":[{\"rolle\":\"nutzer\",\"text\":\"Alt\",\"zeit\":\"\"},"
                        + "{\"rolle\":\"clear\",\"text\":\"\",\"zeit\":\"2026-12-05T11:00:00\"},"
                        + "{\"rolle\":\"nutzer\",\"text\":\"Neu\",\"zeit\":\"\"}]}"));
        assertEquals(3, n.size());
        assertEquals(1, ChatDaten.letzterClearIndex(n));
    }

    @Test
    public void nachrichtenMitZweiClears() throws Exception {
        List<ChatDaten.Nachricht> n = ChatDaten.nachrichten(o(
                "{\"nachrichten\":[{\"rolle\":\"clear\",\"text\":\"\",\"zeit\":\"\"},"
                        + "{\"rolle\":\"nutzer\",\"text\":\"Zwischen\",\"zeit\":\"\"},"
                        + "{\"rolle\":\"clear\",\"text\":\"\",\"zeit\":\"\"}]}"));
        assertEquals(3, n.size());
        assertEquals(2, ChatDaten.letzterClearIndex(n));
    }

    @Test
    public void nachrichtenFehlendeFelderUndLeereListe() throws Exception {
        List<ChatDaten.Nachricht> n = ChatDaten.nachrichten(o(
                "{\"nachrichten\":[{\"rolle\":\"ki\"},{},null]}"));
        assertEquals(2, n.size());
        assertEquals("ki", n.get(0).rolle);
        assertEquals("", n.get(0).text);
        assertEquals("", n.get(0).zeit);
        assertEquals("", n.get(1).rolle);
        assertEquals(0, ChatDaten.nachrichten(o("{}")).size());
        assertEquals(-1, ChatDaten.letzterClearIndex(new ArrayList<ChatDaten.Nachricht>()));
    }

    @Test
    public void auftragLaeuft() throws Exception {
        ChatDaten.AuftragStatus a = ChatDaten.auftrag(o(
                "{\"status\":\"laeuft\",\"sitzung\":\"hub-x-0\",\"antwort\":null,\"fehler\":null}"));
        assertEquals("laeuft", a.status);
        assertEquals("", a.antwort);
        assertEquals("", a.fehler);
    }

    @Test
    public void auftragFertig() throws Exception {
        ChatDaten.AuftragStatus a = ChatDaten.auftrag(o(
                "{\"status\":\"fertig\",\"sitzung\":\"hub-x-0\",\"antwort\":\"Alles klar\",\"fehler\":null}"));
        assertEquals("fertig", a.status);
        assertEquals("Alles klar", a.antwort);
        assertEquals("", a.fehler);
    }

    @Test
    public void auftragFehler() throws Exception {
        ChatDaten.AuftragStatus a = ChatDaten.auftrag(o(
                "{\"status\":\"fehler\",\"sitzung\":\"hub-x-0\",\"antwort\":null,\"fehler\":\"Befehl fehlt\"}"));
        assertEquals("fehler", a.status);
        assertEquals("", a.antwort);
        assertEquals("Befehl fehlt", a.fehler);
    }

    @Test
    public void auftragOhneFelder() throws Exception {
        ChatDaten.AuftragStatus a = ChatDaten.auftrag(o("{}"));
        assertEquals("", a.status);
        assertEquals("", a.antwort);
        assertEquals("", a.fehler);
    }
}
