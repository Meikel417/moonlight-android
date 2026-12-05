package com.limelight.hub;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Reine Parser für die drei Hub-Listen (Ablage, Papierkorb, Dokumente) – ohne Android.
 * Die Felder kommen aus dem Hub-Dienst (verarbeite.py / mail_dokumente.py), siehe
 * NOTIZ-HERMES.md.
 */
public final class AblageDaten {

    /** JJJJ-MM-TT, z. B. 2026-12-05. */
    private static final Pattern DATUM = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

    private AblageDaten() {
    }

    /** Ein wartendes Dokument aus {@code GET /ablage}. */
    public static class AblageEintrag {
        public final String id;
        public final String vorschlag;
        public final String ki;
        public final List<String> hinweise;
        public final String quelle;
        public final String originalname;
        public final String erstellt;

        public AblageEintrag(String id, String vorschlag, String ki, List<String> hinweise,
                             String quelle, String originalname, String erstellt) {
            this.id = id;
            this.vorschlag = vorschlag;
            this.ki = ki;
            this.hinweise = hinweise;
            this.quelle = quelle;
            this.originalname = originalname;
            this.erstellt = erstellt;
        }
    }

    /** Eine Mail aus dem Papierkorb aus {@code GET /papierkorb}. */
    public static class PapierkorbEintrag {
        public final String id;
        public final String konto;
        public final String datum;
        public final String absender;
        public final String betreff;
        public final String dokument;
        /** true = abgelegt, false = noch nicht, null = unklar (z. B. Netzlaufwerk weg). */
        public final Boolean abgelegt;

        public PapierkorbEintrag(String id, String konto, String datum, String absender,
                                 String betreff, String dokument, Boolean abgelegt) {
            this.id = id;
            this.konto = konto;
            this.datum = datum;
            this.absender = absender;
            this.betreff = betreff;
            this.dokument = dokument;
            this.abgelegt = abgelegt;
        }
    }

    /** Eine Datei aus {@code GET /dokumente}. */
    public static class DokumentDatei {
        public final String name;
        public final long groesse;
        public final String geaendert;

        public DokumentDatei(String name, long groesse, String geaendert) {
            this.name = name;
            this.groesse = groesse;
            this.geaendert = geaendert;
        }
    }

    /** Ergebnis von {@link #zerlege(String)}: Absender, Grund, Datum. */
    public static class Dokumentname {
        public final String absender;
        public final String grund;
        public final String datum;

        public Dokumentname(String absender, String grund, String datum) {
            this.absender = absender;
            this.grund = grund;
            this.datum = datum;
        }
    }

    /**
     * Zerlegt einen abgelegten Dateinamen {@code JJJJ-MM-TT_Absender_Grund.pdf}.
     * Nur an den ersten zwei Unterstrichen trennen – Unterstriche im Grund bleiben.
     * Die Endung wird entfernt. Passt das Muster nicht, ist Absender der ganze Name
     * ohne Endung und Datum/Grund leer.
     */
    public static Dokumentname zerlege(String dateiname) {
        if (dateiname == null) {
            return new Dokumentname("", "", "");
        }
        String name = dateiname.trim();
        // Ein Punkt ganz am Anfang ist keine Endung („.pdf“ bleibt „.pdf“).
        if (name.startsWith(".")) {
            name = name.substring(1);
        }
        int schlussschlag = name.lastIndexOf('.');
        if (schlussschlag > 0) {
            name = name.substring(0, schlussschlag);
        }
        if (name.isEmpty()) {
            return new Dokumentname("", "", "");
        }
        int erstes = name.indexOf('_');
        int zweites = erstes >= 0 ? name.indexOf('_', erstes + 1) : -1;
        if (erstes < 0 || zweites <= erstes) {
            return new Dokumentname(name, "", "");
        }
        String datum = name.substring(0, erstes);
        if (!DATUM.matcher(datum).matches()) {
            return new Dokumentname(name, "", "");
        }
        String absender = name.substring(erstes + 1, zweites);
        String grund = name.substring(zweites + 1);
        return new Dokumentname(absender, grund, datum);
    }

    /**
     * Parse {@code GET /ablage} → Liste der wartenden Dokumente.
     * Hülle: {@code {"eintraege":[…]}}; einzelne fehlende Felder werden leer gelassen.
     */
    public static List<AblageEintrag> ablagesParsen(String json) {
        List<AblageEintrag> liste = new ArrayList<>();
        if (json == null) {
            return liste;
        }
        try {
            JSONObject wuerfel = new JSONObject(json);
            JSONArray eintraege = wuerfel.optJSONArray("eintraege");
            if (eintraege == null) {
                return liste;
            }
            for (int i = 0; i < eintraege.length(); i++) {
                JSONObject e = eintraege.optJSONObject(i);
                if (e == null) {
                    continue;
                }
                List<String> hinweise = new ArrayList<>();
                JSONArray hinweisListe = e.optJSONArray("hinweise");
                if (hinweisListe != null) {
                    for (int j = 0; j < hinweisListe.length(); j++) {
                        String hinweis = hinweisListe.optString(j, null);
                        if (hinweis != null) {
                            hinweise.add(hinweis);
                        }
                    }
                }
                liste.add(new AblageEintrag(
                        e.optString("id", ""),
                        e.optString("vorschlag", ""),
                        e.optString("ki", ""),
                        hinweise,
                        e.optString("quelle", ""),
                        e.optString("originalname", ""),
                        e.optString("erstellt", "")));
            }
        } catch (Exception e) {
            // ungültiges JSON → leere Liste
        }
        return liste;
    }

    /**
     * Parse {@code GET /papierkorb} → Liste der Mails.
     * Hülle: {@code {"eintraege":[…]}}; {@code abgelegt} bleibt null, wenn das Feld
     * fehlt oder JSON-null ist.
     */
    public static List<PapierkorbEintrag> papierkorbParsen(String json) {
        List<PapierkorbEintrag> liste = new ArrayList<>();
        if (json == null) {
            return liste;
        }
        try {
            JSONObject wuerfel = new JSONObject(json);
            JSONArray eintraege = wuerfel.optJSONArray("eintraege");
            if (eintraege == null) {
                return liste;
            }
            for (int i = 0; i < eintraege.length(); i++) {
                JSONObject e = eintraege.optJSONObject(i);
                if (e == null) {
                    continue;
                }
                Boolean abgelegt = null;
                if (e.has("abgelegt") && !e.isNull("abgelegt")) {
                    abgelegt = e.optBoolean("abgelegt");
                }
                liste.add(new PapierkorbEintrag(
                        e.optString("id", ""),
                        e.optString("konto", ""),
                        e.optString("datum", ""),
                        e.optString("absender", ""),
                        e.optString("betreff", ""),
                        e.optString("dokument", ""),
                        abgelegt));
            }
        } catch (Exception e) {
            // ungültiges JSON → leere Liste
        }
        return liste;
    }

    /**
     * Parse {@code GET /dokumente} → Ordner- und Dateinamen des gewählten Ordners.
     * Hülle: {@code {"ordner":[…], "dateien":[{name, groesse, geaendert}]}}.
     */
    public static DokumenteOrdner dokumenteParsen(String json) {
        List<String> ordner = new ArrayList<>();
        List<DokumentDatei> dateien = new ArrayList<>();
        if (json == null) {
            return new DokumenteOrdner(ordner, dateien);
        }
        try {
            JSONObject wuerfel = new JSONObject(json);
            JSONArray ordnerListe = wuerfel.optJSONArray("ordner");
            if (ordnerListe != null) {
                for (int i = 0; i < ordnerListe.length(); i++) {
                    String name = ordnerListe.optString(i, null);
                    if (name != null) {
                        ordner.add(name);
                    }
                }
            }
            JSONArray dateienListe = wuerfel.optJSONArray("dateien");
            if (dateienListe != null) {
                for (int i = 0; i < dateienListe.length(); i++) {
                    JSONObject e = dateienListe.optJSONObject(i);
                    if (e == null) {
                        continue;
                    }
                    dateien.add(new DokumentDatei(
                            e.optString("name", ""),
                            e.optLong("groesse", 0),
                            e.optString("geaendert", "")));
                }
            }
        } catch (Exception e) {
            // ungültiges JSON → leere Listen
        }
        return new DokumenteOrdner(ordner, dateien);
    }

    /** Ordner- und Dateinamen eines {@code GET /dokumente}-Aufrufs. */
    public static class DokumenteOrdner {
        public final List<String> ordner;
        public final List<DokumentDatei> dateien;

        public DokumenteOrdner(List<String> ordner, List<DokumentDatei> dateien) {
            this.ordner = ordner;
            this.dateien = dateien;
        }
    }
}
