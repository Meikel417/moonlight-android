package com.limelight.hub;

import java.util.ArrayList;
import java.util.List;

/**
 * Welcher PC wird beim Antippen einer Kachel genommen? Rein Java ohne android.*-Imports,
 * damit die Regeln ohne Gerät getestet werden können.
 */
public final class PcVorwahl {
    private PcVorwahl() {
    }

    /** Fragt, ob ein PC gerade online ist. */
    public interface Online<T> {
        boolean online(T pc);
    }

    /** Ergebnis: entweder ein sofort gewählter PC ({@code direkt}) oder eine Auswahl für den Dialog. */
    public static final class Ergebnis<T> {
        /** != null → sofort diesen PC nehmen. */
        public final T direkt;
        /** Sonst: Dialog mit diesen PCs (nie null, evtl. leer). */
        public final List<T> auswahl;

        private Ergebnis(T direkt, List<T> auswahl) {
            this.direkt = direkt;
            this.auswahl = auswahl;
        }
    }

    /** Antippen: online-PC bevorzugen, sonst alle zur Auswahl. */
    public static <T> Ergebnis<T> antippen(List<T> pcs, Online<T> online) {
        List<T> alle = new ArrayList<>(pcs);
        if (alle.isEmpty()) {
            return new Ergebnis<T>(null, new ArrayList<T>());
        }
        if (alle.size() == 1) {
            return new Ergebnis<T>(alle.get(0), new ArrayList<T>());
        }
        List<T> an = new ArrayList<>();
        for (T pc : alle) {
            if (online.online(pc)) {
                an.add(pc);
            }
        }
        if (an.size() == 1) {
            return new Ergebnis<T>(an.get(0), new ArrayList<T>());
        }
        if (an.size() > 1) {
            return new Ergebnis<T>(null, an);
        }
        return new Ergebnis<T>(null, alle);
    }

    /** Langer Druck „anderen PC wählen“: den online-PC auslassen, wenn genau einer online ist. */
    public static <T> Ergebnis<T> andere(List<T> pcs, Online<T> online) {
        List<T> alle = new ArrayList<>(pcs);
        int onlineIndex = -1;
        int anzahlOnline = 0;
        for (int i = 0; i < alle.size(); i++) {
            if (online.online(alle.get(i))) {
                anzahlOnline++;
                onlineIndex = i;
            }
        }
        List<T> kandidaten = new ArrayList<>();
        for (int i = 0; i < alle.size(); i++) {
            if (anzahlOnline == 1 && i == onlineIndex) {
                continue;
            }
            kandidaten.add(alle.get(i));
        }
        if (kandidaten.isEmpty()) {
            return new Ergebnis<T>(null, new ArrayList<T>());
        }
        if (kandidaten.size() == 1) {
            return new Ergebnis<T>(kandidaten.get(0), new ArrayList<T>());
        }
        return new Ergebnis<T>(null, kandidaten);
    }
}
