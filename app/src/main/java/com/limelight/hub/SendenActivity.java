package com.limelight.hub;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.widget.Toast;

import com.limelight.R;
import com.limelight.computers.ComputerDatabaseManager;
import com.limelight.nvstream.http.ComputerDetails;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Sendet Dokumente an den PC (Hub-Dienst, POST /datei).
 * Wird aus PC-Werkzeuge („Dokument senden“) gestartet – dann öffnet sich
 * die System-Dateiauswahl – oder als Teilen-Ziel „An PC-Ablage“ mit
 * EXTRA_STREAM (eine oder mehrere Uris).
 */
public class SendenActivity extends Activity {
    public static final String EXTRA_PC_UUID = "pc_uuid";
    public static final String EXTRA_PC_NAME = "pc_name";

    private static final int ANFRAGE_DATEIEN = 4712;
    private static final String[] DATEI_TYPEN = {"application/pdf", "image/jpeg", "image/png",
            "application/zip", "application/x-zip-compressed"};

    private String pcUuid;
    private String pcName;
    private List<Uri> auswahl;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        pcUuid = getIntent().getStringExtra(EXTRA_PC_UUID);
        pcName = getIntent().getStringExtra(EXTRA_PC_NAME);

        List<Uri> u = uriesAusIntent(getIntent());
        if (u != null) {
            // Teilen-Ziel: Dateien sind schon da
            if (u.isEmpty()) {
                meldungUndBeenden(R.string.hub_senden_keine_datei);
                return;
            }
            ladeUndSende(u);
        } else {
            // Aus PC-Werkzeuge: erst Dateien wählen
            dateiauswahlStarten();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        List<Uri> u = uriesAusIntent(intent);
        if (u != null && !u.isEmpty()) {
            ladeUndSende(u);
        }
    }

    // ---------------------------------------------------------------- Dateiauswahl

    private void dateiauswahlStarten() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, DATEI_TYPEN);
        try {
            startActivityForResult(i, ANFRAGE_DATEIEN);
        } catch (Exception e) {
            meldungUndBeenden(R.string.hub_senden_kein_auswahl);
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != ANFRAGE_DATEIEN || res != RESULT_OK || data == null) {
            finish();
            return;
        }
        List<Uri> u = uriesAusIntent(data);
        if (u == null || u.isEmpty()) {
            finish();
            return;
        }
        ladeUndSende(u);
    }

    /** EXTRA_STREAM (eine/mehrere Uris) aus einem Intent; null = kein Teilen-Aufruf. */
    private static List<Uri> uriesAusIntent(Intent intent) {
        List<Uri> liste = new ArrayList<>();
        if (Intent.ACTION_SEND.equals(intent.getAction())) {
            Uri u = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (u != null) {
                liste.add(u);
            }
        } else if (Intent.ACTION_SEND_MULTIPLE.equals(intent.getAction())) {
            ArrayList<android.os.Parcelable> teile = intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (teile != null) {
                for (android.os.Parcelable p : teile) {
                    if (p instanceof Uri) {
                        liste.add((Uri) p);
                    }
                }
            }
        } else {
            return null;
        }
        return liste;
    }

    // ---------------------------------------------------------------- Laden und Senden

    @SuppressWarnings("deprecation")
    private void ladeUndSende(final List<Uri> uries) {
        final ProgressDialog warte = new ProgressDialog(this);
        warte.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        warte.setMax(100);
        warte.setCancelable(false);
        warte.setIndeterminate(true);
        warte.setMessage(getString(R.string.hub_senden_lade));
        warte.show();
        new Thread(() -> {
            final List<String> namen = new ArrayList<>();
            final List<byte[]> daten = new ArrayList<>();
            final List<String> fehler = new ArrayList<>();
            for (Uri u : uries) {
                String name = dateiname(u);
                if (!DateiRegeln.erlaubt(name)) {
                    fehler.add(name);
                    continue;
                }
                byte[] roh = ladeBytes(u);
                if (roh == null || roh.length == 0) {
                    fehler.add(name);
                    continue;
                }
                namen.add(name);
                daten.add(roh);
            }
            final int gesamt = namen.size();
            final List<String> fehlgeschlagen = new ArrayList<>();
            int gesendet = 0;
            // ZIP-Dateien: wie viele Dateien der PC daraus abgelegt bzw. übersprungen hat
            int zipGesendet = 0;
            int zipAbgelegt = 0;
            int zipUebersprungen = 0;
            HubDienst dienst = dienst();
            if (dienst != null) {
                for (int i = 0; i < gesamt; i++) {
                    final int nr = i;
                    final String dname = namen.get(i);
                    runOnUiThread(() -> {
                        warte.setIndeterminate(false);
                        warte.setProgress(0);
                        warte.setMessage(getString(R.string.hub_senden_fortschritt, nr + 1, gesamt, dname));
                    });
                    try {
                        UploadErgebnis ergebnis = dienst.dateiSenden(dname, daten.get(nr),
                                (bytes, gesamtBytes) -> {
                                    if (gesamtBytes <= 0) {
                                        return;
                                    }
                                    final int prozent = (int) (bytes * 100 / gesamtBytes);
                                    runOnUiThread(() -> {
                                        warte.setProgress(prozent);
                                        if (prozent >= 100) {
                                            // Upload fertig, der PC speichert/entpackt noch
                                            warte.setMessage(getString(R.string.hub_senden_verarbeite, dname));
                                            warte.setIndeterminate(true);
                                        }
                                    });
                                });
                        gesendet++;
                        if (DateiRegeln.istZip(namen.get(i))) {
                            zipGesendet++;
                            zipAbgelegt += ergebnis.namen.size();
                            zipUebersprungen += ergebnis.uebersprungen.size();
                        }
                    } catch (Exception e) {
                        fehlgeschlagen.add(namen.get(i));
                    }
                }
            }
            final int ok = gesendet;
            final int zipAnzahl = zipGesendet;
            final int zipDateien = zipAbgelegt;
            final int zipWeg = zipUebersprungen;
            runOnUiThread(() -> {
                warte.dismiss();
                ergebnisZeige(ok, fehler, fehlgeschlagen, dienst == null, zipAnzahl, zipDateien, zipWeg);
            });
        }).start();
    }

    private void ergebnisZeige(int gesendet, List<String> uebersprungen, List<String> fehlgeschlagen, boolean keinPc,
                               int zipAnzahl, int zipDateien, int zipUebersprungen) {
        if (keinPc) {
            meldungUndBeenden(R.string.hub_senden_kein_pc);
            return;
        }
        StringBuilder text = new StringBuilder();
        if (gesendet > 0) {
            text.append(getString(R.string.hub_senden_gesendet, gesendet));
        }
        if (zipAnzahl > 0) {
            if (text.length() > 0) {
                text.append("\n");
            }
            text.append(getString(R.string.hub_senden_zip, zipDateien, zipUebersprungen));
        }
        if (!uebersprungen.isEmpty()) {
            if (text.length() > 0) {
                text.append("\n");
            }
            text.append(getString(R.string.hub_senden_uebersprungen, uebersprungen.size()));
            text.append("\n");
            for (String n : uebersprungen) {
                text.append("• ").append(n).append("\n");
            }
        }
        if (!fehlgeschlagen.isEmpty()) {
            if (text.length() > 0) {
                text.append("\n");
            }
            text.append(getString(R.string.hub_senden_fehlgeschlagen, fehlgeschlagen.size()));
            text.append("\n");
            for (String n : fehlgeschlagen) {
                text.append("• ").append(n).append("\n");
            }
        }
        if (text.length() == 0) {
            meldungUndBeenden(R.string.hub_senden_keine_datei);
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.hub_senden_erfolg)
                .setMessage(text.toString())
                .setPositiveButton(android.R.string.ok, (d, w) -> finish())
                .show();
    }

    /** Den ersten gekoppelten PC nehmen (wie HubActivity.oeffneChats); null = keiner. */
    private HubDienst dienst() {
        if (pcUuid != null) {
            return new HubDienst(this, pcUuid, null);
        }
        ComputerDatabaseManager db = null;
        try {
            db = new ComputerDatabaseManager(this);
            for (ComputerDetails d : db.getAllComputers()) {
                if (new HubDienst(this, d).gekoppelt()) {
                    return new HubDienst(this, d);
                }
            }
        } catch (Exception ignored) {
            // Ohne Datenbank: kein PC
        } finally {
            if (db != null) {
                db.close();
            }
        }
        return null;
    }

    private void meldungUndBeenden(int textId) {
        Toast.makeText(this, textId, Toast.LENGTH_LONG).show();
        finish();
    }

    // ---------------------------------------------------------------- Datei-Details

    /** Dateiname aus dem ContentResolver (DISPLAY_NAME), Fallback „datei.pdf“. */
    private String dateiname(Uri u) {
        String name = null;
        Cursor c = null;
        try {
            c = getContentResolver().query(u, null, null, null, null);
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) {
                    name = c.getString(idx);
                }
            }
        } catch (Exception ignored) {
            // Fallback unten
        } finally {
            if (c != null) {
                c.close();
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
                typ = getContentResolver().getType(u);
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

    /** Bei content://media/… den letzten Pfadteil aus der URI nehmen. */
    private static String nameAusUri(Uri u) {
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

    private byte[] ladeBytes(Uri u) {
        InputStream in = null;
        try {
            in = getContentResolver().openInputStream(u);
            if (in == null) {
                return null;
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] puffer = new byte[64 * 1024];
            int n;
            while ((n = in.read(puffer)) > 0) {
                out.write(puffer, 0, n);
            }
            return out.toByteArray();
        } catch (Exception e) {
            return null;
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Exception ignored) {
                    // egal
                }
            }
        }
    }
}
