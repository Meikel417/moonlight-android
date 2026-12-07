package com.limelight.hub;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.app.Service;
import android.content.ComponentName;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.limelight.PcView;
import com.limelight.R;
import com.limelight.computers.ComputerDatabaseManager;
import com.limelight.computers.ComputerManagerListener;
import com.limelight.computers.ComputerManagerService;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvApp;
import com.limelight.nvstream.http.NvHTTP;
import com.limelight.utils.CacheHelper;
import com.limelight.utils.ServerHelper;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Startbildschirm der Hub-App: oben Statuszeile (Tailscale, Heim-WLAN, welcher PC läuft),
 * darunter die Kacheln.
 */
public class HubActivity extends Activity {
    private static final int ANFRAGE_STANDORT = 4711;
    private static final long STATUS_INTERVALL_MS = 3000;
    private static final long TAILSCALE_WARTEZEIT_MS = 2500;
    private static final String HA_PREFS = "hub_einstellungen";
    private static final MediaType HA_JSON = MediaType.parse("application/json; charset=utf-8");
    private static final OkHttpClient HA_CLIENT = new OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .build();

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<String, ComputerDetails> computer = new LinkedHashMap<>();

    private TextView chipTailscale;
    private TextView chipWlan;
    private TextView chipPc;
    private LinearLayout kachelBereich;
    private TextView updateChip;

    private ComputerManagerService.ComputerManagerBinder managerBinder;
    private boolean imVordergrund;
    private boolean pollingLaeuft;

    // PC wecken: Zustand des laufenden Ablaufs (siehe starteWeckAblauf)
    private ProgressDialog weckDialog;
    private boolean weckLaeuft;
    private int weckNr;
    private String weckUuid;
    private ComputerDetails weckZiel;
    private boolean weckGeweckt;
    private long weckZeitWecken;
    // Etappe c: Windows-Start über den laufenden Fedora-Hub
    private boolean weckWinbootGeprueft;
    private boolean weckWinbootPruefungLaeuft;
    private boolean weckPartnerKannWinboot;
    private long weckLetztePruefung;
    private boolean weckWinbootGesendet;
    private long weckZeitWinboot;
    private boolean weckFrageOffen;
    private AlertDialog weckFrageDialog;

    private final Runnable statusAktualisieren = new Runnable() {
        @Override
        public void run() {
            zeigeNetzStatus();
            if (imVordergrund) {
                handler.postDelayed(this, STATUS_INTERVALL_MS);
            }
        }
    };

    private final ServiceConnection serviceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            final ComputerManagerService.ComputerManagerBinder lokal =
                    (ComputerManagerService.ComputerManagerBinder) binder;
            new Thread(() -> {
                lokal.waitForReady();
                runOnUiThread(() -> {
                    managerBinder = lokal;
                    starteAbfrage();
                });
            }).start();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            managerBinder = null;
            pollingLaeuft = false;
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_hub);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            getWindow().setStatusBarColor(getResources().getColor(R.color.hub_hintergrund));
            getWindow().setNavigationBarColor(getResources().getColor(R.color.hub_hintergrund));
        }

        chipTailscale = findViewById(R.id.hubChipTailscale);
        chipWlan = findViewById(R.id.hubChipWlan);
        chipPc = findViewById(R.id.hubChipPc);
        kachelBereich = findViewById(R.id.hubKacheln);

        chipTailscale.setOnClickListener(v -> tailscaleAntippen());
        chipWlan.setOnClickListener(v -> wlanAntippen());
        // Langer Druck auf den PC-Chip: Home-Assistant-Adresse/Token eintragen (ohne PC auszuschalten)
        chipPc.setOnLongClickListener(v -> {
            frageHaEinstellungen(null);
            return true;
        });
        findViewById(R.id.hubMoonlightAnsicht).setOnClickListener(v -> oeffneMoonlightAnsicht());

        // Update: beim Start still nachsehen, Titel antippen = von Hand nachsehen
        updateChip = findViewById(R.id.hubUpdate);
        findViewById(R.id.hubTitel).setOnClickListener(v -> pruefeUpdate(true));
        pruefeUpdate(false);

        // Absturz beim letzten Mal? Dann Bericht zeigen. Langer Druck auf den Titel zeigt ihn nochmal.
        findViewById(R.id.hubTitel).setOnLongClickListener(v -> {
            AbsturzMelder.zeigeLetztenBericht(this);
            return true;
        });
        AbsturzMelder.zeigeNeuenBericht(this);

        ladeGespeicherteComputer();
        baueKacheln();

        bindService(new Intent(this, ComputerManagerService.class), serviceConnection,
                Service.BIND_AUTO_CREATE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        imVordergrund = true;
        handler.removeCallbacks(statusAktualisieren);
        handler.post(statusAktualisieren);
        starteAbfrage();
    }

    @Override
    protected void onPause() {
        super.onPause();
        imVordergrund = false;
        handler.removeCallbacks(statusAktualisieren);
        stoppeAbfrage();
        beendeWeckAblauf();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (managerBinder != null) {
            stoppeAbfrage();
            unbindService(serviceConnection);
            managerBinder = null;
        }
    }

    // ---------------------------------------------------------------- Computer

    private void ladeGespeicherteComputer() {
        ComputerDatabaseManager db = null;
        try {
            db = new ComputerDatabaseManager(this);
            for (ComputerDetails d : db.getAllComputers()) {
                computer.put(d.uuid, d);
            }
        } catch (Exception e) {
            // Ohne gespeicherte Computer zeigen wir einfach nur die festen Kacheln
        } finally {
            if (db != null) {
                db.close();
            }
        }
    }

    private void starteAbfrage() {
        if (managerBinder == null || pollingLaeuft || !imVordergrund) {
            return;
        }
        managerBinder.startPolling(new ComputerManagerListener() {
            @Override
            public void notifyComputerUpdated(final ComputerDetails details) {
                runOnUiThread(() -> {
                    if (details.uuid == null) {
                        return;
                    }
                    computer.put(details.uuid, new ComputerDetails(details));
                    baueKacheln();
                    zeigePcStatus();
                });
            }
        });
        pollingLaeuft = true;
    }

    private void stoppeAbfrage() {
        if (managerBinder != null && pollingLaeuft) {
            managerBinder.stopPolling();
            pollingLaeuft = false;
        }
    }

    // ---------------------------------------------------------------- Statuszeile

    private void zeigeNetzStatus() {
        boolean vpn = NetzStatus.vpnAktiv(this);
        setzeChip(chipTailscale, vpn ? getString(R.string.hub_tailscale_an) : getString(R.string.hub_tailscale_aus),
                vpn ? R.color.hub_ok : R.color.hub_warnung);

        boolean keinHeimWlan = NetzStatus.heimWlans(this).isEmpty();
        if (!NetzStatus.wlanVerbunden(this)) {
            setzeChip(chipWlan, getString(R.string.hub_wlan_keins), R.color.hub_text_gedimmt);
        } else if (keinHeimWlan || !NetzStatus.standortErlaubt(this)) {
            setzeChip(chipWlan, getString(R.string.hub_wlan_unbekannt), R.color.hub_text_gedimmt);
        } else if (NetzStatus.imHeimWlan(this)) {
            setzeChip(chipWlan, getString(R.string.hub_wlan_heim), R.color.hub_ok);
        } else {
            setzeChip(chipWlan, getString(R.string.hub_wlan_fremd), R.color.hub_warnung);
        }

        zeigePcStatus();
    }

    private void zeigePcStatus() {
        List<String> laufend = new ArrayList<>();
        for (ComputerDetails d : computer.values()) {
            if (d.state == ComputerDetails.State.ONLINE) {
                laufend.add(d.name);
            }
        }
        if (laufend.isEmpty()) {
            setzeChip(chipPc, getString(R.string.hub_pc_keiner), R.color.hub_text_gedimmt);
        } else {
            setzeChip(chipPc, getString(R.string.hub_pc_laeuft, android.text.TextUtils.join(", ", laufend)), R.color.hub_ok);
        }
    }

    private void setzeChip(TextView chip, String text, int farbe) {
        chip.setText(text);
        chip.setTextColor(getResources().getColor(farbe));
    }

    private void tailscaleAntippen() {
        if (!NetzStatus.tailscaleInstalliert(this)) {
            Toast.makeText(this, R.string.hub_tailscale_fehlt, Toast.LENGTH_LONG).show();
            return;
        }
        if (NetzStatus.vpnAktiv(this)) {
            NetzStatus.tailscaleOeffnen(this);
            return;
        }
        tailscaleEinschaltenUndDann(null);
    }

    /** Schaltet Tailscale ein und führt danach {@code danach} aus. Klappt es nicht, öffnet sich Tailscale. */
    private void tailscaleEinschaltenUndDann(final Runnable danach) {
        Toast.makeText(this, R.string.hub_tailscale_verbinde, Toast.LENGTH_SHORT).show();
        try {
            NetzStatus.tailscaleEinschalten(this);
        } catch (Exception ignored) {
            // Manche Tailscale-Versionen kennen den Befehl nicht, dann hilft nur die App
        }
        handler.postDelayed(() -> {
            zeigeNetzStatus();
            if (NetzStatus.vpnAktiv(this)) {
                if (danach != null) {
                    danach.run();
                }
            } else {
                Toast.makeText(this, R.string.hub_tailscale_selbst, Toast.LENGTH_LONG).show();
                NetzStatus.tailscaleOeffnen(this);
            }
        }, TAILSCALE_WARTEZEIT_MS);
    }

    private void wlanAntippen() {
        if (!NetzStatus.wlanVerbunden(this)) {
            Toast.makeText(this, R.string.hub_wlan_keins_hinweis, Toast.LENGTH_SHORT).show();
            return;
        }
        if (!NetzStatus.standortErlaubt(this)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                new AlertDialog.Builder(this)
                        .setTitle(R.string.hub_wlan_dialog_titel)
                        .setMessage(R.string.hub_wlan_berechtigung)
                        .setPositiveButton(R.string.hub_ok, (d, w) -> requestPermissions(
                                new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION}, ANFRAGE_STANDORT))
                        .setNegativeButton(R.string.hub_abbrechen, null)
                        .show();
            }
            return;
        }
        frageHeimWlanSpeichern();
    }

    /** Zeigt die gespeicherten Heim-WLANs: aktuelles hinzufügen, gespeicherte antippen zum Entfernen. */
    private void frageHeimWlanSpeichern() {
        final String ssid = NetzStatus.aktuellesWlan(this);
        final String[] liste = NetzStatus.heimWlans(this).toArray(new String[0]);

        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(R.string.hub_wlan_liste_titel)
                .setNegativeButton(R.string.hub_schliessen, null);
        if (liste.length == 0) {
            b.setMessage(R.string.hub_wlan_liste_leer);
        } else {
            b.setItems(liste, (d, welches) -> frageHeimWlanEntfernen(liste[welches]));
        }
        if (ssid == null) {
            Toast.makeText(this, R.string.hub_wlan_name_fehlt, Toast.LENGTH_LONG).show();
        } else if (!NetzStatus.heimWlans(this).contains(ssid)) {
            b.setPositiveButton(getString(R.string.hub_wlan_hinzufuegen, ssid), (d, w) -> {
                NetzStatus.heimWlanHinzufuegen(this, ssid);
                zeigeNetzStatus();
            });
        }
        b.show();
    }

    private void frageHeimWlanEntfernen(final String ssid) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.hub_wlan_liste_titel)
                .setMessage(getString(R.string.hub_wlan_entfernen_frage, ssid))
                .setPositiveButton(R.string.hub_entfernen, (d, w) -> {
                    NetzStatus.heimWlanEntfernen(this, ssid);
                    zeigeNetzStatus();
                })
                .setNegativeButton(R.string.hub_abbrechen, null)
                .show();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == ANFRAGE_STANDORT && NetzStatus.standortErlaubt(this)) {
            frageHeimWlanSpeichern();
        }
    }

    // ---------------------------------------------------------------- Kacheln

    private void baueKacheln() {
        kachelBereich.removeAllViews();

        List<View> kacheln = new ArrayList<>();
        for (final ComputerDetails d : computer.values()) {
            kacheln.add(hostKachel(d));
        }
        if (kacheln.isEmpty()) {
            kacheln.add(kachel(getString(R.string.hub_kachel_moonlight_icon), getString(R.string.hub_kachel_host_hinzufuegen),
                    getString(R.string.hub_kachel_host_hinzufuegen_info), true, v -> oeffneMoonlightAnsicht(), null));
        }
        kacheln.add(kachel(getString(R.string.hub_kachel_chats_icon), getString(R.string.hub_kachel_chats),
                getString(R.string.hub_kachel_chats_info), false,
                v -> mitHeimnetz(() -> oeffneChats(false)),
                v -> {
                    mitHeimnetz(() -> oeffneChats(true));
                    return true;
                }));
        kacheln.add(kachel(getString(R.string.hub_kachel_sprache_icon), getString(R.string.hub_kachel_sprache),
                getString(R.string.hub_bald_stufe3), false,
                v -> Toast.makeText(this, R.string.hub_sprache_bald, Toast.LENGTH_SHORT).show(), null));
        kacheln.add(kachel(getString(R.string.hub_kachel_befehle_icon), getString(R.string.hub_kachel_befehle),
                getString(R.string.hub_befehle_info), false,
                v -> mitHeimnetz(() -> new PcWerkzeuge(this).oeffneBefehle(new ArrayList<>(computer.values()), false)),
                v -> {
                    mitHeimnetz(() -> new PcWerkzeuge(this).oeffneBefehle(new ArrayList<>(computer.values()), true));
                    return true;
                }));
        kacheln.add(kachel(getString(R.string.hub_kachel_werkzeuge_icon), getString(R.string.hub_kachel_werkzeuge),
                getString(R.string.hub_werkzeuge_info), false,
                v -> mitHeimnetz(() -> new PcWerkzeuge(this).oeffneWerkzeuge(new ArrayList<>(computer.values()), false)),
                v -> {
                    mitHeimnetz(() -> new PcWerkzeuge(this).oeffneWerkzeuge(new ArrayList<>(computer.values()), true));
                    return true;
                }));

        // Immer zwei Kacheln pro Reihe
        LinearLayout reihe = null;
        for (int i = 0; i < kacheln.size(); i++) {
            if (i % 2 == 0) {
                reihe = new LinearLayout(this);
                reihe.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                rp.topMargin = dp(12);
                kachelBereich.addView(reihe, rp);
            }
            LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(0, dp(104), 1f);
            if (i % 2 == 1) {
                kp.leftMargin = dp(12);
            }
            reihe.addView(kacheln.get(i), kp);
        }
        if (kacheln.size() % 2 == 1 && reihe != null) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(104), 1f);
            lp.leftMargin = dp(12);
            reihe.addView(new View(this), lp);
        }
    }

    private View hostKachel(final ComputerDetails d) {
        String info;
        boolean aktiv;
        if (d.state == ComputerDetails.State.ONLINE) {
            info = getString(R.string.hub_host_laeuft);
            aktiv = true;
        } else if (d.state == ComputerDetails.State.OFFLINE) {
            info = getString(R.string.hub_host_aus);
            aktiv = false;
        } else {
            info = getString(R.string.hub_host_pruefe);
            aktiv = false;
        }
        return kachel(getString(R.string.hub_kachel_host_icon), d.name, info, aktiv,
                v -> {
                    if (d.state == ComputerDetails.State.ONLINE) {
                        mitHeimnetz(() -> starteDesktop(d));
                    } else {
                        starteWeckAblauf(d);
                    }
                },
                v -> {
                    mitHeimnetz(() -> oeffneAppListe(d));
                    return true;
                });
    }

    private View kachel(String icon, String titel, String info, boolean hervorgehoben,
                        View.OnClickListener klick, View.OnLongClickListener langerKlick) {
        LinearLayout k = new LinearLayout(this);
        k.setOrientation(LinearLayout.VERTICAL);
        k.setGravity(Gravity.CENTER_VERTICAL);
        k.setPadding(dp(16), dp(12), dp(16), dp(12));
        k.setBackgroundResource(hervorgehoben ? R.drawable.bg_hub_kachel_aktiv : R.drawable.bg_hub_kachel);
        k.setClickable(true);
        k.setFocusable(true);
        k.setOnClickListener(klick);
        if (langerKlick != null) {
            k.setOnLongClickListener(langerKlick);
        }

        TextView i = new TextView(this);
        i.setText(icon);
        i.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        k.addView(i);

        TextView t = new TextView(this);
        t.setText(titel);
        t.setTextColor(getResources().getColor(R.color.hub_text));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tp.topMargin = dp(4);
        k.addView(t, tp);

        TextView s = new TextView(this);
        s.setText(info);
        s.setTextColor(getResources().getColor(hervorgehoben ? R.color.hub_akzent : R.color.hub_text_gedimmt));
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        s.setSingleLine(true);
        s.setEllipsize(android.text.TextUtils.TruncateAt.END);
        k.addView(s);

        return k;
    }

    // ---------------------------------------------------------------- Aktionen

    /** Führt {@code aktion} aus, wenn das Heimnetz erreichbar ist; sonst wird nach Tailscale gefragt. */
    private void mitHeimnetz(final Runnable aktion) {
        boolean erreichbar = NetzStatus.vpnAktiv(this)
                || (NetzStatus.heimWlans(this).isEmpty() ? NetzStatus.wlanVerbunden(this) : NetzStatus.imHeimWlan(this));
        if (erreichbar) {
            aktion.run();
            return;
        }
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(R.string.hub_nicht_daheim_titel)
                .setMessage(R.string.hub_nicht_daheim_text)
                .setNeutralButton(R.string.hub_trotzdem, (d, w) -> aktion.run())
                .setNegativeButton(R.string.hub_abbrechen, null);
        if (NetzStatus.tailscaleInstalliert(this)) {
            b.setPositiveButton(R.string.hub_tailscale_einschalten, (d, w) -> tailscaleEinschaltenUndDann(aktion));
        }
        b.show();
    }

    /** Öffnet die Chat-Liste. PC per PcVorwahl: antippen oder (langer Druck) anderen PC wählen. */
    private void oeffneChats(boolean anderenWaehlen) {
        List<ComputerDetails> pcs = new ArrayList<>(computer.values());
        PcVorwahl.Ergebnis<ComputerDetails> wahl = anderenWaehlen
                ? PcVorwahl.andere(pcs, pc -> pc.state == ComputerDetails.State.ONLINE)
                : PcVorwahl.antippen(pcs, pc -> pc.state == ComputerDetails.State.ONLINE);
        if (wahl.direkt != null) {
            starteChats(wahl.direkt);
            return;
        }
        final List<ComputerDetails> auswahl = wahl.auswahl;
        if (auswahl.isEmpty()) {
            Toast.makeText(this, R.string.hub_chats_kein_pc, Toast.LENGTH_LONG).show();
            return;
        }
        String[] namen = new String[auswahl.size()];
        for (int i = 0; i < auswahl.size(); i++) {
            namen[i] = auswahl.get(i).name;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.hub_werkzeuge_pc_waehlen)
                .setItems(namen, (d, w) -> starteChats(auswahl.get(w)))
                .show();
    }

    private void starteChats(ComputerDetails pc) {
        Intent i = new Intent(this, ChatListeActivity.class);
        i.putExtra(ChatListeActivity.EXTRA_PC_UUID, pc.uuid);
        i.putExtra(ChatListeActivity.EXTRA_PC_NAME, pc.name);
        startActivity(i);
    }

    // ---------------------------------------------------------------- PC wecken

    /**
     * Weckt einen ausgeschalteten PC über Home Assistant und wartet, bis er online ist; dann
     * öffnet sich der Desktop. Ein Handler tickt jede Sekunde und entscheidet
     * über den nächsten Schritt (WeckAblauf.naechster).
     */
    private void starteWeckAblauf(final ComputerDetails d) {
        if (weckLaeuft) {
            return;
        }
        SharedPreferences einst = getSharedPreferences(HA_PREFS, MODE_PRIVATE);
        if (HaWecken.fehlendeEinstellung(einst.getString("ha_url", ""), einst.getString("ha_token", "")) != null) {
            frageHaEinstellungen(d);
            return;
        }
        weckLaeuft = true;
        weckNr++;
        weckUuid = d.uuid;
        weckZiel = d;
        weckGeweckt = false;
        weckZeitWecken = 0;
        weckWinbootGeprueft = false;
        weckWinbootPruefungLaeuft = false;
        weckPartnerKannWinboot = false;
        weckLetztePruefung = 0;
        weckWinbootGesendet = false;
        weckZeitWinboot = 0;
        weckFrageOffen = false;
        weckDialog = new ProgressDialog(this);
        weckDialog.setTitle(R.string.hub_wecken_titel);
        weckDialog.setMessage(getString(R.string.hub_wecken_wecken));
        weckDialog.setCancelable(false);
        weckDialog.setButton(DialogInterface.BUTTON_NEGATIVE, getString(R.string.hub_abbrechen),
                (dl, w) -> beendeWeckAblauf());
        weckDialog.show();
        handler.post(weckTick);
    }

    private final Runnable weckTick = new Runnable() {
        @Override
        public void run() {
            if (!weckLaeuft) {
                return;
            }
            weckSchritt();
            if (weckLaeuft) {
                handler.postDelayed(this, 1000);
            }
        }
    };

    private void weckSchritt() {
        ComputerDetails ziel = computer.get(weckUuid);
        if (ziel == null) {
            ziel = weckZiel;
        }
        final ComputerDetails partner = findePartner(ziel);
        boolean partnerOnline = partner != null && partner.state == ComputerDetails.State.ONLINE;

        if (weckFrageOffen) {
            return;
        }
        if (weckWinbootPruefungLaeuft) {
            if (weckDialog != null && partner != null) {
                weckDialog.setMessage(getString(R.string.hub_wecken_pruefe, partner.name));
            }
            return;
        }
        if (partnerOnline && !weckWinbootGeprueft && ziel.state != ComputerDetails.State.ONLINE) {
            if (SystemClock.elapsedRealtime() - weckLetztePruefung < 5000) {
                return;
            }
            if (!new HubDienst(this, partner).gekoppelt()) {
                weckWinbootGeprueft = true;
            } else {
                pruefeWinboot(partner);
                return;
            }
        }

        int sekWecken = weckGeweckt ? (int) ((SystemClock.elapsedRealtime() - weckZeitWecken) / 1000) : 0;
        int sekWinboot = weckWinbootGesendet ? (int) ((SystemClock.elapsedRealtime() - weckZeitWinboot) / 1000) : 0;
        WeckAblauf.Schritt schritt = WeckAblauf.naechster(
                ziel.state == ComputerDetails.State.ONLINE,
                partnerOnline,
                weckPartnerKannWinboot,
                weckGeweckt,
                weckWinbootGesendet,
                sekWecken,
                sekWinboot);
        switch (schritt) {
            case VERBINDEN:
                beendeWeckAblauf();
                starteDesktop(ziel);
                break;
            case WECKEN:
                sendeWeckSignal();
                break;
            case WINBOOT:
                sendeWinboot(partner);
                break;
            case FRAGE_WINBOOT:
                frageWinboot(partner);
                break;
            case WARTEN:
                if (weckDialog != null) {
                    weckDialog.setMessage(weckWinbootGesendet
                            ? getString(R.string.hub_wecken_winboot_warten, sekWinboot)
                            : getString(R.string.hub_wecken_warten, sekWecken));
                }
                break;
            case PARTNER_LAEUFT:
                beendeWeckAblauf();
                Toast.makeText(this, getString(R.string.hub_wecken_partner_laeuft, partner.name),
                        Toast.LENGTH_LONG).show();
                break;
            case ZEIT_UM:
                beendeWeckAblauf();
                Toast.makeText(this, weckWinbootGesendet
                        ? R.string.hub_wecken_winboot_zeit_um : R.string.hub_wecken_zeit_um,
                        Toast.LENGTH_LONG).show();
                break;
        }
    }

    /** Fragt im Hintergrund, ob der Partner (Fedora-Hub) einen Befehl „windows“ hat. */
    private void pruefeWinboot(final ComputerDetails partner) {
        final int nr = weckNr;
        weckWinbootPruefungLaeuft = true;
        new Thread(() -> {
            boolean kann = false;
            boolean fehler = false;
            try {
                for (HubDienst.Befehl b : new HubDienst(this, partner).befehle()) {
                    if ("windows".equals(b.id)) {
                        kann = true;
                        break;
                    }
                }
            } catch (Exception e) {
                fehler = true;
            }
            final boolean kannFinal = kann;
            final boolean fehlerFinal = fehler;
            runOnUiThread(() -> {
                if (!weckLaeuft || nr != weckNr) {
                    return;
                }
                weckWinbootPruefungLaeuft = false;
                weckLetztePruefung = SystemClock.elapsedRealtime();
                if (!fehlerFinal) {
                    weckPartnerKannWinboot = kannFinal;
                    weckWinbootGeprueft = true;
                } else if (weckGeweckt && SystemClock.elapsedRealtime() - weckZeitWecken < WeckAblauf.WECK_SEKUNDEN * 1000L) {
                    // Fedora-Dienst startet nach dem Wecken vielleicht noch: in 5 s erneut prüfen (bis zur Weck-Zeitgrenze)
                    weckWinbootGeprueft = false;
                } else {
                    weckPartnerKannWinboot = false;
                    weckWinbootGeprueft = true;
                }
            });
        }).start();
    }

    /** Fragt, ob der laufende Fedora-PC in Windows neu starten soll. Nicht abbrechbar, nur Ja/Nein. */
    private void frageWinboot(final ComputerDetails partner) {
        weckFrageOffen = true;
        weckFrageDialog = new AlertDialog.Builder(this)
                .setTitle(R.string.hub_wecken_titel)
                .setMessage(getString(R.string.hub_wecken_frage_winboot, partner.name))
                .setCancelable(false)
                .setPositiveButton(R.string.hub_ja, (d, w) -> {
                    weckFrageOffen = false;
                    weckFrageDialog = null;
                    sendeWinboot(partner);
                })
                .setNegativeButton(R.string.hub_nein, (d, w) -> beendeWeckAblauf())
                .show();
    }

    /** Schickt den Befehl „windows“ an den Partner-Hub, im Hintergrund. Fehler beenden den Ablauf. */
    private void sendeWinboot(final ComputerDetails partner) {
        weckWinbootGesendet = true;
        weckZeitWinboot = SystemClock.elapsedRealtime();
        final int nr = weckNr;
        new Thread(() -> {
            try {
                new HubDienst(this, partner).fuehreAus("windows");
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (!weckLaeuft || nr != weckNr) {
                        return;
                    }
                    beendeWeckAblauf();
                    Toast.makeText(this, R.string.hub_wecken_winboot_fehler, Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }

    /** Anderer Eintrag mit derselben MAC (Fedora und Windows teilen die Hardware). */
    private ComputerDetails findePartner(ComputerDetails ziel) {
        for (ComputerDetails x : computer.values()) {
            if (x.uuid != null && !x.uuid.equals(ziel.uuid)
                    && WeckAblauf.gleicheMac(ziel.macAddress, x.macAddress)) {
                return x;
            }
        }
        return null;
    }

    /** Schickt den Weck-Befehl an Home Assistant, im Hintergrund. Fehler beenden den Ablauf. */
    private void sendeWeckSignal() {
        SharedPreferences einst = getSharedPreferences(HA_PREFS, MODE_PRIVATE);
        final String url = HaWecken.dienstUrl(einst.getString("ha_url", ""));
        final String token = einst.getString("ha_token", "");
        final int nr = weckNr;
        weckGeweckt = true;
        weckZeitWecken = SystemClock.elapsedRealtime();
        new Thread(() -> {
            String fehler = "fehler";
            try {
                Request req = new Request.Builder()
                        .url(url)
                        .header("Authorization", "Bearer " + token)
                        .post(RequestBody.create(HaWecken.koerper(), HA_JSON))
                        .build();
                try (Response resp = HA_CLIENT.newCall(req).execute()) {
                    fehler = HaWecken.deuteAntwort(resp.code());
                }
            } catch (Exception e) {
                fehler = "fehler";
            }
            final String ergebnis = fehler;
            runOnUiThread(() -> {
                if (!weckLaeuft || nr != weckNr || ergebnis == null) {
                    return;
                }
                weckFehlerMelden(ergebnis);
            });
        }).start();
    }

    private void weckFehlerMelden(String art) {
        ComputerDetails ziel = weckZiel;
        beendeWeckAblauf();
        if ("token".equals(art)) {
            Toast.makeText(this, R.string.hub_wecken_fehler_token, Toast.LENGTH_LONG).show();
            frageHaEinstellungen(ziel);
            return;
        }
        Toast.makeText(this, "skript".equals(art) ? R.string.hub_wecken_fehler_skript
                : R.string.hub_wecken_fehler_netz, Toast.LENGTH_LONG).show();
    }

    private void beendeWeckAblauf() {
        weckLaeuft = false;
        weckFrageOffen = false;
        handler.removeCallbacks(weckTick);
        if (weckDialog != null) {
            weckDialog.dismiss();
            weckDialog = null;
        }
        if (weckFrageDialog != null) {
            weckFrageDialog.dismiss();
            weckFrageDialog = null;
        }
    }

    /** Adresse und Token von Home Assistant. Ein leeres Token lässt das alte stehen. Das Token wird nie angezeigt. */
    private void frageHaEinstellungen(final ComputerDetails ziel) {
        final SharedPreferences einst = getSharedPreferences(HA_PREFS, MODE_PRIVATE);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), dp(8), dp(20), 0);

        final EditText url = new EditText(this);
        url.setSingleLine(true);
        url.setHint(R.string.hub_ha_url_hinweis);
        url.setText(einst.getString("ha_url", ""));
        form.addView(url);

        final EditText token = new EditText(this);
        token.setSingleLine(true);
        token.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        token.setHint(R.string.hub_ha_token_hinweis);
        form.addView(token);

        new AlertDialog.Builder(this)
                .setTitle(R.string.hub_ha_titel)
                .setView(form)
                .setPositiveButton(R.string.hub_speichern, (d, w) -> {
                    SharedPreferences.Editor e = einst.edit();
                    e.putString("ha_url", url.getText().toString().trim());
                    String neuerToken = token.getText().toString().trim();
                    if (!neuerToken.isEmpty()) {
                        e.putString("ha_token", neuerToken);
                    }
                    e.apply();
                    if (ziel != null) {
                        starteWeckAblauf(ziel);
                    } else {
                        Toast.makeText(this, R.string.hub_ha_gespeichert, Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton(R.string.hub_abbrechen, null)
                .show();
    }

    /** Startet direkt den Desktop-Stream. Ist der PC aus, weckt Moonlight ihn und wartet. */
    private void starteDesktop(ComputerDetails d) {
        NvApp desktop = findeDesktop(d);
        Intent i = desktop != null
                ? ServerHelper.createAppShortcutIntent(this, d, desktop)
                : ServerHelper.createPcShortcutIntent(this, d);
        startActivity(i);
    }

    /** Öffnet die App-Liste des Hosts (langer Druck auf die Kachel). */
    private void oeffneAppListe(ComputerDetails d) {
        startActivity(ServerHelper.createPcShortcutIntent(this, d));
    }

    private NvApp findeDesktop(ComputerDetails d) {
        try {
            String roh = CacheHelper.readInputStreamToString(
                    CacheHelper.openCacheFileForInput(getCacheDir(), "applist", d.uuid));
            if (roh == null || roh.isEmpty()) {
                return null;
            }
            for (NvApp app : NvHTTP.getAppListByReader(new StringReader(roh))) {
                if (app.getAppName() != null && app.getAppName().trim().equalsIgnoreCase("Desktop")) {
                    return app;
                }
            }
        } catch (Exception e) {
            // Noch keine App-Liste gespeichert: dann öffnet sich die App-Liste
        }
        return null;
    }

    // ---------------------------------------------------------------- Update

    private void pruefeUpdate(final boolean vonHand) {
        if (vonHand) {
            Toast.makeText(this, R.string.hub_update_pruefe, Toast.LENGTH_SHORT).show();
        }
        HubUpdater.pruefe(this, release -> {
            if (release != null && release.istNeuer()) {
                updateChip.setVisibility(View.VISIBLE);
                updateChip.setOnClickListener(v -> HubUpdater.frageUndInstalliere(this, release));
                if (vonHand) {
                    HubUpdater.frageUndInstalliere(this, release);
                }
            } else {
                updateChip.setVisibility(View.GONE);
                if (vonHand) {
                    Toast.makeText(this, release == null
                            ? getString(R.string.hub_update_nicht_erreichbar)
                            : getString(R.string.hub_update_aktuell, HubUpdater.installierterBuild()),
                            Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    private void oeffneMoonlightAnsicht() {
        startActivity(new Intent(this, PcView.class));
    }

    private int dp(int wert) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, wert,
                getResources().getDisplayMetrics()));
    }
}
