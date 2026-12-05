package com.limelight.hub;

import java.io.IOException;
import java.io.InputStream;

import okhttp3.MediaType;
import okhttp3.RequestBody;
import okio.BufferedSink;

/**
 * Request-Body, der die Datei direkt aus einem Stream liest (statt sie ganz in den Speicher
 * zu laden). Bei jedem writeTo wird der Stream neu geöffnet, weil OkHttp den Körper bei
 * einer Wiederholung erneut schreibt. Meldet den Fortschritt wie {@link FortschrittKoerper}.
 */
public final class StromKoerper extends RequestBody {

    /** Liefert bei jedem Aufruf einen frischen Stream auf dieselben Bytes. */
    public interface Quelle {
        InputStream oeffne() throws IOException;
    }

    private static final int BLOCK = 64 * 1024;

    private final Quelle quelle;
    private final long laenge;
    private final MediaType typ;
    private final FortschrittKoerper.Fortschritt fortschritt;

    /** laenge muss > 0 sein (der PC-Dienst braucht Content-Length). fortschritt darf null sein. */
    public StromKoerper(Quelle quelle, long laenge, MediaType typ, FortschrittKoerper.Fortschritt fortschritt) {
        if (laenge <= 0) {
            throw new IllegalArgumentException("laenge muss > 0 sein");
        }
        this.quelle = quelle;
        this.laenge = laenge;
        this.typ = typ;
        this.fortschritt = fortschritt;
    }

    @Override
    public MediaType contentType() {
        return typ;
    }

    @Override
    public long contentLength() {
        return laenge;
    }

    @Override
    public void writeTo(BufferedSink sink) throws IOException {
        InputStream in = quelle.oeffne();
        if (in == null) {
            throw new IOException("Datei nicht lesbar");
        }
        try {
            byte[] puffer = new byte[BLOCK];
            long gesendet = 0;
            int letzterProzent = -1;
            int n;
            while ((n = in.read(puffer, 0, BLOCK)) != -1) {
                if (gesendet + n > laenge) {
                    throw new IOException("Datei größer als angegeben");
                }
                sink.write(puffer, 0, n);
                gesendet += n;
                int prozent = (int) (gesendet * 100 / laenge);
                boolean letzter = gesendet == laenge;
                if (fortschritt != null && (prozent != letzterProzent || letzter)) {
                    fortschritt.gesendet(gesendet, laenge);
                    letzterProzent = prozent;
                }
            }
            if (gesendet < laenge) {
                throw new IOException("Datei kürzer als angegeben");
            }
        } finally {
            try {
                in.close();
            } catch (IOException ignored) {
                // Schließen nach dem Lesen: Fehler hier sind egal
            }
        }
    }
}
