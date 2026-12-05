package com.limelight.hub;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;
import android.os.Parcelable;
import android.os.PowerManager;

import com.limelight.R;
import com.limelight.computers.ComputerDatabaseManager;
import com.limelight.nvstream.http.ComputerDetails;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Sendet Dateien an den PC im Vordergrund-Dienst. Die Activity kann geschlossen werden;
 * die Benachrichtigung zeigt den Fortschritt, Tippen darauf öffnet die Anzeige wieder.
 * Dateien werden direkt aus der Uri gestreamt (nie ganz im Speicher).
 */
public class UploadDienst extends Service {

    /** Wird über den Stand eines Sendevorgangs informiert (ggf. auf einem Hintergrund-Thread). */
    public interface Beobachter {
        void geaendert(UploadZaehler z);
    }

    /** Intent-Action, mit der die Benachrichtigung die Activity wieder öffnet. */
    public static final String ACTION_STATUS = "com.limelight.hub.UPLOAD_STATUS";

    static final String EXTRA_URIS = "uris";
    static final String EXTRA_PC_UUID = "pc_uuid";

    private static final String KANAL = "hub_upload";
    private static final int ID_LAUFEND = 4720;
    private static final int ID_ERGEBNIS = 4721;
    private static final long DROSSEL_MS = 500;

    private static final CopyOnWriteArrayList<Beobachter> beobachter = new CopyOnWriteArrayList<>();
    /** Der zuletzt gestartete Sendevorgang (auch wenn er schon fertig ist); null = keiner. */
    static volatile UploadZaehler aktuell;

    private static final class Auftrag {
        final String pcUuid;
        final ArrayList<Uri> uris;

        Auftrag(String pcUuid, ArrayList<Uri> uris) {
            this.pcUuid = pcUuid;
            this.uris = uris;
        }
    }

    /** Guarded by warteschlange. */
    private final List<Auftrag> warteschlange = new ArrayList<>();
    /** Guarded by warteschlange. */
    private boolean arbeitet;
    /** Nur aus dem Arbeits-Thread benutzt. */
    private long letzteMeldung;

    public static void anmelden(Beobachter b) {
        beobachter.add(b);
    }

    public static void abmelden(Beobachter b) {
        beobachter.remove(b);
    }

    /**
     * Startet den Dienst mit einem Sendeauftrag. Die Leserechte für die Uris gehen
     * über ClipData und FLAG_GRANT_READ_URI_PERMISSION an den Dienst.
     */
    public static void starte(Context ctx, String pcUuid, ArrayList<Uri> uris) {
        if (uris == null || uris.isEmpty()) {
            return;
        }
        Intent i = new Intent(ctx, UploadDienst.class);
        i.putParcelableArrayListExtra(EXTRA_URIS, uris);
        if (pcUuid != null) {
            i.putExtra(EXTRA_PC_UUID, pcUuid);
        }
        ClipData clip = null;
        for (Uri u : uris) {
            if (clip == null) {
                clip = ClipData.newRawUri("Dateien", u);
            } else {
                clip.addItem(new ClipData.Item(u));
            }
        }
        i.setClipData(clip);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (Build.VERSION.SDK_INT >= 26) {
            ctx.startForegroundService(i);
        } else {
            ctx.startService(i);
        }
    }

    /** Zusammenfassung eines Sendevorgangs (für Benachrichtigung und Activity). */
    public static String zusammenfassung(Context c, UploadZaehler z) {
        StringBuilder text = new StringBuilder();
        if (z.gesendet() > 0) {
            text.append(c.getString(R.string.hub_senden_gesendet, z.gesendet()));
        }
        if (z.zipAnzahl() > 0) {
            if (text.length() > 0) {
                text.append("\n");
            }
            text.append(c.getString(R.string.hub_senden_zip, z.zipAbgelegt(), z.zipUebersprungen()));
        }
        List<String> uebersprungen = z.uebersprungenListe();
        if (!uebersprungen.isEmpty()) {
            if (text.length() > 0) {
                text.append("\n");
            }
            text.append(c.getString(R.string.hub_senden_uebersprungen, uebersprungen.size()));
            text.append("\n");
            for (String n : uebersprungen) {
                text.append("• ").append(n).append("\n");
            }
        }
        List<String> fehlgeschlagen = z.fehlgeschlagen();
        if (!fehlgeschlagen.isEmpty()) {
            if (text.length() > 0) {
                text.append("\n");
            }
            text.append(c.getString(R.string.hub_senden_fehlgeschlagen, fehlgeschlagen.size()));
            text.append("\n");
            for (String n : fehlgeschlagen) {
                text.append("• ").append(n).append("\n");
            }
            if (z.letzterFehler() != null) {
                text.append(z.letzterFehler()).append("\n");
            }
        }
        if (text.length() == 0) {
            return c.getString(R.string.hub_senden_keine_datei);
        }
        return text.toString().trim();
    }

    /** Den ersten gekoppelten PC nehmen, wenn pcUuid null ist; null = keiner. */
    static HubDienst dienst(Context ctx, String pcUuid) {
        if (pcUuid != null) {
            return new HubDienst(ctx, pcUuid, null);
        }
        ComputerDatabaseManager db = null;
        try {
            db = new ComputerDatabaseManager(ctx);
            for (ComputerDetails d : db.getAllComputers()) {
                if (new HubDienst(ctx, d).gekoppelt()) {
                    return new HubDienst(ctx, d);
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

    @Override
    public void onCreate() {
        super.onCreate();
        legeKanalAn();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // Sofort in den Vordergrund, sonst beendet Android den Dienst nach wenigen Sekunden
        UploadZaehler laufend = aktuell;
        startVordergrund(baueLaufend(laufend != null && !laufend.fertig() ? laufend : null));

        Auftrag neu = auftragAus(intent);
        boolean starten = false;
        synchronized (warteschlange) {
            if (neu != null) {
                warteschlange.add(neu);
            }
            if (!arbeitet && !warteschlange.isEmpty()) {
                arbeitet = true;
                starten = true;
            }
        }
        boolean leerlauf;
        synchronized (warteschlange) {
            leerlauf = !arbeitet;
        }
        if (starten) {
            new Thread(this::arbeite, "hub-upload").start();
        } else if (leerlauf) {
            // Kein brauchbarer Auftrag und nichts in Arbeit: nicht als Vordergrund-Dienst hängen bleiben
            beendeVordergrund();
        }
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private static Auftrag auftragAus(Intent intent) {
        if (intent == null) {
            return null;
        }
        ArrayList<Parcelable> teile = intent.getParcelableArrayListExtra(EXTRA_URIS);
        if (teile == null || teile.isEmpty()) {
            return null;
        }
        ArrayList<Uri> uris = new ArrayList<>();
        for (Parcelable p : teile) {
            if (p instanceof Uri) {
                uris.add((Uri) p);
            }
        }
        if (uris.isEmpty()) {
            return null;
        }
        return new Auftrag(intent.getStringExtra(EXTRA_PC_UUID), uris);
    }

    /** Arbeits-Thread: Aufträge nacheinander, danach Dienst beenden. */
    private void arbeite() {
        PowerManager.WakeLock wl = null;
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "hub:upload");
            wl.acquire();
        } catch (Exception ignored) {
            // ohne Wake-Lock läuft es trotzdem
        }
        try {
            while (true) {
                Auftrag a;
                synchronized (warteschlange) {
                    if (warteschlange.isEmpty()) {
                        arbeitet = false;
                        break;
                    }
                    a = warteschlange.remove(0);
                }
                try {
                    verarbeite(a);
                } catch (RuntimeException e) {
                    // Einen fehlerhaften Auftrag überspringen, nicht den ganzen Dienst abbrechen
                }
            }
        } finally {
            if (wl != null && wl.isHeld()) {
                wl.release();
            }
        }
        beendeVordergrund();
    }

    private void verarbeite(Auftrag a) {
        final UploadZaehler z = new UploadZaehler(a.uris.size());
        aktuell = z;
        melde(z, true);
        HubDienst dienst = dienst(this, a.pcUuid);
        for (int i = 0; i < a.uris.size(); i++) {
            final Uri uri = a.uris.get(i);
            String name = UriInfo.dateiname(this, uri);
            z.starteDatei(i + 1, name);
            if (!DateiRegeln.erlaubt(name)) {
                z.uebersprungen(name);
                melde(z, true);
                continue;
            }
            long laenge = UriInfo.groesse(this, uri);
            if (laenge <= 0) {
                z.fehler(name, "Größe unbekannt");
                melde(z, true);
                continue;
            }
            if (laenge > DateiRegeln.maxGroesse(name)) {
                z.fehler(name, "zu groß");
                melde(z, true);
                continue;
            }
            if (dienst == null) {
                z.fehler(name, "Kein gekoppelter PC");
                melde(z, true);
                continue;
            }
            try {
                UploadErgebnis ergebnis = dienst.dateiSenden(name, laenge,
                        () -> getContentResolver().openInputStream(uri),
                        (bytes, gesamt) -> {
                            if (gesamt > 0) {
                                z.prozent((int) (bytes * 100 / gesamt));
                                melde(z, false);
                            }
                        });
                z.erfolg(name, ergebnis, DateiRegeln.istZip(name));
            } catch (Exception e) {
                z.fehler(name, e.getMessage());
            }
            melde(z, true);
        }
        z.setzeFertig();
        melde(z, true);
        postErgebnis(z);
    }

    /**
     * Benachrichtigung und Beobachter informieren. Ohne sofort wird gedrosselt
     * (höchstens alle 500 ms), bei 100 % immer.
     */
    private void melde(UploadZaehler z, boolean sofort) {
        long jetzt = System.currentTimeMillis();
        if (!sofort && jetzt - letzteMeldung < DROSSEL_MS && z.prozent() < 100) {
            return;
        }
        letzteMeldung = jetzt;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.notify(ID_LAUFEND, baueLaufend(z));
        for (Beobachter b : beobachter) {
            b.geaendert(z);
        }
    }

    @SuppressWarnings("deprecation")
    private void startVordergrund(Notification n) {
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(ID_LAUFEND, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(ID_LAUFEND, n);
        }
    }

    @SuppressWarnings("deprecation")
    private void beendeVordergrund() {
        if (Build.VERSION.SDK_INT >= 24) {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } else {
            stopForeground(true);
        }
        stopSelf();
    }

    /** Laufende Benachrichtigung; z null = noch keine Datei gestartet. */
    @SuppressWarnings("deprecation")
    private Notification baueLaufend(UploadZaehler z) {
        Notification.Builder b = baue()
                .setContentTitle(getString(R.string.hub_upload_titel))
                .setSmallIcon(android.R.drawable.stat_sys_upload)
                .setOngoing(true)
                .setContentIntent(oeffnePendingIntent());
        if (Build.VERSION.SDK_INT >= 26) {
            b.setOnlyAlertOnce(true);
        }
        if (z == null || z.nr() == 0) {
            b.setContentText(getString(R.string.hub_senden_lade)).setProgress(0, 0, true);
        } else if (z.prozent() >= 100) {
            b.setContentText(getString(R.string.hub_senden_verarbeite, z.name())).setProgress(0, 0, true);
        } else {
            b.setContentText(getString(R.string.hub_upload_datei, z.nr(), z.gesamt(), z.name()))
                    .setProgress(100, z.prozent(), false);
        }
        return b.build();
    }

    /** Ergebnis-Benachrichtigung nach einem Sendevorgang. */
    @SuppressWarnings("deprecation")
    private void postErgebnis(UploadZaehler z) {
        String text = zusammenfassung(this, z);
        Notification n = baue()
                .setContentTitle(getString(R.string.hub_upload_fertig_titel))
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setSmallIcon(android.R.drawable.stat_sys_upload_done)
                .setAutoCancel(true)
                .setContentIntent(oeffnePendingIntent())
                .build();
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.notify(ID_ERGEBNIS, n);
    }

    @SuppressWarnings("deprecation")
    private Notification.Builder baue() {
        if (Build.VERSION.SDK_INT >= 26) {
            return new Notification.Builder(this, KANAL);
        }
        return new Notification.Builder(this);
    }

    private void legeKanalAn() {
        if (Build.VERSION.SDK_INT < 26) {
            return;
        }
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        NotificationChannel k = new NotificationChannel(KANAL,
                getString(R.string.hub_upload_kanal), NotificationManager.IMPORTANCE_LOW);
        nm.createNotificationChannel(k);
    }

    private PendingIntent oeffnePendingIntent() {
        Intent i = new Intent(this, SendenActivity.class);
        i.setAction(ACTION_STATUS);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.getActivity(this, 0, i, flags);
    }
}
