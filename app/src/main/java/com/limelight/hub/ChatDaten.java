package com.limelight.hub;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Modell und Parser für die Chat-Antworten des Hub-Dienstes.
 * Bewusst ohne android.-Imports, damit die Klasse auf der JVM testbar ist.
 */
public final class ChatDaten {

    private ChatDaten() {
    }

    /** Kurzinfo zu einem Chat, wie in der Chat-Liste. */
    public static final class ChatKurz {
        public final String id;
        public final String titel;
        public final String geaendert;
        public final String letzte;

        public ChatKurz(String id, String titel, String geaendert, String letzte) {
            this.id = id;
            this.titel = titel;
            this.geaendert = geaendert;
            this.letzte = letzte;
        }
    }

    /** Eine Nachricht in einem Chat. rolle: "nutzer", "ki" oder "clear". */
    public static final class Nachricht {
        public final String rolle;
        public final String text;
        public final String zeit;

        public Nachricht(String rolle, String text, String zeit) {
            this.rolle = rolle;
            this.text = text;
            this.zeit = zeit;
        }
    }

    /** Status eines KI-Auftrags. antwort/fehler sind leer, bis der Auftrag fertig ist. */
    public static final class AuftragStatus {
        public final String status;
        public final String antwort;
        public final String fehler;

        public AuftragStatus(String status, String antwort, String fehler) {
            this.status = status;
            this.antwort = antwort;
            this.fehler = fehler;
        }
    }

    /** Liest die Chat-Liste aus `{"chats":[…]}`. Fehlende Felder werden leer. */
    public static List<ChatKurz> liste(JSONObject antwort) {
        List<ChatKurz> ergebnis = new ArrayList<>();
        JSONArray chats = antwort.optJSONArray("chats");
        if (chats == null) {
            return ergebnis;
        }
        for (int i = 0; i < chats.length(); i++) {
            JSONObject c = chats.optJSONObject(i);
            if (c == null) {
                continue;
            }
            ergebnis.add(new ChatKurz(
                    c.optString("id", ""),
                    c.optString("titel", ""),
                    c.optString("geaendert", ""),
                    c.optString("letzte", "")));
        }
        return ergebnis;
    }

    /** Liest die Nachrichten aus einem Chat-Objekt. Fehlende Felder werden leer. */
    public static List<Nachricht> nachrichten(JSONObject chat) {
        List<Nachricht> ergebnis = new ArrayList<>();
        JSONArray liste = chat.optJSONArray("nachrichten");
        if (liste == null) {
            return ergebnis;
        }
        for (int i = 0; i < liste.length(); i++) {
            JSONObject n = liste.optJSONObject(i);
            if (n == null) {
                continue;
            }
            ergebnis.add(new Nachricht(
                    n.optString("rolle", ""),
                    n.optString("text", ""),
                    n.optString("zeit", "")));
        }
        return ergebnis;
    }

    /** Liest den Auftrag-Status aus `{"status","antwort","fehler"}`. */
    public static AuftragStatus auftrag(JSONObject antwort) {
        return new AuftragStatus(
                antwort.optString("status", ""),
                antwort.optString("antwort", ""),
                antwort.optString("fehler", ""));
    }

    /**
     * Index der letzten `clear`-Nachricht oder -1, wenn es keine gibt.
     * Die App färbt alles davor anders und zeigt dort eine Trennlinie.
     */
    public static int letzterClearIndex(List<Nachricht> nachrichten) {
        int index = -1;
        for (int i = 0; i < nachrichten.size(); i++) {
            if ("clear".equals(nachrichten.get(i).rolle)) {
                index = i;
            }
        }
        return index;
    }
}
