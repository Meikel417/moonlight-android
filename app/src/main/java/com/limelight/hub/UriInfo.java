package com.limelight.hub;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

/** Name und Größe einer geteilten oder gewählten Datei (ContentResolver). */
final class UriInfo {

    private UriInfo() {
    }

    /** Dateiname aus dem ContentResolver (DISPLAY_NAME), Fallback „datei.pdf“. */
    static String dateiname(Context c, Uri u) {
        String name = null;
        Cursor cur = null;
        try {
            cur = c.getContentResolver().query(u, null, null, null, null);
            if (cur != null && cur.moveToFirst()) {
                int idx = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) {
                    name = cur.getString(idx);
                }
            }
        } catch (Exception ignored) {
            // Fallback unten
        } finally {
            if (cur != null) {
                cur.close();
            }
        }
        if (name == null || name.trim().isEmpty()) {
            name = nameAusUri(u);
        }
        if (!DateiRegeln.erlaubt(name)) {
            // Geteilte Dateien (z. B. aus Banking-Apps) haben oft keine Endung:
            // dann die Endung aus dem MIME-Typ ergänzen.
            String typ = null;
            try {
                typ = c.getContentResolver().getType(u);
            } catch (Exception ignored) {
                // bleibt null
            }
            String endung = "application/pdf".equals(typ) ? ".pdf"
                    : "image/jpeg".equals(typ) ? ".jpg"
                    : "image/png".equals(typ) ? ".png"
                    : ("application/zip".equals(typ) || "application/x-zip-compressed".equals(typ)) ? ".zip"
                    : null;
            if (endung != null) {
                name = (name == null || name.trim().isEmpty() ? "dokument" : name.trim()) + endung;
            }
        }
        return name;
    }

    /**
     * Größe in Byte: zuerst OpenableColumns.SIZE, sonst die Länge des AssetFileDescriptors.
     * -1, wenn beides unbekannt ist.
     */
    static long groesse(Context c, Uri u) {
        Cursor cur = null;
        try {
            cur = c.getContentResolver().query(u, null, null, null, null);
            if (cur != null && cur.moveToFirst()) {
                int idx = cur.getColumnIndex(OpenableColumns.SIZE);
                if (idx >= 0 && !cur.isNull(idx)) {
                    long s = cur.getLong(idx);
                    if (s > 0) {
                        return s;
                    }
                }
            }
        } catch (Exception ignored) {
            // Fallback unten
        } finally {
            if (cur != null) {
                cur.close();
            }
        }
        AssetFileDescriptor afd = null;
        try {
            afd = c.getContentResolver().openAssetFileDescriptor(u, "r");
            if (afd != null) {
                long l = afd.getLength();
                if (l > 0) {
                    return l;
                }
            }
        } catch (Exception ignored) {
            // unbekannt
        } finally {
            if (afd != null) {
                try {
                    afd.close();
                } catch (Exception ignored) {
                    // egal
                }
            }
        }
        return -1;
    }

    /** Bei content://media/… den letzten Pfadteil aus der URI nehmen. */
    static String nameAusUri(Uri u) {
        if (u != null && "content".equals(u.getScheme())
                && u.getPath() != null && u.getPath().startsWith("/media/")) {
            String p = u.getPath();
            int schlag = p.lastIndexOf('/');
            if (schlag >= 0 && schlag < p.length() - 1) {
                String n = p.substring(schlag + 1);
                int frag = n.indexOf('?');
                if (frag >= 0) {
                    n = n.substring(0, frag);
                }
                if (!n.isEmpty()) {
                    return n;
                }
            }
        }
        return "datei.pdf";
    }
}
