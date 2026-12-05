package com.limelight.hub;

import android.app.Activity;
import android.app.ProgressDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognizerIntent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import com.limelight.R;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Chat-Ansicht: Nachrichten (Nutzer rechts, KI links), alles vor dem letzten
 * /clear gedimmt mit Trennlinie, unten Eingabefeld + Senden.
 * Nach dem Senden wird der KI-Auftrag alle 2 s abgefragt (max. 10 min),
 * bis er fertig ist oder die Activity verlassen wird.
 */
public class ChatActivity extends Activity {
    public static final String EXTRA_CHAT_ID = "chat_id";
    public static final String EXTRA_CHAT_TITEL = "chat_titel";
    public static final String EXTRA_PC_UUID = "pc_uuid";
    public static final String EXTRA_PC_NAME = "pc_name";

    private static final long AUFTRAG_INTERVALL_MS = 2000;
    private static final long AUFTRAG_MAX_MS = 10 * 60 * 1000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private HubDienst dienst;
    private String chatId;
    private final List<ChatDaten.Nachricht> nachrichten = new ArrayList<>();
    private Adapter adapter;
    private TextView titel;
    private TextView hinweis;
    private EditText eingabe;
    private TextView sendenKnopf;
    private String auftragId;
    private long auftragStart;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_chat);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            getWindow().setStatusBarColor(getResources().getColor(R.color.hub_hintergrund));
            getWindow().setNavigationBarColor(getResources().getColor(R.color.hub_hintergrund));
        }

        chatId = getIntent().getStringExtra(EXTRA_CHAT_ID);
        String uuid = getIntent().getStringExtra(EXTRA_PC_UUID);
        if (chatId == null || chatId.isEmpty() || uuid == null || uuid.isEmpty()) {
            Toast.makeText(this, R.string.hub_chats_fehler, Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        dienst = new HubDienst(this, uuid, null);

        titel = findViewById(R.id.chatTitel);
        String anzeigetitel = getIntent().getStringExtra(EXTRA_CHAT_TITEL);
        titel.setText(anzeigetitel != null && !anzeigetitel.isEmpty() ? anzeigetitel : getString(R.string.hub_kachel_chats));

        TextView pcChip = findViewById(R.id.chatPc);
        String pcName = getIntent().getStringExtra(EXTRA_PC_NAME);
        if (pcName != null && !pcName.isEmpty()) {
            pcChip.setText(pcName);
        } else {
            pcChip.setVisibility(View.GONE);
        }

        hinweis = findViewById(R.id.chatDenkt);
        eingabe = findViewById(R.id.chatEingabe);
        sendenKnopf = findViewById(R.id.chatSenden);
        sendenKnopf.setOnClickListener(v -> sende());
        findViewById(R.id.chatSprache).setOnClickListener(v -> spracheAufnehmen());

        ListView liste = findViewById(R.id.chatListe);
        adapter = new Adapter();
        liste.setAdapter(adapter);

        lade();
    }

    @Override
    protected void onPause() {
        super.onPause();
        stoppeAuftrag();
    }

    // ---------------------------------------------------------------- Laden

    private void lade() {
        imHintergrund(() -> dienst.chat(chatId), chat -> {
            nachrichten.clear();
            nachrichten.addAll(ChatDaten.nachrichten(chat));
            adapter.notifyDataSetChanged();
        }, this::zeigeFehler);
    }

    // ---------------------------------------------------------------- Senden

    private void sende() {
        if (auftragId != null) {
            return;
        }
        final String text = eingabe.getText().toString().trim();
        if (text.isEmpty()) {
            return;
        }
        eingabe.setText("");
        imHintergrund(() -> dienst.nachricht(chatId, text), antwort -> {
            if (antwort.optBoolean("clear", false)) {
                lade();
            } else {
                auftragId = antwort.optString("auftrag", "");
                if (auftragId.isEmpty()) {
                    // Dienst hat keinen Auftrag angelegt, z. B. lokale Antwort: einfach neu laden
                    lade();
                } else {
                    starteAuftrag();
                }
            }
        }, this::zeigeFehler);
    }

    // ---------------------------------------------------------------- Sprache

    private static final int ANFRAGE_SPRACHE = 4712;

    /** Mikrofon-Knopf: Spracherkennung, Ergebnis wird an das Eingabefeld angehängt. */
    private void spracheAufnehmen() {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "de-DE");
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "de-DE");
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false);
        try {
            startActivityForResult(i, ANFRAGE_SPRACHE);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.hub_chat_sprache_fehlt, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != ANFRAGE_SPRACHE) {
            return;
        }
        if (resultCode != RESULT_OK || data == null) {
            return;
        }
        ArrayList<String> ergebnis = data.getStringArrayListExtra(
                RecognizerIntent.EXTRA_RESULTS);
        if (ergebnis == null || ergebnis.isEmpty() || ergebnis.get(0) == null) {
            return;
        }
        String erkannt = ergebnis.get(0).trim();
        if (erkannt.isEmpty()) {
            return;
        }
        String bisher = eingabe.getText().toString();
        String zusammen = bisher.isEmpty() ? erkannt : bisher + " " + erkannt;
        eingabe.setText(zusammen);
        eingabe.setSelection(zusammen.length());
    }

    /** Fragt den Auftrag alle 2 s ab, bis fertig/fehler oder 10 min um sind. */
    private void starteAuftrag() {
        auftragStart = System.currentTimeMillis();
        hinweis.setVisibility(View.VISIBLE);
        sendenKnopf.setEnabled(false);
        pruefeAuftrag();
    }

    private final Runnable auftragPruefen = new Runnable() {
        @Override
        public void run() {
            pruefeAuftrag();
        }
    };

    private void pruefeAuftrag() {
        if (auftragId == null) {
            return;
        }
        imHintergrund(() -> dienst.auftrag(auftragId), status -> {
            if ("fertig".equals(status.status)) {
                stoppeAuftrag();
                lade();
            } else if ("fehler".equals(status.status)) {
                stoppeAuftrag();
                String text = status.fehler == null ? "" : status.fehler;
                Toast.makeText(this, text.isEmpty() ? getString(R.string.hub_chats_fehler) : text,
                        Toast.LENGTH_LONG).show();
                lade();
            } else if (System.currentTimeMillis() - auftragStart > AUFTRAG_MAX_MS) {
                stoppeAuftrag();
                Toast.makeText(this, R.string.hub_chats_fehler, Toast.LENGTH_LONG).show();
                lade();
            } else {
                handler.postDelayed(auftragPruefen, AUFTRAG_INTERVALL_MS);
            }
        }, fehler -> {
            // Netzfehler: weiter versuchen, bis die 10 min um sind
            if (System.currentTimeMillis() - auftragStart > AUFTRAG_MAX_MS) {
                stoppeAuftrag();
                zeigeFehler(fehler);
                lade();
            } else {
                handler.postDelayed(auftragPruefen, AUFTRAG_INTERVALL_MS);
            }
        });
    }

    private void stoppeAuftrag() {
        auftragId = null;
        handler.removeCallbacks(auftragPruefen);
        hinweis.setVisibility(View.GONE);
        sendenKnopf.setEnabled(true);
    }

    // ---------------------------------------------------------------- Helfer

    private void zeigeFehler(HubDienst.Fehler fehler) {
        String text = fehler.getMessage();
        if (fehler.nichtErreichbar) {
            text = text + "\n\n" + getString(R.string.hub_chats_nicht_erreichbar_tipp);
        }
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    @SuppressWarnings("deprecation")
    private <T> void imHintergrund(Arbeit<T> arbeit, Fertig<T> fertig, Fertig<HubDienst.Fehler> fehler) {
        final ProgressDialog warte = ProgressDialog.show(this, null, getString(R.string.hub_chats_verbinde), true, false);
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

    private int dp(int wert) {
        return (int) (wert * getResources().getDisplayMetrics().density);
    }

    // ---------------------------------------------------------------- Adapter

    private class Adapter extends BaseAdapter {
        @Override
        public int getCount() {
            return nachrichten.size();
        }

        @Override
        public ChatDaten.Nachricht getItem(int position) {
            return nachrichten.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View v = convertView;
            if (v == null) {
                v = getLayoutInflater().inflate(R.layout.chat_nachricht, parent, false);
            }
            ChatDaten.Nachricht n = nachrichten.get(position);
            TextView text = v.findViewById(R.id.chatNachrichtText);
            TextView zeit = v.findViewById(R.id.chatNachrichtZeit);
            int clearIndex = ChatDaten.letzterClearIndex(nachrichten);
            boolean gedimmt = clearIndex >= 0 && position < clearIndex;
            text.setText(n.text);
            text.setTextColor(getResources().getColor(
                    gedimmt ? R.color.hub_text_gedimmt : R.color.hub_text));
            zeit.setText(n.zeit == null ? "" : n.zeit);
            zeit.setVisibility((n.zeit == null || n.zeit.isEmpty()) ? View.GONE : View.VISIBLE);
            zeit.setTextColor(getResources().getColor(R.color.hub_text_gedimmt));
            // Nutzer rechts, KI links; clear-Nachricht = Trennlinie
            if ("clear".equals(n.rolle)) {
                v.setBackgroundResource(R.drawable.bg_hub_kachel);
                text.setText(R.string.hub_chat_clear_linie);
                text.setTextColor(getResources().getColor(R.color.hub_text_gedimmt));
                zeit.setVisibility(View.GONE);
                FrameLayout rahmen = (FrameLayout) v;
                rahmen.setPadding(dp(16), dp(10), dp(16), dp(10));
            } else if ("nutzer".equals(n.rolle)) {
                v.setBackgroundResource(R.drawable.bg_hub_kachel_aktiv);
                FrameLayout rahmen = (FrameLayout) v;
                rahmen.setPadding(dp(12), dp(12), dp(24), dp(12));
            } else {
                v.setBackgroundResource(R.drawable.bg_hub_kachel);
                FrameLayout rahmen = (FrameLayout) v;
                rahmen.setPadding(dp(24), dp(12), dp(12), dp(12));
            }
            return v;
        }
    }
}
