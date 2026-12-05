package com.limelight.hub;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import com.limelight.R;
import com.limelight.nvstream.http.ComputerDetails;

import java.util.List;

/**
 * Zwei Kacheln teilen sich diese Klasse: „Befehle“ (Knöpfe vom PC) und „PC-Werkzeuge“
 * (Ablage, Dokumente, Zwischenablage, Entkoppeln). Beide wählen den PC über {@link PcVorwahl}.
 */
final class PcWerkzeuge {
    /** Modus der Kachel „Befehle“: nur die Befehle des PCs. */
    private static final int BEFEHLE = 0;
    /** Modus der Kachel „PC-Werkzeuge“: Ablage, Dokumente, Zwischenablage, Entkoppeln. */
    private static final int WERKZEUGE = 1;

    private static final int WZ_ABLAGE_HOLEN = 0;
    private static final int WZ_ABLAGE_SENDEN = 1;
    private static final int WZ_DOKUMENT_SENDEN = 2;
    private static final int WZ_ABLAGE_BESTAETIGEN = 3;
    private static final int WZ_PAPIERKORB = 4;
    private static final int WZ_DOKUMENTE = 5;
    private static final int WZ_ENTKOPPELN = 6;

    private interface Arbeit<T> {
        T mache() throws HubDienst.Fehler;
    }

    private interface Fertig<T> {
        void mit(T ergebnis);
    }

    private final Activity activity;

    PcWerkzeuge(Activity activity) {
        this.activity = activity;
    }

    /** Kachel „Befehle“. Langer Druck: anderen PC wählen. */
    void oeffneBefehle(List<ComputerDetails> pcs, boolean anderenWaehlen) {
        oeffne(pcs, BEFEHLE, anderenWaehlen);
    }

    /** Kachel „PC-Werkzeuge“. Langer Druck: anderen PC wählen. */
    void oeffneWerkzeuge(List<ComputerDetails> pcs, boolean anderenWaehlen) {
        oeffne(pcs, WERKZEUGE, anderenWaehlen);
    }

    private void oeffne(List<ComputerDetails> pcs, int modus, boolean anderenWaehlen) {
        PcVorwahl.Ergebnis<ComputerDetails> wahl = anderenWaehlen
                ? PcVorwahl.andere(pcs, PcWerkzeuge::istOnline)
                : PcVorwahl.antippen(pcs, PcWerkzeuge::istOnline);
        if (wahl.direkt != null) {
            start(wahl.direkt, modus);
            return;
        }
        final List<ComputerDetails> auswahl = wahl.auswahl;
        if (auswahl.isEmpty()) {
            Toast.makeText(activity, R.string.hub_werkzeuge_kein_pc, Toast.LENGTH_LONG).show();
            return;
        }
        String[] namen = new String[auswahl.size()];
        for (int i = 0; i < auswahl.size(); i++) {
            namen[i] = auswahl.get(i).name;
        }
        new AlertDialog.Builder(activity)
                .setTitle(R.string.hub_werkzeuge_pc_waehlen)
                .setItems(namen, (d, w) -> start(auswahl.get(w), modus))
                .show();
    }

    private static boolean istOnline(ComputerDetails pc) {
        return pc.state == ComputerDetails.State.ONLINE;
    }

    private void start(ComputerDetails pc, int modus) {
        HubDienst dienst = new HubDienst(activity, pc);
        if (dienst.gekoppelt()) {
            zeigeModus(pc, dienst, modus);
        } else {
            frageCode(pc, dienst, null, modus);
        }
    }

    private void zeigeModus(ComputerDetails pc, HubDienst dienst, int modus) {
        if (modus == BEFEHLE) {
            zeigeBefehle(pc, dienst);
        } else {
            zeigeWerkzeuge(pc, dienst);
        }
    }

    // ---------------------------------------------------------------- Koppeln

    private void frageCode(ComputerDetails pc, HubDienst dienst, String hinweis, int modus) {
        EditText eingabe = new EditText(activity);
        eingabe.setInputType(InputType.TYPE_CLASS_NUMBER);
        eingabe.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});
        eingabe.setGravity(Gravity.CENTER);
        eingabe.setTextSize(24);
        eingabe.setHint("123456");
        FrameLayout rahmen = new FrameLayout(activity);
        int pad = dp(24);
        rahmen.setPadding(pad, dp(8), pad, 0);
        rahmen.addView(eingabe);

        String text = activity.getString(R.string.hub_werkzeuge_koppeln_text, pc.name);
        if (hinweis != null) {
            text = hinweis + "\n\n" + text;
        }
        new AlertDialog.Builder(activity)
                .setTitle(R.string.hub_werkzeuge_koppeln_titel)
                .setMessage(text)
                .setView(rahmen)
                .setPositiveButton(R.string.hub_werkzeuge_koppeln, (d, w) -> {
                    String code = eingabe.getText().toString().trim();
                    imHintergrund(R.string.hub_werkzeuge_verbinde, () -> {
                        dienst.koppeln(code);
                        return Boolean.TRUE;
                    }, ok -> {
                        Toast.makeText(activity, R.string.hub_werkzeuge_gekoppelt, Toast.LENGTH_SHORT).show();
                        zeigeModus(pc, dienst, modus);
                    }, fehler -> frageCode(pc, dienst, fehler.getMessage(), modus));
                })
                .setNegativeButton(R.string.hub_abbrechen, null)
                .show();
    }

    // ---------------------------------------------------------------- Befehle

    private void zeigeBefehle(ComputerDetails pc, HubDienst dienst) {
        imHintergrund(R.string.hub_werkzeuge_verbinde, dienst::befehle,
                befehle -> zeigeBefehlListe(pc, dienst, befehle),
                fehler -> {
                    if (fehler.nichtGekoppelt) {
                        frageCode(pc, dienst, fehler.getMessage(), BEFEHLE);
                    } else {
                        zeigeFehler(fehler);
                    }
                });
    }

    private void zeigeBefehlListe(ComputerDetails pc, HubDienst dienst, List<HubDienst.Befehl> befehle) {
        if (befehle.isEmpty()) {
            Toast.makeText(activity, R.string.hub_befehle_leer, Toast.LENGTH_LONG).show();
            return;
        }
        String[] titel = new String[befehle.size()];
        for (int i = 0; i < befehle.size(); i++) {
            titel[i] = befehle.get(i).titel;
        }
        new AlertDialog.Builder(activity)
                .setTitle(activity.getString(R.string.hub_befehle_titel, pc.name))
                .setItems(titel, (d, w) -> befehl(dienst, befehle.get(w)))
                .setNegativeButton(R.string.hub_absturz_schliessen, null)
                .show();
    }

    // ---------------------------------------------------------------- Werkzeuge

    /** Kein Netzaufruf vor dem Menü: „gekoppelt“ wird nur lokal geprüft. */
    private void zeigeWerkzeuge(ComputerDetails pc, HubDienst dienst) {
        String[] eintraege = new String[]{
                activity.getString(R.string.hub_werkzeuge_ablage_holen),
                activity.getString(R.string.hub_werkzeuge_ablage_senden),
                activity.getString(R.string.hub_werkzeuge_dokument_senden),
                activity.getString(R.string.hub_werkzeuge_ablage_bestaetigen),
                activity.getString(R.string.hub_werkzeuge_papierkorb),
                activity.getString(R.string.hub_werkzeuge_dokumente),
                activity.getString(R.string.hub_werkzeuge_entkoppeln)
        };
        new AlertDialog.Builder(activity)
                .setTitle(activity.getString(R.string.hub_werkzeuge_titel, pc.name))
                .setItems(eintraege, (d, w) -> werkzeug(pc, dienst, w))
                .setNegativeButton(R.string.hub_absturz_schliessen, null)
                .show();
    }

    private void werkzeug(ComputerDetails pc, HubDienst dienst, int wahl) {
        switch (wahl) {
            case WZ_ABLAGE_HOLEN:
                ablageHolen(dienst);
                break;
            case WZ_ABLAGE_SENDEN:
                ablageSenden(dienst);
                break;
            case WZ_DOKUMENT_SENDEN:
                dokumentSenden(pc);
                break;
            case WZ_ABLAGE_BESTAETIGEN:
                ablageBestaetigen(pc);
                break;
            case WZ_PAPIERKORB:
                papierkorb(pc);
                break;
            case WZ_DOKUMENTE:
                dokumente(pc);
                break;
            case WZ_ENTKOPPELN:
                entkoppeln(pc, dienst);
                break;
            default:
                break;
        }
    }

    private void befehl(HubDienst dienst, HubDienst.Befehl b) {
        Runnable los = () -> imHintergrund(R.string.hub_werkzeuge_sende, () -> {
            dienst.fuehreAus(b.id);
            return Boolean.TRUE;
        }, ok -> Toast.makeText(activity, activity.getString(R.string.hub_werkzeuge_ausgefuehrt, b.titel),
                Toast.LENGTH_SHORT).show(), this::zeigeFehler);
        if (b.rueckfrage) {
            new AlertDialog.Builder(activity)
                    .setTitle(b.titel)
                    .setMessage(activity.getString(R.string.hub_werkzeuge_wirklich, b.titel))
                    .setPositiveButton(R.string.hub_werkzeuge_ja, (d, w) -> los.run())
                    .setNegativeButton(R.string.hub_abbrechen, null)
                    .show();
        } else {
            los.run();
        }
    }

    private void ablageHolen(HubDienst dienst) {
        imHintergrund(R.string.hub_werkzeuge_sende, dienst::zwischenablageHolen, text -> {
            ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("PC", text));
            }
            Toast.makeText(activity, text.isEmpty() ? activity.getString(R.string.hub_werkzeuge_ablage_leer)
                    : activity.getString(R.string.hub_werkzeuge_ablage_geholt), Toast.LENGTH_SHORT).show();
        }, this::zeigeFehler);
    }

    private void ablageSenden(HubDienst dienst) {
        ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
        CharSequence text = null;
        if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null
                && cm.getPrimaryClip().getItemCount() > 0) {
            text = cm.getPrimaryClip().getItemAt(0).coerceToText(activity);
        }
        if (text == null || text.length() == 0) {
            Toast.makeText(activity, R.string.hub_werkzeuge_ablage_handy_leer, Toast.LENGTH_SHORT).show();
            return;
        }
        final String senden = text.toString();
        imHintergrund(R.string.hub_werkzeuge_sende, () -> {
            dienst.zwischenablageSenden(senden);
            return Boolean.TRUE;
        }, ok -> Toast.makeText(activity, R.string.hub_werkzeuge_ablage_gesendet, Toast.LENGTH_SHORT).show(),
                this::zeigeFehler);
    }

    /** „Dokument senden“: öffnet die Dateiauswahl in der SendenActivity. */
    private void dokumentSenden(ComputerDetails pc) {
        Intent i = new Intent(activity, SendenActivity.class);
        i.putExtra(SendenActivity.EXTRA_PC_UUID, pc.uuid);
        i.putExtra(SendenActivity.EXTRA_PC_NAME, pc.name);
        activity.startActivity(i);
    }

    /** „Ablage bestätigen“: wartende Dokumente ablegen. */
    private void ablageBestaetigen(ComputerDetails pc) {
        Intent i = new Intent(activity, AblageActivity.class);
        i.putExtra(AblageActivity.EXTRA_PC_UUID, pc.uuid);
        i.putExtra(AblageActivity.EXTRA_PC_NAME, pc.name);
        activity.startActivity(i);
    }

    /** „Mail-Papierkorb“: Mails mit Dokumenten aus dem Papierkorb. */
    private void papierkorb(ComputerDetails pc) {
        Intent i = new Intent(activity, PapierkorbActivity.class);
        i.putExtra(PapierkorbActivity.EXTRA_PC_UUID, pc.uuid);
        i.putExtra(PapierkorbActivity.EXTRA_PC_NAME, pc.name);
        activity.startActivity(i);
    }

    /** „Dokumente“: abgelegte Dokumente im Ordner durchstöbern. */
    private void dokumente(ComputerDetails pc) {
        Intent i = new Intent(activity, DokumenteActivity.class);
        i.putExtra(DokumenteActivity.EXTRA_PC_UUID, pc.uuid);
        i.putExtra(DokumenteActivity.EXTRA_PC_NAME, pc.name);
        activity.startActivity(i);
    }

    private void entkoppeln(ComputerDetails pc, HubDienst dienst) {
        new AlertDialog.Builder(activity)
                .setTitle(R.string.hub_werkzeuge_entkoppeln)
                .setMessage(activity.getString(R.string.hub_werkzeuge_entkoppeln_frage, pc.name))
                .setPositiveButton(R.string.hub_werkzeuge_ja, (d, w) -> dienst.entkoppeln())
                .setNegativeButton(R.string.hub_abbrechen, null)
                .show();
    }

    // ---------------------------------------------------------------- Helfer

    private void zeigeFehler(HubDienst.Fehler fehler) {
        String text = fehler.getMessage();
        if (fehler.nichtErreichbar) {
            text = text + "\n\n" + activity.getString(R.string.hub_werkzeuge_nicht_erreichbar_tipp);
        }
        new AlertDialog.Builder(activity)
                .setTitle(R.string.hub_werkzeuge_fehler)
                .setMessage(text)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    @SuppressWarnings("deprecation")
    private <T> void imHintergrund(int textId, Arbeit<T> arbeit, Fertig<T> fertig, Fertig<HubDienst.Fehler> fehler) {
        final ProgressDialog warte = ProgressDialog.show(activity, null, activity.getString(textId), true, false);
        new Thread(() -> {
            T ergebnis = null;
            HubDienst.Fehler f = null;
            try {
                ergebnis = arbeit.mache();
            } catch (HubDienst.Fehler e) {
                f = e;
            } catch (RuntimeException e) {
                f = new HubDienst.Fehler(String.valueOf(e.getMessage()), false, false);
            }
            final T r = ergebnis;
            final HubDienst.Fehler fe = f;
            activity.runOnUiThread(() -> {
                if (activity.isFinishing()) {
                    return;
                }
                warte.dismiss();
                if (fe != null) {
                    fehler.mit(fe);
                } else {
                    fertig.mit(r);
                }
            });
        }).start();
    }

    private int dp(int wert) {
        return (int) (wert * activity.getResources().getDisplayMetrics().density);
    }
}
