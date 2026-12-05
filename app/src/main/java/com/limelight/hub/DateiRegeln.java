package com.limelight.hub;

/**
 * Regeln für Dateien, die an den PC-Dienst gesendet werden.
 * Müssen mit dem Dienst übereinstimmen (hub_dienst/chats.py):
 * erlaubt sind .pdf, .jpg, .jpeg, .png (Groß-/Kleinschreibung egal), max. 50 MB.
 */
public final class DateiRegeln {
    private DateiRegeln() {
    }

    /** Ob der Dateiname (Endung) an den PC gesendet werden darf. Groß/kleinschreibung egal. */
    public static boolean erlaubt(String name) {
        if (name == null) {
            return false;
        }
        String n = name.trim().toLowerCase();
        if (n.isEmpty() || n.startsWith(".")) {
            return false;
        }
        return n.endsWith(".pdf") || n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png");
    }

    /**
     * Dateinamen für den Upload bereinigen: nur den Namen ohne Pfad, leerer Name
     * bekommt eine erlaubte Endung. Umlaute bleiben – der Dienst dekodiert den
     * X-Dateiname-Header selbst (urllib.parse.unquote).
     */
    public static String sichererName(String name) {
        if (name == null) {
            return "datei.pdf";
        }
        String n = name.trim();
        int schrag = Math.max(n.lastIndexOf('/'), n.lastIndexOf('\\'));
        if (schrag >= 0) {
            n = n.substring(schrag + 1);
        }
        if (n.isEmpty() || n.startsWith(".")) {
            return "datei.pdf";
        }
        if (!erlaubt(n)) {
            // Ohne erlaubte Endung nimmt der Dienst die Datei nicht an:
            // alte Endung weglassen und .pdf anhängen
            int punkt = n.lastIndexOf('.');
            if (punkt > 0) {
                n = n.substring(0, punkt);
            }
            n = n + ".pdf";
        }
        return n;
    }
}
