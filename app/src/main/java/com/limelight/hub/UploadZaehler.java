package com.limelight.hub;

import java.util.ArrayList;
import java.util.List;

/**
 * Sammelt Stand und Ergebnisse eines Sendevorgangs (mehrere Dateien). Alle Methoden sind
 * synchronized, weil Sende-Thread und UI-Thread zugreifen.
 */
public final class UploadZaehler {

    private final int gesamt;
    private int nr;
    private String name;
    private int prozent;
    private int gesendet;
    private int zipAnzahl;
    private int zipAbgelegt;
    private int zipUebersprungen;
    private final List<String> fehlgeschlagen = new ArrayList<>();
    private final List<String> uebersprungenListe = new ArrayList<>();
    private String letzterFehler;
    private boolean fertig;

    /** gesamt = Anzahl der Dateien, die gesendet werden sollen. */
    public UploadZaehler(int gesamt) {
        this.gesamt = gesamt;
    }

    /** Startet die Datei mit der Nummer nr (ab 1). Setzt den Prozentwert zurück. */
    public synchronized void starteDatei(int nr, String name) {
        this.nr = nr;
        this.name = name;
        this.prozent = 0;
    }

    public synchronized void prozent(int p) {
        this.prozent = p;
    }

    /** Erfolgreich gesendet. Bei ZIP zählen die abgelegten und übersprungenen Dateien mit. */
    public synchronized void erfolg(String name, UploadErgebnis e, boolean zip) {
        gesendet++;
        if (zip && e != null) {
            zipAnzahl++;
            zipAbgelegt += e.namen.size();
            zipUebersprungen += e.uebersprungen.size();
        }
    }

    /** Fehlgeschlagen (Netz, PC-Fehler). */
    public synchronized void fehler(String name, String grund) {
        fehlgeschlagen.add(name);
        letzterFehler = grund;
    }

    /** Vor dem Senden übersprungen (falscher Typ oder leer). */
    public synchronized void uebersprungen(String name) {
        uebersprungenListe.add(name);
    }

    /** Gesamtfortschritt über alle Dateien in Prozent, 0..100. Bei 0 Dateien: 100. */
    public synchronized int gesamtProzent() {
        if (gesamt <= 0) {
            return 100;
        }
        int wert = ((nr - 1) * 100 + prozent) / gesamt;
        return Math.max(0, Math.min(100, wert));
    }

    public synchronized int gesamt() {
        return gesamt;
    }

    public synchronized int nr() {
        return nr;
    }

    public synchronized String name() {
        return name;
    }

    public synchronized int prozent() {
        return prozent;
    }

    public synchronized int gesendet() {
        return gesendet;
    }

    public synchronized int zipAnzahl() {
        return zipAnzahl;
    }

    public synchronized int zipAbgelegt() {
        return zipAbgelegt;
    }

    public synchronized int zipUebersprungen() {
        return zipUebersprungen;
    }

    /** Kopie der Namen, die fehlgeschlagen sind. */
    public synchronized List<String> fehlgeschlagen() {
        return new ArrayList<>(fehlgeschlagen);
    }

    /** Kopie der Namen, die vor dem Senden übersprungen wurden. */
    public synchronized List<String> uebersprungenListe() {
        return new ArrayList<>(uebersprungenListe);
    }

    /** Grund des letzten Fehlers oder null. */
    public synchronized String letzterFehler() {
        return letzterFehler;
    }

    public synchronized boolean fertig() {
        return fertig;
    }

    public synchronized void setzeFertig() {
        this.fertig = true;
    }
}
