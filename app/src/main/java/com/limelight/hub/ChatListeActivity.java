package com.limelight.hub;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import com.limelight.R;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Chat-Liste des Hub-Dienstes: Suchfeld (ab 2 Zeichen Suche, sonst Liste),
 * langer Druck = Umbenennen/Löschen, Antippen = Chat öffnen.
 * Netzwerk immer im Hintergrund-Thread, UI per runOnUiThread, Fehler als Toast.
 */
public class ChatListeActivity extends Activity {
    public static final String EXTRA_PC_UUID = "pc_uuid";
    public static final String EXTRA_PC_NAME = "pc_name";

    private static final int SUCHE_MIN_ZEICHEN = 2;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private HubDienst dienst;
    private final List<ChatDaten.ChatKurz> chats = new ArrayList<>();
    private Adapter adapter;
    private ListView liste;
    private TextView leerHinweis;
    private EditText suche;
    private String letzerSuchbegriff = "";
    private boolean laedt;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_chat_liste);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            getWindow().setStatusBarColor(getResources().getColor(R.color.hub_hintergrund));
            getWindow().setNavigationBarColor(getResources().getColor(R.color.hub_hintergrund));
        }

        final String uuid = getIntent().getStringExtra(EXTRA_PC_UUID);
        if (uuid == null || uuid.isEmpty()) {
            Toast.makeText(this, R.string.hub_chats_kein_pc, Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        dienst = new HubDienst(this, uuid, null);
        TextView pcChip = findViewById(R.id.chatListePc);
        String name = getIntent().getStringExtra(EXTRA_PC_NAME);
        if (name != null && !name.isEmpty()) {
            pcChip.setText(name);
        } else {
            pcChip.setVisibility(View.GONE);
        }

        suche = findViewById(R.id.chatListeSuche);
        suche.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                suche(s.toString());
            }
        });

        liste = findViewById(R.id.chatListe);
        leerHinweis = findViewById(R.id.chatListeLeer);
        adapter = new Adapter();
        liste.setAdapter(adapter);
        liste.setOnItemClickListener((parent, view, position, id) -> oeffneChat(chats.get(position)));
        liste.setOnItemLongClickListener((parent, view, position, id) -> {
            frageChatAktion(chats.get(position));
            return true;
        });

        findViewById(R.id.chatListeNeu).setOnClickListener(v -> frageNeuenChat());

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
        final String begriff = letzerSuchbegriff.trim();
        final boolean suchen = begriff.length() >= SUCHE_MIN_ZEICHEN;
        new Thread(() -> {
            List<ChatDaten.ChatKurz> ergebnis = null;
            HubDienst.Fehler fehler = null;
            try {
                ergebnis = suchen ? sucheTreffer(begriff) : dienst.chats();
            } catch (HubDienst.Fehler e) {
                fehler = e;
            } catch (RuntimeException e) {
                fehler = new HubDienst.Fehler(String.valueOf(e.getMessage()), false, false);
            }
            final List<ChatDaten.ChatKurz> r = ergebnis;
            final HubDienst.Fehler f = fehler;
            runOnUiThread(() -> {
                if (isFinishing()) {
                    return;
                }
                laedt = false;
                if (f != null) {
                    zeigeFehler(f);
                } else {
                    chats.clear();
                    chats.addAll(r);
                    adapter.notifyDataSetChanged();
                    leerHinweis.setVisibility(chats.isEmpty() ? View.VISIBLE : View.GONE);
                }
            });
        }).start();
    }

    /** Suchtreffer (chat_id/titel/ausschnitt) in Kurzinfos umwandeln. */
    private List<ChatDaten.ChatKurz> sucheTreffer(String begriff) throws HubDienst.Fehler {
        JSONObject antwort = dienst.chatSuche(begriff);
        List<ChatDaten.ChatKurz> ergebnis = new ArrayList<>();
        JSONArray treffer = antwort.optJSONArray("treffer");
        if (treffer != null) {
            for (int i = 0; i < treffer.length(); i++) {
                JSONObject t = treffer.optJSONObject(i);
                if (t == null) {
                    continue;
                }
                ergebnis.add(new ChatDaten.ChatKurz(
                        t.optString("chat_id", ""),
                        t.optString("titel", ""),
                        t.optString("zeit", ""),
                        t.optString("ausschnitt", "")));
            }
        }
        return ergebnis;
    }

    /** Entprellt die Suche: erst laden, wenn der Begriff kurz stabil war. */
    private void suche(final String begriff) {
        letzerSuchbegriff = begriff == null ? "" : begriff;
        handler.removeCallbacks(sucheLaden);
        handler.postDelayed(sucheLaden, 300);
    }

    private final Runnable sucheLaden = new Runnable() {
        @Override
        public void run() {
            lade();
        }
    };

    // ---------------------------------------------------------------- Aktionen

    private void oeffneChat(ChatDaten.ChatKurz chat) {
        if (chat.id == null || chat.id.isEmpty()) {
            return;
        }
        Intent i = new Intent(this, ChatActivity.class);
        i.putExtra(ChatActivity.EXTRA_CHAT_ID, chat.id);
        i.putExtra(ChatActivity.EXTRA_CHAT_TITEL, chat.titel);
        i.putExtra(EXTRA_PC_UUID, getIntent().getStringExtra(EXTRA_PC_UUID));
        i.putExtra(EXTRA_PC_NAME, getIntent().getStringExtra(EXTRA_PC_NAME));
        startActivity(i);
    }

    /** Langer Druck auf einen Eintrag: Umbenennen oder Löschen (mit Rückfrage). */
    private void frageChatAktion(final ChatDaten.ChatKurz chat) {
        new AlertDialog.Builder(this)
                .setTitle(chat.titel)
                .setItems(new String[]{
                        getString(R.string.hub_chats_umbenennen),
                        getString(R.string.hub_chats_loeschen)}, (d, w) -> {
                    if (w == 0) {
                        frageUmbenennen(chat);
                    } else {
                        frageLoeschen(chat);
                    }
                })
                .setNegativeButton(R.string.hub_abbrechen, null)
                .show();
    }

    private void frageUmbenennen(final ChatDaten.ChatKurz chat) {
        EditText eingabe = new EditText(this);
        eingabe.setInputType(InputType.TYPE_CLASS_TEXT);
        eingabe.setText(chat.titel);
        eingabe.setSelection(eingabe.getText().length());
        FrameLayout rahmen = new FrameLayout(this);
        int pad = dp(24);
        rahmen.setPadding(pad, dp(8), pad, 0);
        rahmen.addView(eingabe);
        new AlertDialog.Builder(this)
                .setTitle(R.string.hub_chats_umbenennen)
                .setView(rahmen)
                .setPositiveButton(R.string.hub_speichern, (d, w) -> {
                    String titel = eingabe.getText().toString().trim();
                    if (titel.isEmpty()) {
                        return;
                    }
                    imHintergrund(() -> {
                        dienst.chatUmbenennen(chat.id, titel);
                        return Boolean.TRUE;
                    }, ok -> lade(), this::zeigeFehler);
                })
                .setNegativeButton(R.string.hub_abbrechen, null)
                .show();
    }

    private void frageLoeschen(final ChatDaten.ChatKurz chat) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.hub_chats_loeschen)
                .setMessage(getString(R.string.hub_chats_loeschen_frage, chat.titel))
                .setPositiveButton(R.string.hub_chats_loeschen, (d, w) ->
                        imHintergrund(() -> {
                            dienst.chatLoeschen(chat.id);
                            return Boolean.TRUE;
                        }, ok -> lade(), this::zeigeFehler))
                .setNegativeButton(R.string.hub_abbrechen, null)
                .show();
    }

    private void frageNeuenChat() {
        EditText eingabe = new EditText(this);
        eingabe.setInputType(InputType.TYPE_CLASS_TEXT);
        eingabe.setHint(R.string.hub_chats_neu_titel);
        FrameLayout rahmen = new FrameLayout(this);
        int pad = dp(24);
        rahmen.setPadding(pad, dp(8), pad, 0);
        rahmen.addView(eingabe);
        new AlertDialog.Builder(this)
                .setTitle(R.string.hub_chats_neu)
                .setView(rahmen)
                .setPositiveButton(R.string.hub_speichern, (d, w) -> {
                    String titel = eingabe.getText().toString().trim();
                    if (titel.isEmpty()) {
                        return;
                    }
                    imHintergrund(() -> dienst.chatNeu(titel), antwort -> {
                        String id = antwort.optString("id", "");
                        if (!id.isEmpty()) {
                            oeffneChat(new ChatDaten.ChatKurz(id, titel, "", ""));
                        } else {
                            lade();
                        }
                    }, fehler -> {
                        if ("limit".equals(fehler.getMessage())) {
                            Toast.makeText(this, R.string.hub_chats_neu_limit, Toast.LENGTH_LONG).show();
                        } else {
                            zeigeFehler(fehler);
                        }
                    });
                })
                .setNegativeButton(R.string.hub_abbrechen, null)
                .show();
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
            return chats.size();
        }

        @Override
        public ChatDaten.ChatKurz getItem(int position) {
            return chats.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View v = convertView;
            if (v == null) {
                v = getLayoutInflater().inflate(R.layout.chat_eintrag, parent, false);
            }
            ChatDaten.ChatKurz chat = chats.get(position);
            TextView titel = v.findViewById(R.id.chatEintragTitel);
            TextView letzte = v.findViewById(R.id.chatEintragLetzte);
            titel.setText(chat.titel.isEmpty() ? chat.id : chat.titel);
            String hinweis = chat.letzte == null ? "" : chat.letzte;
            if (hinweis.isEmpty()) {
                hinweis = chat.geaendert == null ? "" : chat.geaendert;
            }
            letzte.setText(hinweis);
            letzte.setVisibility(hinweis.isEmpty() ? View.GONE : View.VISIBLE);
            return v;
        }
    }
}
