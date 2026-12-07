package com.limelight.hub;

/**
 * Logik für „PC wecken“ über Home Assistant: prüft die Einstellung, baut die
 * API-URL und deutet den Statuscode der Antwort. Keine Android-Abhängigkeiten.
 */
public final class HaWecken {
    public static final String SKRIPT = "script.amd_pc_wecken";

    private HaWecken() {
    }

    /**
     * Liefert {@code null}, wenn URL und Token beide gesetzt sind (nach trim),
     * sonst {@code "url"} bzw. {@code "token"} (URL zuerst prüfen).
     */
    public static String fehlendeEinstellung(String url, String token) {
        if (leer(url)) {
            return "url";
        }
        if (leer(token)) {
            return "token";
        }
        return null;
    }

    /**
     * Baut die API-URL aus der Basis-URL: trimmen, abschließende {@code /}
     * entfernen, ohne Schema {@code http://} davor, dann den Pfad anhängen.
     */
    public static String dienstUrl(String basis) {
        String b = basis == null ? "" : basis.trim();
        while (b.endsWith("/")) {
            b = b.substring(0, b.length() - 1);
        }
        if (!b.startsWith("http://") && !b.startsWith("https://")) {
            b = "http://" + b;
        }
        return b + "/api/services/script/turn_on";
    }

    /** Der exakte JSON-Körper für den POST-Aufruf. */
    public static String koerper() {
        return "{\"entity_id\":\"" + SKRIPT + "\"}";
    }

    /**
     * Deutet den Statuscode: {@code null} bei 200/201, {@code "token"} bei
     * 401/403, {@code "skript"} bei 404, sonst {@code "fehler"}.
     */
    public static String deuteAntwort(int code) {
        if (code == 200 || code == 201) {
            return null;
        }
        if (code == 401 || code == 403) {
            return "token";
        }
        if (code == 404) {
            return "skript";
        }
        return "fehler";
    }

    private static boolean leer(String s) {
        return s == null || s.trim().isEmpty();
    }
}
