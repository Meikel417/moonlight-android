package com.limelight.hub;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

/** Tests für {@link AblageDaten} (6a). */
public class AblageDatenTest {

    // ---------- zerlege ----------

    @Test
    public void zerlegeStandard() {
        AblageDaten.Dokumentname d = AblageDaten.zerlege("2026-12-05_muster_rechnung.pdf");
        assertEquals("muster", d.absender);
        assertEquals("rechnung", d.grund);
        assertEquals("2026-12-05", d.datum);
    }

    @Test
    public void zerlegeUnterstricheImGrundBleiben() {
        AblageDaten.Dokumentname d = AblageDaten.zerlege("2026-12-05_muster_rechnung_2026_q4.pdf");
        assertEquals("muster", d.absender);
        assertEquals("rechnung_2026_q4", d.grund);
        assertEquals("2026-12-05", d.datum);
    }

    @Test
    public void zerlegeLeererGrund() {
        AblageDaten.Dokumentname d = AblageDaten.zerlege("2026-12-05_muster_.pdf");
        assertEquals("muster", d.absender);
        assertEquals("", d.grund);
        assertEquals("2026-12-05", d.datum);
    }

    @Test
    public void zerlegeOhneEndung() {
        AblageDaten.Dokumentname d = AblageDaten.zerlege("2026-12-05_muster_rechnung");
        assertEquals("muster", d.absender);
        assertEquals("rechnung", d.grund);
        assertEquals("2026-12-05", d.datum);
    }

    @Test
    public void zerlegeGroßeEndung() {
        AblageDaten.Dokumentname d = AblageDaten.zerlege("2026-12-05_muster_rechnung.PDF");
        assertEquals("muster", d.absender);
        assertEquals("rechnung", d.grund);
        assertEquals("2026-12-05", d.datum);
    }

    @Test
    public void zerlegeMehrerePunkte() {
        // Nur der letzte Punkt trennt die Endung – Punkte im Namen bleiben.
        AblageDaten.Dokumentname d = AblageDaten.zerlege("2026-12-05_muster.rechnung_final_v2.pdf");
        assertEquals("muster.rechnung", d.absender);
        assertEquals("final_v2", d.grund);
        assertEquals("2026-12-05", d.datum);
    }

    @Test
    public void zerlegeNurEinUnterstrich() {
        AblageDaten.Dokumentname d = AblageDaten.zerlege("2026-12-05_muster.pdf");
        assertEquals("2026-12-05_muster", d.absender);
        assertEquals("", d.grund);
        assertEquals("", d.datum);
    }

    @Test
    public void zerlegeKeinUnterstrich() {
        AblageDaten.Dokumentname d = AblageDaten.zerlege("rechnung.pdf");
        assertEquals("rechnung", d.absender);
        assertEquals("", d.grund);
        assertEquals("", d.datum);
    }

    @Test
    public void zerlegeFalschesDatumsformat() {
        AblageDaten.Dokumentname d = AblageDaten.zerlege("2026-12_muster_rechnung.pdf");
        assertEquals("2026-12_muster_rechnung", d.absender);
        assertEquals("", d.grund);
        assertEquals("", d.datum);
    }

    @Test
    public void zerlegeDatumMitBuchstaben() {
        AblageDaten.Dokumentname d = AblageDaten.zerlege("2026-12-5x_muster_rechnung.pdf");
        assertEquals("2026-12-5x_muster_rechnung", d.absender);
        assertEquals("", d.grund);
        assertEquals("", d.datum);
    }

    @Test
    public void zerlegeLeer() {
        AblageDaten.Dokumentname d = AblageDaten.zerlege("");
        assertEquals("", d.absender);
        assertEquals("", d.grund);
        assertEquals("", d.datum);
    }

    @Test
    public void zerlegeNull() {
        AblageDaten.Dokumentname d = AblageDaten.zerlege(null);
        assertEquals("", d.absender);
        assertEquals("", d.grund);
        assertEquals("", d.datum);
    }

    @Test
    public void zerlegeNurEndung() {
        // „.pdf“: führender Punkt wird als „keine Endung“ behandelt,
        // „pdf“ bleibt als Name → Absender = „pdf“, kein Muster → datum/grund leer.
        AblageDaten.Dokumentname d = AblageDaten.zerlege(".pdf");
        assertEquals("pdf", d.absender);
        assertEquals("", d.grund);
        assertEquals("", d.datum);
    }

    @Test
    public void zerlegeLeererAbsender() {
        // Zwei aufeinanderfolgende Unterstriche: Absender bleibt leer.
        AblageDaten.Dokumentname d = AblageDaten.zerlege("2026-12-05__rechnung.pdf");
        assertEquals("", d.absender);
        assertEquals("rechnung", d.grund);
        assertEquals("2026-12-05", d.datum);
    }

    @Test
    public void zerlegeUmlauteUndLeerzeichen() {
        AblageDaten.Dokumentname d = AblageDaten.zerlege("2026-12-05_muster haus_rechnung.pdf");
        assertEquals("muster haus", d.absender);
        assertEquals("rechnung", d.grund);
        assertEquals("2026-12-05", d.datum);
    }

    // ---------- ablagesParsen ----------

    @Test
    public void ablageVollstaendig() {
        String json = "{\"eintraege\":[{\"id\":\"2026-12-05_muster_rechnung\","
                + "\"vorschlag\":\"Rechnungen/Muster 2026\","
                + "\"ki\":\"Rechnung\","
                + "\"hinweise\":[\"Umsatzsteuer fehlt\",\"Datum im Text anders\"],"
                + "\"quelle\":\"Mail\","
                + "\"originalname\":\"rechnung.pdf\","
                + "\"erstellt\":\"2026-12-05T10:00:00\"}]}";
        List<AblageDaten.AblageEintrag> liste = AblageDaten.ablagesParsen(json);
        assertEquals(1, liste.size());
        AblageDaten.AblageEintrag e = liste.get(0);
        assertEquals("2026-12-05_muster_rechnung", e.id);
        assertEquals("Rechnungen/Muster 2026", e.vorschlag);
        assertEquals("Rechnung", e.ki);
        assertEquals(2, e.hinweise.size());
        assertEquals("Umsatzsteuer fehlt", e.hinweise.get(0));
        assertEquals("Mail", e.quelle);
        assertEquals("rechnung.pdf", e.originalname);
        assertEquals("2026-12-05T10:00:00", e.erstellt);
    }

    @Test
    public void ablageLeereListe() {
        assertEquals(0, AblageDaten.ablagesParsen("{\"eintraege\":[]}").size());
    }

    @Test
    public void ablageFehlendeFelder() {
        String json = "{\"eintraege\":[{\"id\":\"abc\"}]}";
        List<AblageDaten.AblageEintrag> liste = AblageDaten.ablagesParsen(json);
        assertEquals(1, liste.size());
        AblageDaten.AblageEintrag e = liste.get(0);
        assertEquals("abc", e.id);
        assertEquals("", e.vorschlag);
        assertEquals("", e.ki);
        assertTrue(e.hinweise.isEmpty());
        assertEquals("", e.quelle);
        assertEquals("", e.originalname);
        assertEquals("", e.erstellt);
    }

    @Test
    public void ablageHinweiseNichtListe() {
        String json = "{\"eintraege\":[{\"id\":\"abc\",\"hinweise\":\"kein Array\"}]}";
        List<AblageDaten.AblageEintrag> liste = AblageDaten.ablagesParsen(json);
        assertEquals(1, liste.size());
        assertTrue(liste.get(0).hinweise.isEmpty());
    }

    @Test
    public void ablageKeineHuelle() {
        assertEquals(0, AblageDaten.ablagesParsen("{}").size());
    }

    @Test
    public void ablageUngültigesJson() {
        assertEquals(0, AblageDaten.ablagesParsen("kein json").size());
        assertEquals(0, AblageDaten.ablagesParsen(null).size());
    }

    @Test
    public void ablageNichtObjekteInListe() {
        String json = "{\"eintraege\":[\"text\",42,{\"id\":\"ok\"}]}";
        List<AblageDaten.AblageEintrag> liste = AblageDaten.ablagesParsen(json);
        assertEquals(1, liste.size());
        assertEquals("ok", liste.get(0).id);
    }

    // ---------- papierkorbParsen ----------

    @Test
    public void papierkorbVollstaendig() {
        String json = "{\"eintraege\":["
                + "{\"id\":\"m1\",\"konto\":\"post\",\"datum\":\"2026-12-01 08:00\","
                + "\"absender\":\"Muster GmbH\",\"betreff\":\"Rechnung Nr. 1\","
                + "\"dokument\":\"2026-12-01_muster_rechnung.pdf\",\"abgelegt\":true},"
                + "{\"id\":\"m2\",\"konto\":\"post\",\"datum\":\"2026-12-02 09:00\","
                + "\"absender\":\"Andere AG\",\"betreff\":\"Angebot\","
                + "\"dokument\":\"2026-12-02_andere_angebot.pdf\",\"abgelegt\":false},"
                + "{\"id\":\"m3\",\"konto\":\"post\",\"datum\":\"2026-12-03 10:00\","
                + "\"absender\":\"Unklar AG\",\"betreff\":\"?\",\"dokument\":\"\",\"abgelegt\":null}]}";
        List<AblageDaten.PapierkorbEintrag> liste = AblageDaten.papierkorbParsen(json);
        assertEquals(3, liste.size());

        assertEquals("m1", liste.get(0).id);
        assertEquals("post", liste.get(0).konto);
        assertEquals("2026-12-01 08:00", liste.get(0).datum);
        assertEquals("Muster GmbH", liste.get(0).absender);
        assertEquals("Rechnung Nr. 1", liste.get(0).betreff);
        assertEquals("2026-12-01_muster_rechnung.pdf", liste.get(0).dokument);
        assertEquals(Boolean.TRUE, liste.get(0).abgelegt);

        assertEquals(Boolean.FALSE, liste.get(1).abgelegt);
        assertEquals("Andere AG", liste.get(1).absender);

        // JSON-null bleibt null (unklar).
        assertNull(liste.get(2).abgelegt);
        assertEquals("", liste.get(2).dokument);
    }

    @Test
    public void papierkorbAbgelegtFehlt() {
        String json = "{\"eintraege\":[{\"id\":\"m1\",\"absender\":\"x\"}]}";
        List<AblageDaten.PapierkorbEintrag> liste = AblageDaten.papierkorbParsen(json);
        assertEquals(1, liste.size());
        assertNull(liste.get(0).abgelegt);
        assertEquals("x", liste.get(0).absender);
        assertEquals("m1", liste.get(0).id);
    }

    @Test
    public void papierkorbAbgelegtKeinBoolean() {
        String json = "{\"eintraege\":[{\"id\":\"m1\",\"abgelegt\":\"ja\"}]}";
        List<AblageDaten.PapierkorbEintrag> liste = AblageDaten.papierkorbParsen(json);
        assertEquals(1, liste.size());
        // optBoolean("ja") → false; das Feld war kein sauberer Boolean,
        // wir nehmen den optBoolean-Wert (false) – wichtig ist nur: kein Crash.
        assertFalse(liste.get(0).abgelegt);
    }

    @Test
    public void papierkorbLeer() {
        assertEquals(0, AblageDaten.papierkorbParsen("{\"eintraege\":[]}").size());
        assertEquals(0, AblageDaten.papierkorbParsen("{}").size());
        assertEquals(0, AblageDaten.papierkorbParsen("kaputt").size());
        assertEquals(0, AblageDaten.papierkorbParsen(null).size());
    }

    // ---------- dokumenteParsen ----------

    @Test
    public void dokumenteVollstaendig() {
        String json = "{\"ordner\":[\"Rechnungen\",\"Scans\"],"
                + "\"dateien\":[{\"name\":\"2026-12-05_muster_rechnung.pdf\","
                + "\"groesse\":12345,\"geaendert\":\"2026-12-05T10:00:00\"},"
                + "{\"name\":\"ohne_endung\",\"groesse\":7,\"geaendert\":\"2026-12-04T09:00:00\"}]}";
        AblageDaten.DokumenteOrdner o = AblageDaten.dokumenteParsen(json);
        assertEquals(2, o.ordner.size());
        assertEquals("Rechnungen", o.ordner.get(0));
        assertEquals("Scans", o.ordner.get(1));
        assertEquals(2, o.dateien.size());
        assertEquals("2026-12-05_muster_rechnung.pdf", o.dateien.get(0).name);
        assertEquals(12345L, o.dateien.get(0).groesse);
        assertEquals("2026-12-05T10:00:00", o.dateien.get(0).geaendert);
        assertEquals("ohne_endung", o.dateien.get(1).name);
        assertEquals(7L, o.dateien.get(1).groesse);
    }

    @Test
    public void dokumenteLeereOrdner() {
        String json = "{\"ordner\":[],\"dateien\":[]}";
        AblageDaten.DokumenteOrdner o = AblageDaten.dokumenteParsen(json);
        assertTrue(o.ordner.isEmpty());
        assertTrue(o.dateien.isEmpty());
    }

    @Test
    public void dokumenteFehlendeFelder() {
        String json = "{\"ordner\":[\"x\"],\"dateien\":[{\"name\":\"f.pdf\"}]}";
        AblageDaten.DokumenteOrdner o = AblageDaten.dokumenteParsen(json);
        assertEquals(1, o.ordner.size());
        assertEquals(1, o.dateien.size());
        assertEquals("f.pdf", o.dateien.get(0).name);
        assertEquals(0L, o.dateien.get(0).groesse);
        assertEquals("", o.dateien.get(0).geaendert);
    }

    @Test
    public void dokumenteGroesseAlsZahlImJson() {
        // groesse kommt als JSON-Zahl; optLong muss damit umgehen können.
        String json = "{\"ordner\":[],\"dateien\":[{\"name\":\"f.pdf\",\"groesse\":9999999999}]}";
        AblageDaten.DokumenteOrdner o = AblageDaten.dokumenteParsen(json);
        assertEquals(1, o.dateien.size());
        assertEquals(9999999999L, o.dateien.get(0).groesse);
    }

    @Test
    public void dokumenteUngültigesJson() {
        AblageDaten.DokumenteOrdner o = AblageDaten.dokumenteParsen("kaputt");
        assertTrue(o.ordner.isEmpty());
        assertTrue(o.dateien.isEmpty());
        o = AblageDaten.dokumenteParsen(null);
        assertTrue(o.ordner.isEmpty());
        assertTrue(o.dateien.isEmpty());
    }

    @Test
    public void dokumenteOrdnerNichtListe() {
        String json = "{\"ordner\":\"keine Liste\",\"dateien\":[]}";
        AblageDaten.DokumenteOrdner o = AblageDaten.dokumenteParsen(json);
        assertTrue(o.ordner.isEmpty());
    }
}
