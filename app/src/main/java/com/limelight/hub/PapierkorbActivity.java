package com.limelight.hub;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import com.limelight.R;
import com.limelight.computers.ComputerDatabaseManager;
import com.limelight.nvstream.http.ComputerDetails;

import java.util.ArrayList;
import java.util.List;

/**
 * Mail-Papierkorb: Mails mit Dokumenten, Absender groß, Betreff, Datum/Konto klein.
 * Abgelegte Mails sind standardmäßig angehakt, „In Papierkorb“ fragt nach und
 * sendet POST /papierkorb, danach wird neu geladen.
 */
public class PapierkorbActivity extends Activity {
    public static final String EXTRA_PC_UUID = "pc_uuid";
    public static final String EXTRA_PC_NAME = "pc_name";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private HubDienst dienst;
    private final List<AblageDaten.PapierkorbEintrag> eintraege = new ArrayList<>();
    private final List<Boolean> angehakt = new ArrayList<>();
    private Adapter adapter;
    private ListView liste;
    private TextView leerHinweis;
    private boolean laedt;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_papierkorb);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            getWindow().setStatusBarColor(getResources().getColor(R.color.hub_hintergrund));
            getWindow().setNavigationBarColor(getResources().getColor(R.color.hub_hintergrund));
        }

        final String uuid = getIntent().getStringExtra(EXTRA_PC_UUID);
        if (uuid != null && !uuid.isEmpty()) {
            dienst = new HubDienst(this, uuid, null);
        } else {
            dienst = dienst();
        }
        if (dienst == null) {
            Toast.makeText(this, R.string.hub_senden_kein_pc, Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        TextView pcChip = findViewById(R.id.papierkorbPc);
        String name = getIntent().getStringExtra(EXTRA_PC_NAME);
        if (name != null && !name.isEmpty()) {
            pcChip.setText(name);
        } else {
            pcChip.setVisibility(View.GONE);
        }

        liste = findViewById(R.id.papierkorbListe);
        leerHinweis = findViewById(R.id.papierkorbLeer);
        adapter = new Adapter();
        liste.setAdapter(adapter);

        findViewById(R.id.papierkorbAktualisieren).setOnClickListener(v -> lade());
        findViewById(R.id.papierkorbLos).setOnClickListener(v -> inPapierkorb());

        lade();
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacksAndMessages(null);
    }

    // ---------------------------------------------------------------- Laden

    private void lade() {
        if (laedt) {
            return;
        }
        laedt = true;
        new Thread(() -> {
            List<AblageDaten.PapierkorbEintrag> ergebnis = null;
            HubDienst.Fehler fehler = null;
            try {
                ergebnis = dienst.papierkorb();
            } catch (HubDienst.Fehler e) {
                fehler = e;
            } catch (RuntimeException e) {
                fehler = new HubDienst.Fehler(String.valueOf(e.getMessage()), false, false);
            }
            final List<AblageDaten.PapierkorbEintrag> r = ergebnis;
            final HubDienst.Fehler f = fehler;
            runOnUiThread(() -> {
                if (isFinishing()) {
                    return;
                }
                laedt = false;
                if (f != null) {
                    zeigeFehler(f);
                } else {
                    eintraege.clear();
                    angehakt.clear();
                    for (AblageDaten.PapierkorbEintrag e : r) {
                        eintraege.add(e);
                        angehakt.add(Boolean.TRUE.equals(e.abgelegt));
                    }
                    adapter.notifyDataSetChanged();
                    leerHinweis.setVisibility(eintraege.isEmpty() ? View.VISIBLE : View.GONE);
                }
            });
        }).start();
    }

    // ---------------------------------------------------------------- Aktionen

    private void inPapierkorb() {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < eintraege.size(); i++) {
            if (angehakt.get(i)) {
                ids.add(eintraege.get(i).id);
            }
        }
        if (ids.isEmpty()) {
            Toast.makeText(this, R.string.hub_papierkorb_keine_angehakt, Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.hub_papierkorb_in_papierkorb)
                .setMessage(getString(R.string.hub_papierkorb_frage, ids.size()))
                .setPositiveButton(R.string.hub_werkzeuge_ja, (d, w) -> {
                    final List<String> senden = ids;
                    imHintergrund(() -> dienst.papierkorbFreigeben(senden), antwort -> {
                        if (antwort != null && antwort.optBoolean("ok")) {
                            Toast.makeText(this, getString(R.string.hub_papierkorb_fertig, senden.size()),
                                    Toast.LENGTH_SHORT).show();
                        }
                        if (antwort != null) {
                            int ignoriert = antwort.optJSONArray("ignoriert") != null
                                    ? antwort.optJSONArray("ignoriert").length() : 0;
                            if (ignoriert > 0) {
                                Toast.makeText(this, getString(R.string.hub_papierkorb_ignoriert, ignoriert),
                                        Toast.LENGTH_LONG).show();
                            }
                        }
                        lade();
                    }, this::zeigeFehler);
                })
                .setNegativeButton(R.string.hub_abbrechen, null)
                .show();
    }

    // ---------------------------------------------------------------- Helfer

    private void zeigeFehler(HubDienst.Fehler fehler) {
        String text = fehler.getMessage();
        if (fehler.nichtErreichbar) {
            text = text + "\n\n" + getString(R.string.hub_papierkorb_nicht_erreichbar_tipp);
        }
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    @SuppressWarnings("deprecation")
    private <T> void imHintergrund(Arbeit<T> arbeit, Fertig<T> fertig, Fertig<HubDienst.Fehler> fehler) {
        final ProgressDialog warte = ProgressDialog.show(this, null, getString(R.string.hub_papierkorb_verbinde), true, false);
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
            runOnUiThread(() -> {
                if (isFinishing()) {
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

    private interface Arbeit<T> {
        T mache() throws HubDienst.Fehler;
    }

    private interface Fertig<T> {
        void mit(T ergebnis);
    }

    /** Den ersten gekoppelten PC nehmen (wie SendenActivity.dienst). */
    private HubDienst dienst() {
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

    // ---------------------------------------------------------------- Adapter

    private class Adapter extends BaseAdapter {
        @Override
        public int getCount() {
            return eintraege.size();
        }

        @Override
        public AblageDaten.PapierkorbEintrag getItem(int position) {
            return eintraege.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View v = convertView;
            if (v == null) {
                v = getLayoutInflater().inflate(R.layout.papierkorb_eintrag, parent, false);
            }
            final int pos = position;
            final AblageDaten.PapierkorbEintrag e = eintraege.get(pos);

            CheckBox haekchen = v.findViewById(R.id.papierkorbEintragHaekchen);
            haekchen.setOnCheckedChangeListener(null);
            haekchen.setChecked(angehakt.get(pos));
            haekchen.setOnCheckedChangeListener((button, checked) -> angehakt.set(pos, checked));

            TextView absender = v.findViewById(R.id.papierkorbEintragAbsender);
            absender.setText(e.absender.isEmpty() ? e.id : e.absender);

            TextView betreff = v.findViewById(R.id.papierkorbEintragBetreff);
            betreff.setText(e.betreff);
            betreff.setVisibility(e.betreff.isEmpty() ? View.GONE : View.VISIBLE);

            TextView status = v.findViewById(R.id.papierkorbEintragStatus);
            if (Boolean.TRUE.equals(e.abgelegt)) {
                status.setText("✓ abgelegt");
                status.setTextColor(getResources().getColor(R.color.hub_ok));
            } else if (e.abgelegt == null) {
                status.setText("? unklar");
                status.setTextColor(getResources().getColor(R.color.hub_warnung));
            } else {
                status.setText("");
                status.setTextColor(getResources().getColor(R.color.hub_text_gedimmt));
            }

            StringBuilder klein = new StringBuilder();
            if (!e.datum.isEmpty()) {
                klein.append(e.datum);
            }
            if (!e.konto.isEmpty()) {
                if (klein.length() > 0) {
                    klein.append(" · ");
                }
                klein.append(e.konto);
            }
            if (!e.dokument.isEmpty()) {
                if (klein.length() > 0) {
                    klein.append(" · ");
                }
                klein.append(e.dokument);
            }
            TextView kleinZeile = v.findViewById(R.id.papierkorbEintragKlein);
            kleinZeile.setText(klein.toString());
            kleinZeile.setVisibility(klein.length() == 0 ? View.GONE : View.VISIBLE);

            return v;
        }
    }
}
