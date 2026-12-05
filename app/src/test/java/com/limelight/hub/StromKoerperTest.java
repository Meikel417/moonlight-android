package com.limelight.hub;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import okhttp3.MediaType;
import okio.Buffer;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class StromKoerperTest {

    private static final int N = 200_000;
    private static final MediaType TYP = MediaType.parse("application/octet-stream");

    private static byte[] testDaten(int n) {
        byte[] d = new byte[n];
        for (int i = 0; i < n; i++) {
            d[i] = (byte) (i * 31 + 7);
        }
        return d;
    }

    /** Liefert bei jedem oeffne() einen neuen Stream und zählt die Aufrufe. */
    private static final class ZaehlQuelle implements StromKoerper.Quelle {
        final byte[] daten;
        int oeffnungen;

        ZaehlQuelle(byte[] daten) {
            this.daten = daten;
        }

        @Override
        public InputStream oeffne() {
            oeffnungen++;
            return new ByteArrayInputStream(daten);
        }
    }

    private static final class Aufzeichnung implements FortschrittKoerper.Fortschritt {
        final List<long[]> werte = new ArrayList<>();

        @Override
        public void gesendet(long bytes, long gesamt) {
            werte.add(new long[]{bytes, gesamt});
        }
    }

    @Test
    public void schreibtExakteDaten() throws IOException {
        byte[] d = testDaten(N);
        Buffer puffer = new Buffer();
        new StromKoerper(new ZaehlQuelle(d), N, TYP, null).writeTo(puffer);
        assertArrayEquals(d, puffer.readByteArray());
    }

    @Test
    public void zweimalWriteToOeffnetZweimalUndSchreibtBeideMal() throws IOException {
        byte[] d = testDaten(N);
        ZaehlQuelle q = new ZaehlQuelle(d);
        StromKoerper k = new StromKoerper(q, N, TYP, null);

        Buffer erster = new Buffer();
        k.writeTo(erster);
        Buffer zweiter = new Buffer();
        k.writeTo(zweiter);

        assertEquals(2, q.oeffnungen);
        assertArrayEquals(d, erster.readByteArray());
        assertArrayEquals(d, zweiter.readByteArray());
    }

    @Test
    public void zuGrosseQuelleWirftIOException() {
        byte[] d = testDaten(N);
        StromKoerper k = new StromKoerper(new ZaehlQuelle(d), N - 1, TYP, null);
        try {
            k.writeTo(new Buffer());
            fail("IOException erwartet");
        } catch (IOException e) {
            assertTrue(e.getMessage().contains("größer"));
        }
    }

    @Test
    public void zuKleineQuelleWirftIOException() {
        byte[] d = testDaten(N);
        StromKoerper k = new StromKoerper(new ZaehlQuelle(d), N + 1, TYP, null);
        try {
            k.writeTo(new Buffer());
            fail("IOException erwartet");
        } catch (IOException e) {
            assertTrue(e.getMessage().contains("kürzer"));
        }
    }

    @Test(expected = IllegalArgumentException.class)
    public void laengeNullWirftIllegalArgument() {
        new StromKoerper(new ZaehlQuelle(testDaten(10)), 0, TYP, null);
    }

    @Test
    public void letzterCallbackIstVollstaendig() throws IOException {
        Aufzeichnung a = new Aufzeichnung();
        new StromKoerper(new ZaehlQuelle(testDaten(N)), N, TYP, a).writeTo(new Buffer());
        assertTrue(!a.werte.isEmpty());
        long[] letzter = a.werte.get(a.werte.size() - 1);
        assertEquals(N, letzter[0]);
        assertEquals(N, letzter[1]);
    }

    @Test
    public void contentLengthUndTypStimmen() {
        StromKoerper k = new StromKoerper(new ZaehlQuelle(testDaten(N)), N, TYP, null);
        assertEquals(N, k.contentLength());
        assertEquals(TYP, k.contentType());
    }
}
