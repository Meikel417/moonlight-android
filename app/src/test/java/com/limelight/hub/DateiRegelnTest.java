package com.limelight.hub;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class DateiRegelnTest {

    @Test
    public void erlaubteEndungen() {
        assertTrue(DateiRegeln.erlaubt("bericht.pdf"));
        assertTrue(DateiRegeln.erlaubt("foto.jpg"));
        assertTrue(DateiRegeln.erlaubt("foto.jpeg"));
        assertTrue(DateiRegeln.erlaubt("bild.png"));
    }

    @Test
    public void erlaubteEndungenGroesserSchreibung() {
        assertTrue(DateiRegeln.erlaubt("BERICHT.PDF"));
        assertTrue(DateiRegeln.erlaubt("Foto.JpG"));
        assertTrue(DateiRegeln.erlaubt("Bild.PNG"));
    }

    @Test
    public void nichtErlaubteEndungen() {
        assertFalse(DateiRegeln.erlaubt("tuer.txt"));
        assertFalse(DateiRegeln.erlaubt("film.mp4"));
        assertFalse(DateiRegeln.erlaubt("tuer"));
        assertFalse(DateiRegeln.erlaubt(".pdf"));
        assertFalse(DateiRegeln.erlaubt("pdf"));
        assertFalse(DateiRegeln.erlaubt(""));
        assertFalse(DateiRegeln.erlaubt(null));
    }

    @Test
    public void sichererNameOhnePfad() {
        assertEquals("bericht.pdf", DateiRegeln.sichererName("bericht.pdf"));
        assertEquals("bericht.pdf", DateiRegeln.sichererName("/home/meikel/Dokumente/bericht.pdf"));
        assertEquals("bericht.pdf", DateiRegeln.sichererName("C:\\Dokumente\\bericht.pdf"));
    }

    @Test
    public void sichererNameUmlauteBleiben() {
        // Der Dienst dekodiert den Header, Umlaute dürfen also bleiben
        assertEquals("Büro-Bericht.pdf", DateiRegeln.sichererName("Büro-Bericht.pdf"));
    }

    @Test
    public void sichererNameLeerUndPunkt() {
        assertEquals("datei.pdf", DateiRegeln.sichererName(""));
        assertEquals("datei.pdf", DateiRegeln.sichererName(null));
        assertEquals("datei.pdf", DateiRegeln.sichererName("   "));
        assertEquals("datei.pdf", DateiRegeln.sichererName(".versteckt"));
    }

    @Test
    public void sichererNameOhneEndungBekommtPdf() {
        assertEquals("tuer.pdf", DateiRegeln.sichererName("tuer"));
        assertEquals("tuer.pdf", DateiRegeln.sichererName("tuer.txt"));
    }
}
