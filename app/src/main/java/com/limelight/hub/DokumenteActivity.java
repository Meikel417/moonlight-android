package com.limelight.hub;

import android.app.Activity;
import android.app.ProgressDialog;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import com.limelight.R;
import com.limelight.computers.ComputerDatabaseManager;
import com.limelight.nvstream.http.ComputerDetails;

import java.util.ArrayList;
import java.util.List;

/**
 * Dokumente: Ordner-Navigation durch die abgelegten Dokumente.
 * Ordner antippen → hinein, „⬆ …“ antippen → hoch, Dateien zeigen
 * Absender groß, darunter Grund, klein Datum (über AblageDaten.zerlege).
 */
public class DokumenteActivity extends Activity {
    public static final String EXTRA_PC_UUID = "pc_uuid";
    public static final String EXTRA_PC_NAME = "pc_name";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private HubDienst dienst;
    private String ordner = "";
    private final List<String> ordnerNamen = new ArrayList<>();
    private final List<AblageDaten.DokumentDatei> dateien = new ArrayList<>();
    private Adapter adapter;
    private ListView liste;
    private TextView leerHinweis;
    private TextView ordnerZeile;
    private boolean laedt;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_dokumente);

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

        TextView pcChip = findViewById(R.id.dokumentePc);
        String name = getIntent().getStringExtra(EXTRA_PC_NAME);
        if (name != null && !name.isEmpty()) {
            pcChip.setText(name);
        } else {
            pcChip.setVisibility(View.GONE);
        }

        liste = findViewById(R.id.dokumenteListe);
        leerHinweis = findViewById(R.id.dokumenteLeer);
        ordnerZeile = findViewById(R.id.dokumenteOrdner);
        adapter = new Adapter();
        liste.setAdapter(adapter);

        findViewById(R.id.dokumenteAktualisieren).setOnClickListener(v -> lade());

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
        final String pfad = ordner;
        new Thread(() -> {
            AblageDaten.DokumenteOrdner ergebnis = null;
            HubDienst.Fehler fehler = null;
            try {
                ergebnis = dienst.dokumente(pfad);
            } catch (HubDienst.Fehler e) {
                fehler = e;
            } catch (RuntimeException e) {
                fehler = new HubDienst.Fehler(String.valueOf(e.getMessage()), false, false);
            }
            final AblageDaten.DokumenteOrdner r = ergebnis;
            final HubDienst.Fehler f = fehler;
            runOnUiThread(() -> {
                if (isFinishing()) {
                    return;
                }
                laedt = false;
                if (f != null) {
                    zeigeFehler(f);
                } else {
                    ordnerNamen.clear();
                    dateien.clear();
                    ordnerNamen.addAll(r.ordner);
                    dateien.addAll(r.dateien);
                    ordnerZeile.setText(ordner.isEmpty() ? "/" : "/" + ordner);
                    adapter.notifyDataSetChanged();
                    leerHinweis.setVisibility(dateien.isEmpty() ? View.VISIBLE : View.GONE);
                }
            });
        }).start();
    }

    // ---------------------------------------------------------------- Navigation

    private void hineingehen(String name) {
        ordner = ordner.isEmpty() ? name : ordner + "/" + name;
        lade();
    }

    private void hoch() {
        int schlussschlag = ordner.lastIndexOf('/');
        ordner = schlussschlag < 0 ? "" : ordner.substring(0, schlussschlag);
        lade();
    }

    // ---------------------------------------------------------------- Helfer

    private void zeigeFehler(HubDienst.Fehler fehler) {
        String text = fehler.getMessage();
        if (fehler.nichtErreichbar) {
            text = text + "\n\n" + getString(R.string.hub_dokumente_nicht_erreichbar_tipp);
        }
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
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

    /** Ein Listeneintrag: Ordner, Datei oder die „hoch“-Zeile. */
    private static class Zeile {
        static final int HOCHE = 0;
        static final int ORDNER = 1;
        static final int DATEI = 2;

        final int typ;
        final String name;
        final AblageDaten.DokumentDatei datei;

        Zeile(int typ, String name, AblageDaten.DokumentDatei datei) {
            this.typ = typ;
            this.name = name;
            this.datei = datei;
        }
    }

    private class Adapter extends BaseAdapter {
        @Override
        public int getCount() {
            int anzahl = ordnerNamen.size() + dateien.size();
            if (!ordner.isEmpty()) {
                anzahl++;
            }
            return anzahl;
        }

        @Override
        public Zeile getItem(int position) {
            if (!ordner.isEmpty() && position == 0) {
                return new Zeile(Zeile.HOCHE, hochName(), null);
            }
            int i = !ordner.isEmpty() ? position - 1 : position;
            if (i < ordnerNamen.size()) {
                return new Zeile(Zeile.ORDNER, ordnerNamen.get(i), null);
            }
            return new Zeile(Zeile.DATEI, null, dateien.get(i - ordnerNamen.size()));
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        private String hochName() {
            int schlussschlag = ordner.lastIndexOf('/');
            String name = schlussschlag < 0 ? ordner : ordner.substring(schlussschlag + 1);
            return getString(R.string.hub_dokumente_hoch, name);
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View v = convertView;
            if (v == null) {
                v = getLayoutInflater().inflate(R.layout.dokumente_eintrag, parent, false);
            }
            final Zeile zeile = getItem(position);

            TextView haupt = v.findViewById(R.id.dokumenteEintragHaupt);
            TextView grund = v.findViewById(R.id.dokumenteEintragGrund);
            TextView klein = v.findViewById(R.id.dokumenteEintragKlein);
            TextView status = v.findViewById(R.id.dokumenteEintragStatus);
            status.setText("");

            if (zeile.typ == Zeile.HOCHE) {
                haupt.setText(zeile.name);
                haupt.setTextColor(getResources().getColor(R.color.hub_akzent));
                grund.setText("");
                klein.setText("");
                v.setOnClickListener(view -> hoch());
            } else if (zeile.typ == Zeile.ORDNER) {
                haupt.setText("📁 " + zeile.name);
                haupt.setTextColor(getResources().getColor(R.color.hub_text));
                grund.setText("");
                klein.setText("");
                v.setOnClickListener(view -> hineingehen(zeile.name));
            } else {
                AblageDaten.Dokumentname n = AblageDaten.zerlege(zeile.datei.name);
                haupt.setText(n.absender.isEmpty() ? zeile.datei.name : n.absender);
                haupt.setTextColor(getResources().getColor(R.color.hub_text));
                if (n.grund.isEmpty()) {
                    grund.setText("");
                } else {
                    grund.setText(n.grund);
                }
                StringBuilder k = new StringBuilder();
                if (!n.datum.isEmpty()) {
                    k.append(n.datum);
                }
                if (zeile.datei.geaendert.isEmpty()) {
                    klein.setText(k.toString());
                } else {
                    if (k.length() > 0) {
                        k.append(" · ");
                    }
                    k.append(zeile.datei.geaendert);
                    klein.setText(k.toString());
                }
                v.setOnClickListener(null);
            }

            return v;
        }
    }
}
