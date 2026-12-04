package com.limelight.hub;

/**
 * Bestimmt den Maus-Modus, mit dem ein Stream startet.
 *
 * Immer Touchpad (2), egal was in den Prefs gespeichert ist:
 * Der Nutzer hat dort noch einen alten Wert aus einer früheren Version
 * gespeichert, und der Stream soll standardmäßig im Touchpad-Modus starten.
 * Der gespeicherte Wert wird nur gelesen (damit die Einstellungen-UI
 * weiterhin funktioniert), aber für den Start ignoriert.
 */
public final class MausStart {
    private MausStart() {}

    /**
     * @param gespeichert der Wert aus den Prefs (kann null, "0", "2", "x" … sein)
     * @return immer 2 (Touchpad)
     */
    public static int startModus(String gespeichert) {
        // Absichtlich unabhängig von "gespeichert": immer Touchpad.
        return 2;
    }
}
