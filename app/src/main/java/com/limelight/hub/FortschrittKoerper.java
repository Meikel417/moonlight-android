package com.limelight.hub;

import java.io.IOException;

import okhttp3.MediaType;
import okhttp3.RequestBody;
import okio.BufferedSink;

/**
 * Request-Body aus einem Byte-Array, der beim Schreiben den Fortschritt meldet.
 * Meldet nur, wenn sich der ganze Prozentwert geändert hat, und immer beim letzten Block.
 * Jeder writeTo-Aufruf zählt neu ab 0 (OkHttp kann den Körper bei einer Wiederholung
 * erneut schreiben).
 */
public final class FortschrittKoerper extends RequestBody {

    /** Wird mit den bisher gesendeten Bytes und der Gesamtgröße aufgerufen. */
    public interface Fortschritt {
        void gesendet(long bytes, long gesamt);
    }

    private static final int BLOCK = 64 * 1024;

    private final byte[] daten;
    private final MediaType typ;
    private final Fortschritt fortschritt;

    /** fortschritt darf null sein. */
    public FortschrittKoerper(byte[] daten, MediaType typ, Fortschritt fortschritt) {
        this.daten = daten;
        this.typ = typ;
        this.fortschritt = fortschritt;
    }

    @Override
    public MediaType contentType() {
        return typ;
    }

    @Override
    public long contentLength() {
        return daten.length;
    }

    @Override
    public void writeTo(BufferedSink sink) throws IOException {
        final long gesamt = daten.length;
        long gesendet = 0;
        int letzterProzent = -1;
        int off = 0;
        while (off < daten.length) {
            int len = Math.min(BLOCK, daten.length - off);
            sink.write(daten, off, len);
            off += len;
            gesendet += len;
            int prozent = (int) (gesendet * 100 / gesamt);
            boolean letzter = off >= daten.length;
            if (fortschritt != null && (prozent != letzterProzent || letzter)) {
                fortschritt.gesendet(gesendet, gesamt);
                letzterProzent = prozent;
            }
        }
    }
}
