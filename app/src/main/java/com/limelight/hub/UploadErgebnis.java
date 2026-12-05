package com.limelight.hub;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Antwort des PC-Dienstes auf POST /datei.
 * Einzeldatei: {"ok":true,"name":"a.pdf"}
 * ZIP: {"ok":true,"name":"a.pdf","namen":["a.pdf","b.jpg"],"uebersprungen":["c.txt"]}
 */
public final class UploadErgebnis {

    /** Erster abgelegter Name (bei ZIP der erste aus {@link #namen}). */
    public final String name;
    /** Alle abgelegten Namen; bei Einzeldatei nur {@link #name}. Nie null. */
    public final List<String> namen;
    /** Aus einem ZIP übersprungene Dateien. Nie null. */
    public final List<String> uebersprungen;

    private final boolean zip;

    private UploadErgebnis(String name, List<String> namen, List<String> uebersprungen, boolean zip) {
        this.name = name;
        this.namen = Collections.unmodifiableList(namen);
        this.uebersprungen = Collections.unmodifiableList(uebersprungen);
        this.zip = zip;
    }

    /** Liest die Antwort; fehlende Felder werden leer, nie null. */
    public static UploadErgebnis aus(JSONObject json) {
        String name = json == null ? "" : json.optString("name", "");
        JSONArray namenJson = json == null ? null : json.optJSONArray("namen");
        boolean zip = namenJson != null;

        List<String> namen = new ArrayList<>();
        if (namenJson != null) {
            for (int i = 0; i < namenJson.length(); i++) {
                String n = namenJson.optString(i, null);
                if (n != null) {
                    namen.add(n);
                }
            }
        } else if (!name.isEmpty()) {
            namen.add(name);
        }
        if (name.isEmpty() && !namen.isEmpty()) {
            name = namen.get(0);
        }

        List<String> uebersprungen = new ArrayList<>();
        JSONArray uebJson = json == null ? null : json.optJSONArray("uebersprungen");
        if (uebJson != null) {
            for (int i = 0; i < uebJson.length(); i++) {
                String n = uebJson.optString(i, null);
                if (n != null) {
                    uebersprungen.add(n);
                }
            }
        }
        return new UploadErgebnis(name, namen, uebersprungen, zip);
    }

    /** true, wenn der PC die Antwort für ein ZIP geschickt hat (Feld „namen“ vorhanden). */
    public boolean warZip() {
        return zip;
    }
}
