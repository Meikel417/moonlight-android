package com.limelight.hub;

import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import okhttp3.MediaType;
import okio.Buffer;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class FortschrittKoerperTest {

    private static final int N = 200_000;
    private static final MediaType TYP = MediaType.parse("application/octet-stream");

    private static byte[] testDaten() {
        byte[] d = new byte[N];
        for (int i = 0; i < N; i++) {
            d[i] = (byte) (i * 31 + 7);
        }
        return d;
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
        byte[] d = testDaten();
        Buffer puffer = new Buffer();
        new FortschrittKoerper(d, TYP, null).writeTo(puffer);
        assertArrayEquals(d, puffer.readByteArray());
    }

    @Test
    public void letzterCallbackIstVollstaendig() throws IOException {
        Aufzeichnung a = new Aufzeichnung();
        new FortschrittKoerper(testDaten(), TYP, a).writeTo(new Buffer());
        assertTrue(!a.werte.isEmpty());
        long[] letzter = a.werte.get(a.werte.size() - 1);
        assertEquals(N, letzter[0]);
        assertEquals(N, letzter[1]);
    }

    @Test
    public void callbacksSteigenMonoton() throws IOException {
        Aufzeichnung a = new Aufzeichnung();
        new FortschrittKoerper(testDaten(), TYP, a).writeTo(new Buffer());
        for (int i = 1; i < a.werte.size(); i++) {
            assertTrue(a.werte.get(i)[0] > a.werte.get(i - 1)[0]);
        }
    }

    @Test
    public void hoechstensEinhundertundEinCallback() throws IOException {
        Aufzeichnung a = new Aufzeichnung();
        new FortschrittKoerper(testDaten(), TYP, a).writeTo(new Buffer());
        assertTrue(a.werte.size() <= 101);
    }

    @Test
    public void zweiterDurchlaufStartetWiederKlein() throws IOException {
        byte[] d = testDaten();
        Aufzeichnung a = new Aufzeichnung();
        FortschrittKoerper k = new FortschrittKoerper(d, TYP, a);

        k.writeTo(new Buffer());
        int nachErstem = a.werte.size();
        long ersterErstes = a.werte.get(0)[0];

        Buffer zweiter = new Buffer();
        k.writeTo(zweiter);
        assertArrayEquals(d, zweiter.readByteArray());

        long[] ersterZweiter = a.werte.get(nachErstem);
        assertEquals(ersterErstes, ersterZweiter[0]);
        assertTrue(ersterZweiter[0] < N);
        long[] letzter = a.werte.get(a.werte.size() - 1);
        assertEquals(N, letzter[0]);
        assertEquals(N, letzter[1]);
    }

    @Test
    public void nullFortschrittWirftNicht() throws IOException {
        Buffer puffer = new Buffer();
        new FortschrittKoerper(testDaten(), TYP, null).writeTo(puffer);
        assertEquals(N, puffer.size());
    }

    @Test
    public void contentLengthUndTypStimmen() {
        FortschrittKoerper k = new FortschrittKoerper(testDaten(), TYP, null);
        assertEquals(N, k.contentLength());
        assertEquals(TYP, k.contentType());
    }
}
