package com.limelight.hub;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.support.v4.content.FileProvider;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import com.limelight.R;
import com.limelight.computers.ComputerDatabaseManager;
import com.limelight.nvstream.http.ComputerDetails;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Ablage bestätigen: wartende Dokumente mit Häkchen und editierbarem Namen.
 * „Alle ablegen“ sendet die angehake Einträge per POST /ablage,
 * „PDF ansehen“ lädt das PDF in den Cache und öffnet es per FileProvider,
 * „Verwerfen“ fragt nach und sendet POST /ablage/&lt;id&gt;/verwerfen.
 */
public class AblageActivity extends Activity {
    public static final String EXTRA_PC_UUID = "pc_uuid";
    public static final String EXTRA_PC_NAME = "pc_name";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private HubDienst dienst;
    private final List<AblageDaten.AblageEintrag> eintraege = new ArrayList<>();
    private final List<Boolean> angehakt = new ArrayList<>();
    private final List<String> namen = new ArrayList<>();
    private Adapter adapter;
    private ListView liste;
    private TextView leerHinweis;
    private TextView alleHakenChip;
    private TextView alleKnopf;
    private boolean laedt;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_ablage);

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

        TextView pcChip = findViewById(R.id.ablagePc);
        String name = getIntent().getStringExtra(EXTRA_PC_NAME);
        if (name != null && !name.isEmpty()) {
            pcChip.setText(name);
        } else {
            pcChip.setVisibility(View.GONE);
        }

        liste = findViewById(R.id.ablageListe);
        leerHinweis = findViewById(R.id.ablageLeer);
        adapter = new Adapter();
        liste.setAdapter(adapter);

        alleHakenChip = findViewById(R.id.ablageAlleHaken);
        alleKnopf = findViewById(R.id.ablageAlle);
        alleHakenChip.setOnClickListener(v -> alleUmschalten());

        findViewById(R.id.ablageAktualisieren).setOnClickListener(v -> lade());
        alleKnopf.setOnClickListener(v -> alleAblegen());

        aktualisiereKoepfe();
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
            List<AblageDaten.AblageEintrag> ergebnis = null;
            HubDienst.Fehler fehler = null;
            try {
                ergebnis = dienst.ablages();
            } catch (HubDienst.Fehler e) {
                fehler = e;
            } catch (RuntimeException e) {
                fehler = new HubDienst.Fehler(String.valueOf(e.getMessage()), false, false);
            }
            final List<AblageDaten.AblageEintrag> r = ergebnis;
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
                    namen.clear();
                    for (AblageDaten.AblageEintrag e : r) {
                        eintraege.add(e);
                        angehakt.add(true);
                        namen.add(e.vorschlag);
                    }
                    adapter.notifyDataSetChanged();
                    aktualisiereKoepfe();
                    leerHinweis.setVisibility(eintraege.isEmpty() ? View.VISIBLE : View.GONE);
                }
            });
        }).start();
    }

    // ---------------------------------------------------------------- Aktionen

    private void alleAblegen() {
        List<String> ids = new ArrayList<>();
        List<String> namenListe = new ArrayList<>();
        for (int i = 0; i < eintraege.size(); i++) {
            if (angehakt.get(i)) {
                String name = namen.get(i).trim();
                if (name.isEmpty()) {
                    name = eintraege.get(i).vorschlag;
                }
                ids.add(eintraege.get(i).id);
                namenListe.add(name);
            }
        }
        if (ids.isEmpty()) {
            Toast.makeText(this, R.string.hub_ablage_keine_angehakt, Toast.LENGTH_SHORT).show();
            return;
        }
        imHintergrund(() -> {
            dienst.ablagesBestaetigen(ids, namenListe);
            return Boolean.TRUE;
        }, ok -> {
            Toast.makeText(this, getString(R.string.hub_ablage_abgelegt, ids.size()), Toast.LENGTH_SHORT).show();
            lade();
        }, this::zeigeFehler);
    }

    private void ablegenEinzeln(final int pos) {
        final String id = eintraege.get(pos).id;
        String name = namen.get(pos).trim();
        if (name.isEmpty()) {
            name = eintraege.get(pos).vorschlag;
        }
        final String ablageName = name;
        imHintergrund(() -> {
            dienst.ablageBestaetigen(id, ablageName);
            return Boolean.TRUE;
        }, ok -> {
            Toast.makeText(this, getString(R.string.hub_ablage_abgelegt, 1), Toast.LENGTH_SHORT).show();
            lade();
        }, this::zeigeFehler);
    }

    private void alleUmschalten() {
        final boolean neu = !alleAngehakt();
        for (int i = 0; i < angehakt.size(); i++) {
            angehakt.set(i, neu);
        }
        adapter.notifyDataSetChanged();
        aktualisiereKoepfe();
    }

    private boolean alleAngehakt() {
        if (angehakt.isEmpty()) {
            return false;
        }
        for (Boolean b : angehakt) {
            if (!b) {
                return false;
            }
        }
        return true;
    }

    /** Aktualisiert den Alle/Keine-Chip und den Hauptknopf mit der Anzahl. */
    private void aktualisiereKoepfe() {
        int anzahl = 0;
        for (Boolean b : angehakt) {
            if (b) {
                anzahl++;
            }
        }
        alleHakenChip.setText(alleAngehakt() ? R.string.hub_ablage_keine : R.string.hub_ablage_alle_haken);
        alleHakenChip.setVisibility(eintraege.isEmpty() ? View.GONE : View.VISIBLE);
        alleKnopf.setText(getString(R.string.hub_ablage_angehakte, anzahl));
    }

    private void pdfAnsehen(final AblageDaten.AblageEintrag eintrag) {
        imHintergrund(() -> dienst.ablagePdf(eintrag.id), bytes -> {
            if (bytes == null || bytes.length == 0) {
                Toast.makeText(this, R.string.hub_ablage_pdf_fehler, Toast.LENGTH_LONG).show();
                return;
            }
            try {
                File datei = new File(getCacheDir(), "ablage_" + eintrag.id + ".pdf");
                FileOutputStream fos = new FileOutputStream(datei);
                fos.write(bytes);
                fos.close();
                Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", datei);
                Intent i = new Intent(Intent.ACTION_VIEW);
                i.setDataAndType(uri, "application/pdf");
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(i);
            } catch (Exception e) {
                Toast.makeText(this, R.string.hub_ablage_pdf_fehler, Toast.LENGTH_LONG).show();
            }
        }, this::zeigeFehler);
    }

    private void frageVerwerfen(final AblageDaten.AblageEintrag eintrag) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.hub_ablage_verwerfen)
                .setMessage(getString(R.string.hub_ablage_verwerfen_frage,
                        eintrag.vorschlag.isEmpty() ? eintrag.id : eintrag.vorschlag))
                .setPositiveButton(R.string.hub_werkzeuge_ja, (d, w) ->
                        imHintergrund(() -> {
                            dienst.ablageVerwerfen(eintrag.id);
                            return Boolean.TRUE;
                        }, ok -> {
                            Toast.makeText(this, R.string.hub_ablage_verworfen, Toast.LENGTH_SHORT).show();
                            lade();
                        }, this::zeigeFehler))
                .setNegativeButton(R.string.hub_abbrechen, null)
                .show();
    }

    // ---------------------------------------------------------------- Helfer

    private void zeigeFehler(HubDienst.Fehler fehler) {
        String text = fehler.getMessage();
        if (fehler.nichtErreichbar) {
            text = text + "\n\n" + getString(R.string.hub_ablage_nicht_erreichbar_tipp);
        }
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    @SuppressWarnings("deprecation")
    private <T> void imHintergrund(Arbeit<T> arbeit, Fertig<T> fertig, Fertig<HubDienst.Fehler> fehler) {
        final ProgressDialog warte = ProgressDialog.show(this, null, getString(R.string.hub_ablage_verbinde), true, false);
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
        public AblageDaten.AblageEintrag getItem(int position) {
            return eintraege.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View v = convertView;
            ZeilenHalter halter;
            if (v == null) {
                v = getLayoutInflater().inflate(R.layout.ablage_eintrag, parent, false);
                halter = new ZeilenHalter();
                v.setTag(halter);
            } else {
                halter = (ZeilenHalter) v.getTag();
            }
            final int pos = position;
            final AblageDaten.AblageEintrag e = eintraege.get(pos);

            CheckBox haekchen = v.findViewById(R.id.ablageEintragHaekchen);
            haekchen.setOnCheckedChangeListener(null);
            haekchen.setChecked(angehakt.get(pos));
            haekchen.setOnCheckedChangeListener((button, checked) -> {
                angehakt.set(pos, checked);
                aktualisiereKoepfe();
            });

            // Alten Watcher der wiederverwendeten Zeile entfernen, bevor setText feuert
            EditText nameFeld = v.findViewById(R.id.ablageEintragName);
            nameFeld.setOnFocusChangeListener(null);
            if (halter.watcher != null) {
                nameFeld.removeTextChangedListener(halter.watcher);
            }
            nameFeld.setText(namen.get(pos));
            halter.watcher = new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int a, int b, int c) {
                }

                @Override
                public void onTextChanged(CharSequence s, int a, int b, int c) {
                }

                @Override
                public void afterTextChanged(Editable s) {
                    namen.set(pos, s.toString());
                }
            };
            nameFeld.addTextChangedListener(halter.watcher);

            TextView quelle = v.findViewById(R.id.ablageEintragQuelle);
            String q = e.quelle;
            if (e.originalname != null && !e.originalname.isEmpty()) {
                q = (q.isEmpty() ? "" : q + " · ") + e.originalname;
            }
            quelle.setText(q);
            quelle.setVisibility(q.isEmpty() ? View.GONE : View.VISIBLE);

            v.findViewById(R.id.ablageEintragAblegen).setOnClickListener(view -> ablegenEinzeln(pos));
            v.findViewById(R.id.ablageEintragPdf).setOnClickListener(view -> pdfAnsehen(e));
            v.findViewById(R.id.ablageEintragVerwerfen).setOnClickListener(view -> frageVerwerfen(e));

            return v;
        }
    }

    /** Pro wiederverwendeter Zeile: der zuletzt angehängte Namens-Watcher. */
    private static class ZeilenHalter {
        TextWatcher watcher;
    }
}
