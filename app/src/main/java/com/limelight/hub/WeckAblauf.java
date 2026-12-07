package com.limelight.hub;

/**
 * Reine Ablauf-Logik für „PC wecken“ beim Antippen eines PCs: entscheidet den
 * nächsten Schritt aus dem aktuellen Stand. Keine Android-Abhängigkeiten.
 */
public final class WeckAblauf {

    public enum Schritt { VERBINDEN, WECKEN, WARTEN, WINBOOT, FRAGE_WINBOOT, PARTNER_LAEUFT, ZEIT_UM }

    static final int WECK_SEKUNDEN = 240;
    static final int WINBOOT_SEKUNDEN = 300;

    private static final String NULL_MAC = "00:00:00:00:00:00";

    private WeckAblauf() {
    }

    /**
     * true nur, wenn beide MACs gesetzt, nicht die Null-MAC und ohne Beachtung
     * von Groß-/Kleinschreibung und {@code -} statt {@code :} gleich sind.
     */
    static boolean gleicheMac(String a, String b) {
        String na = normalisiere(a);
        String nb = normalisiere(b);
        if (na == null || nb == null) {
            return false;
        }
        if (NULL_MAC.equals(na) || NULL_MAC.equals(nb)) {
            return false;
        }
        return na.equals(nb);
    }

    private static String normalisiere(String mac) {
        if (mac == null) {
            return null;
        }
        String t = mac.trim();
        if (t.isEmpty()) {
            return null;
        }
        return t.toUpperCase(java.util.Locale.ROOT).replace('-', ':');
    }

    /**
     * Regeln in fester Reihenfolge: online → VERBINDEN; Winboot gesendet →
     * Zeitlimit oder WARTEN; Partner läuft → WINBOOT/FRAGE_WINBOOT oder
     * PARTNER_LAEUFT; noch nicht geweckt → WECKEN; sonst Zeitlimit oder WARTEN.
     */
    static Schritt naechster(boolean zielOnline, boolean partnerOnline, boolean partnerKannWinboot,
                             boolean geweckt, boolean winbootGesendet,
                             int sekundenSeitWecken, int sekundenSeitWinboot) {
        if (zielOnline) {
            return Schritt.VERBINDEN;
        }
        if (winbootGesendet) {
            return sekundenSeitWinboot > WINBOOT_SEKUNDEN ? Schritt.ZEIT_UM : Schritt.WARTEN;
        }
        if (partnerOnline) {
            if (partnerKannWinboot) {
                return geweckt ? Schritt.WINBOOT : Schritt.FRAGE_WINBOOT;
            }
            return Schritt.PARTNER_LAEUFT;
        }
        if (!geweckt) {
            return Schritt.WECKEN;
        }
        return sekundenSeitWecken > WECK_SEKUNDEN ? Schritt.ZEIT_UM : Schritt.WARTEN;
    }
}
