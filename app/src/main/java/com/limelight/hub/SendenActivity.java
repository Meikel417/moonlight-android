package com.limelight.hub;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.ClipData;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.widget.Toast;

import com.limelight.R;

import java.util.ArrayList;
import java.util.List;

/**
 * Sendet Dokumente an den PC (Hub-Dienst, POST /datei).
 * Wird aus PC-Werkzeuge („Dokument senden“) gestartet – dann öffnet sich
 * die System-Dateiauswahl – oder als Teilen-Ziel „An PC-Ablage“ mit
 * EXTRA_STREAM (eine oder mehrere Uris).
 * Das eigentliche Senden übernimmt der Vordergrund-Dienst {@link UploadDienst};
 * diese Activity zeigt nur den Fortschritt, solange sie offen ist.
 */
@SuppressWarnings("deprecation")
public class SendenActivity extends Activity {
    public static final String EXTRA_PC_UUID = "pc_uuid";
    public static final String EXTRA_PC_NAME = "pc_name";

    private static final int ANFRAGE_DATEIEN = 4712;
    private static final int ANFRAGE_BENACHRICHTIGUNG = 4713;
    private static final String POST_NOTIFICATIONS_PERM = "android.permission.POST_NOTIFICATIONS";
    private static final String[] DATEI_TYPEN = {"application/pdf", "image/jpeg", "image/png",
            "application/zip", "application/x-zip-compressed"};

    private String pcUuid;
    private String pcName;
    /** Fortschrittsdialog, solange die Activity offen ist; sonst null. */
    private ProgressDialog warte;
    private final UploadDienst.Beobachter beob = z -> runOnUiThread(() -> zeigeStand(z));

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        pcUuid = getIntent().getStringExtra(EXTRA_PC_UUID);
        pcName = getIntent().getStringExtra(EXTRA_PC_NAME);
        UploadDienst.anmelden(beob);

        if (UploadDienst.ACTION_STATUS.equals(getIntent().getAction())) {
            // Tippen auf die Benachrichtigung: nur Anzeige, keine Dateiauswahl
            zeigeStatus();
            return;
        }
        List<Uri> u = uriesAusIntent(getIntent());
        if (u != null) {
            // Teilen-Ziel: Dateien sind schon da
            if (u.isEmpty()) {
                meldungUndBeenden(R.string.hub_senden_keine_datei);
                return;
            }
            sende(u);
        } else {
            // Aus PC-Werkzeuge: erst Dateien wählen
            dateiauswahlStarten();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (UploadDienst.ACTION_STATUS.equals(intent.getAction())) {
            zeigeStatus();
            return;
        }
        List<Uri> u = uriesAusIntent(intent);
        if (u != null && !u.isEmpty()) {
            sende(u);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        UploadDienst.abmelden(beob);
        schliesseFortschritt();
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
        List<Uri> u = uriesAusAuswahl(data);
        if (u.isEmpty()) {
            meldungUndBeenden(R.string.hub_senden_keine_datei);
            return;
        }
        sende(u);
    }

    /**
     * Gewählte Dateien aus dem Ergebnis von {@link Intent#ACTION_OPEN_DOCUMENT}:
     * zuerst alle Uris aus der ClipData (Mehrfachauswahl), dazu {@code getData()},
     * falls nicht schon enthalten. Liefert immer eine Liste, nie null.
     */
    private static List<Uri> uriesAusAuswahl(Intent data) {
        List<Uri> liste = new ArrayList<>();
        ClipData clip = data.getClipData();
        if (clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) {
                Uri u = clip.getItemAt(i).getUri();
                if (u != null && !liste.contains(u)) {
                    liste.add(u);
                }
            }
        }
        Uri eine = data.getData();
        if (eine != null && !liste.contains(eine)) {
            liste.add(eine);
        }
        return liste;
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

    // ---------------------------------------------------------------- Senden und Anzeige

    /** Startet den Vordergrund-Dienst für diese Dateien und zeigt den Fortschritt. */
    private void sende(List<Uri> uris) {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(POST_NOTIFICATIONS_PERM) != PackageManager.PERMISSION_GRANTED) {
            // Ohne Erlaubnis läuft der Upload trotzdem, nur die Benachrichtigung fehlt
            requestPermissions(new String[]{POST_NOTIFICATIONS_PERM}, ANFRAGE_BENACHRICHTIGUNG);
        }
        UploadDienst.starte(this, pcUuid, new ArrayList<>(uris));
        zeigeFortschritt(null);
    }

    /** Tippen auf die Benachrichtigung: laufenden Stand zeigen, fertigen Stand als Ergebnis. */
    private void zeigeStatus() {
        UploadZaehler z = UploadDienst.aktuell;
        if (z == null) {
            finish();
            return;
        }
        if (z.fertig()) {
            zeigeErgebnis(z);
            return;
        }
        zeigeFortschritt(z);
    }

    /** Dialog anlegen, falls noch keiner offen ist, dann den Stand setzen. z null = noch nicht gestartet. */
    @SuppressWarnings("deprecation")
    private void zeigeFortschritt(UploadZaehler z) {
        if (isFinishing()) {
            return;
        }
        if (warte == null) {
            ProgressDialog d = new ProgressDialog(this);
            d.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
            d.setMax(100);
            d.setCancelable(false);
            d.setIndeterminate(true);
            d.setMessage(getString(R.string.hub_senden_lade));
            d.setButton(DialogInterface.BUTTON_NEGATIVE, getString(R.string.hub_senden_hintergrund),
                    (dlg, w) -> {
                        schliesseFortschritt();
                        finish();
                    });
            d.show();
            warte = d;
        }
        zeigeStand(z);
    }

    /** Dialog auf den Stand des Zählers setzen (UI-Thread). Ohne offenen Dialog passiert nichts. */
    private void zeigeStand(UploadZaehler z) {
        ProgressDialog d = warte;
        if (d == null || isFinishing()) {
            return;
        }
        if (z != null && z.fertig()) {
            schliesseFortschritt();
            zeigeErgebnis(z);
            return;
        }
        if (z == null || z.nr() == 0) {
            d.setIndeterminate(true);
            d.setMessage(getString(R.string.hub_senden_lade));
            return;
        }
        if (z.prozent() >= 100) {
            // Upload fertig, der PC speichert/entpackt noch
            d.setIndeterminate(true);
            d.setMessage(getString(R.string.hub_senden_verarbeite, z.name()));
            return;
        }
        d.setIndeterminate(false);
        d.setProgress(z.prozent());
        d.setMessage(getString(R.string.hub_upload_datei, z.nr(), z.gesamt(), z.name()));
    }

    private void schliesseFortschritt() {
        ProgressDialog d = warte;
        warte = null;
        if (d != null && d.isShowing()) {
            d.dismiss();
        }
    }

    private void zeigeErgebnis(UploadZaehler z) {
        if (isFinishing()) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.hub_senden_erfolg)
                .setMessage(UploadDienst.zusammenfassung(this, z))
                .setPositiveButton(android.R.string.ok, (d, w) -> finish())
                .show();
    }

    private void meldungUndBeenden(int textId) {
        Toast.makeText(this, textId, Toast.LENGTH_LONG).show();
        finish();
    }
}
