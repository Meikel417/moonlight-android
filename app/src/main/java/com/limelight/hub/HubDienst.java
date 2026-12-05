package com.limelight.hub;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import com.limelight.nvstream.http.ComputerDetails;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Spricht mit dem Hub-Dienst auf dem PC (Repo Meikel417/Hub-dienst, Port 47900).
 * Alle Methoden blockieren, also nur im Hintergrund aufrufen.
 */
public final class HubDienst {
    public static final int PORT = 47900;
    private static final String PREFS = "hub_dienst";
    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");

    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build();

    /** Uploads von Dateien dürfen länger dauern (50 MB über WLAN). */
    private static final MediaType ROH = MediaType.parse("application/octet-stream");
    private static final OkHttpClient UPLOAD_CLIENT = new OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .readTimeout(300, TimeUnit.SECONDS)
            .build();

    /** Fehler mit einem Text, den man direkt anzeigen kann. */
    public static class Fehler extends Exception {
        public final boolean nichtGekoppelt;
        public final boolean nichtErreichbar;

        public Fehler(String text, boolean nichtGekoppelt, boolean nichtErreichbar) {
            super(text);
            this.nichtGekoppelt = nichtGekoppelt;
            this.nichtErreichbar = nichtErreichbar;
        }
    }

    public static final class Befehl {
        public final String id;
        public final String titel;
        public final boolean rueckfrage;

        Befehl(String id, String titel, boolean rueckfrage) {
            this.id = id;
            this.titel = titel;
            this.rueckfrage = rueckfrage;
        }
    }

    private final Context ctx;
    private final ComputerDetails pc;

    public HubDienst(Context ctx, ComputerDetails pc) {
        this.ctx = ctx.getApplicationContext();
        this.pc = pc;
    }

    /** Für den Stream: nur UUID und die Adresse, mit der gerade gestreamt wird. */
    public HubDienst(Context ctx, String uuid, String host) {
        this(ctx, nurAdresse(uuid, host));
    }

    private static ComputerDetails nurAdresse(String uuid, String host) {
        ComputerDetails pc = new ComputerDetails();
        pc.uuid = uuid;
        if (host != null && !host.isEmpty()) {
            pc.manualAddress = new ComputerDetails.AddressTuple(host, com.limelight.nvstream.http.NvHTTP.DEFAULT_HTTP_PORT);
        }
        return pc;
    }

    // ---------------------------------------------------------------- Gespeichertes

    private SharedPreferences prefs() {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public boolean gekoppelt() {
        return prefs().getString("token_" + pc.uuid, null) != null;
    }

    public void entkoppeln() {
        prefs().edit().remove("token_" + pc.uuid).apply();
    }

    // ---------------------------------------------------------------- Aufrufe

    public void koppeln(String code) throws Fehler {
        JSONObject antwort = rufe("POST", "/koppeln", objekt("code", code, "geraet", Build.MODEL), false);
        String token = antwort.optString("token", null);
        if (token == null || token.isEmpty()) {
            throw new Fehler("Kopplung fehlgeschlagen", false, false);
        }
        prefs().edit().putString("token_" + pc.uuid, token).apply();
    }

    public List<Befehl> befehle() throws Fehler {
        JSONArray liste = rufe("GET", "/befehle", null, true).optJSONArray("befehle");
        List<Befehl> befehle = new ArrayList<>();
        if (liste != null) {
            for (int i = 0; i < liste.length(); i++) {
                JSONObject b = liste.optJSONObject(i);
                if (b != null) {
                    befehle.add(new Befehl(b.optString("id"), b.optString("titel", b.optString("id")),
                            b.optBoolean("rueckfrage")));
                }
            }
        }
        return befehle;
    }

    public void fuehreAus(String id) throws Fehler {
        rufe("POST", "/befehl", objekt("id", id), true);
    }

    /** Monitor 1 ⇄ 2 am PC umschalten. Gibt den Namen des neuen Monitors zurück. */
    public String monitorWechseln() throws Fehler {
        return rufe("POST", "/monitor/wechseln", new JSONObject(), true).optString("monitor", "");
    }

    public String zwischenablageHolen() throws Fehler {
        return rufe("GET", "/zwischenablage", null, true).optString("text", "");
    }

    public void zwischenablageSenden(String text) throws Fehler {
        rufe("POST", "/zwischenablage", objekt("text", text), true);
    }

    // ---------------------------------------------------------------- Chats

    /** Alle Chats als Kurzinfo, neueste zuerst (max. 10). */
    public List<ChatDaten.ChatKurz> chats() throws Fehler {
        return ChatDaten.liste(rufe("GET", "/chats", null, true));
    }

    /** Volltextsuche über alle Chats. Leerer Begriff liefert keine Treffer. */
    public JSONObject chatSuche(String q) throws Fehler {
        return rufe("GET", "/chats/suche", null, true,
                "q=" + urlCodiere(q == null ? "" : q));
    }

    /** Ein kompletter Chat mit seinen Nachrichten. */
    public JSONObject chat(String id) throws Fehler {
        return rufe("GET", "/chats/" + urlCodiere(id), null, true);
    }

    /** Neuen Chat anlegen. Bei 10 Chats wirft der Dienst HTTP 409 („limit“). */
    public JSONObject chatNeu(String titel) throws Fehler {
        return rufe("POST", "/chats", objekt("titel", titel), true);
    }

    public JSONObject chatUmbenennen(String id, String titel) throws Fehler {
        return rufe("POST", "/chats/" + urlCodiere(id) + "/titel", objekt("titel", titel), true);
    }

    public void chatLoeschen(String id) throws Fehler {
        rufe("POST", "/chats/" + urlCodiere(id) + "/loeschen", null, true);
    }

    /**
     * Nachricht senden. Gibt die Antwort des Dienstes zurück:
     * `{"auftrag": id}` für normalen Text, `{"clear": true}` bei `/clear`.
     */
    public JSONObject nachricht(String id, String text) throws Fehler {
        return rufe("POST", "/chats/" + urlCodiere(id) + "/nachricht", objekt("text", text), true);
    }

    /** Status eines KI-Auftrags: laeuft / fertig / fehler. */
    public ChatDaten.AuftragStatus auftrag(String id) throws Fehler {
        return ChatDaten.auftrag(rufe("GET", "/auftrag/" + urlCodiere(id), null, true));
    }

    // ---------------------------------------------------------------- Dateien

    /**
     * Datei an den PC senden (POST /datei). Der Name geht URL-kodiert im
     * X-Dateiname-Header – der Dienst dekodiert ihn selbst.
     * Gibt die Antwort des PC zurück: den vergebenen Namen (bei Duplikat „…-2.pdf“)
     * und bei ZIP-Dateien die abgelegten und übersprungenen Namen.
     */
    public UploadErgebnis dateiSenden(String name, byte[] daten) throws Fehler {
        return dateiSenden(name, daten, null);
    }

    /** Wie {@link #dateiSenden(String, byte[])}, meldet den Sendefortschritt (fortschritt darf null sein). */
    public UploadErgebnis dateiSenden(String name, byte[] daten, FortschrittKoerper.Fortschritt fortschritt)
            throws Fehler {
        long laenge = daten == null ? 0 : daten.length;
        return dateiSenden(name, laenge, () -> new java.io.ByteArrayInputStream(daten), fortschritt);
    }

    /**
     * Wie {@link #dateiSenden(String, byte[])}, aber die Datei wird aus einem Stream gelesen
     * (kein Komplettpuffer). laenge ist die exakte Größe in Byte (Content-Length).
     */
    public UploadErgebnis dateiSenden(String name, long laenge, StromKoerper.Quelle quelle,
                                      FortschrittKoerper.Fortschritt fortschritt) throws Fehler {
        String token = prefs().getString("token_" + pc.uuid, null);
        if (token == null) {
            throw new Fehler("Noch nicht gekoppelt", true, false);
        }
        if (laenge <= 0) {
            throw new Fehler("Leere Datei", false, false);
        }
        List<String> adressen = adressen();
        if (adressen.isEmpty()) {
            throw new Fehler("Keine Adresse für diesen PC bekannt", false, true);
        }
        RequestBody body = new StromKoerper(quelle, laenge, ROH, fortschritt);
        for (String adresse : adressen) {
            String host = adresse.contains(":") ? "[" + adresse + "]" : adresse;
            String url = "http://" + host + ":" + PORT + "/datei";
            Request req = new Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer " + token)
                    .header("X-Dateiname", urlCodiere(DateiRegeln.sichererName(name)))
                    .post(body)
                    .build();
            try (Response resp = UPLOAD_CLIENT.newCall(req).execute()) {
                prefs().edit().putString("adresse_" + pc.uuid, adresse).apply();
                String text = resp.body() != null ? resp.body().string() : "";
                JSONObject json;
                try {
                    json = new JSONObject(text);
                } catch (Exception e) {
                    json = new JSONObject();
                }
                if (resp.code() == 401) {
                    entkoppeln();
                    throw new Fehler("Der PC kennt dieses Handy nicht mehr, bitte neu koppeln", true, false);
                }
                if (!resp.isSuccessful()) {
                    throw new Fehler(json.optString("fehler", "Fehler " + resp.code()), false, false);
                }
                return UploadErgebnis.aus(json);
            } catch (java.io.IOException e) {
                // Nächste Adresse probieren
            }
        }
        throw new Fehler("Hub-Dienst nicht erreichbar. Läuft er auf dem PC?", false, true);
    }

    // ---------------------------------------------------------------- Ablage

    /** Wartende Dokumente aus der PC-Ablage (GET /ablage). */
    public List<AblageDaten.AblageEintrag> ablages() throws Fehler {
        return AblageDaten.ablagesParsen(rufe("GET", "/ablage", null, true).toString());
    }

    /** Ein Dokument mit (ggf. geändertem) Namen ablegen (POST /ablage/&lt;id&gt;). */
    public void ablageBestaetigen(String id, String name) throws Fehler {
        rufe("POST", "/ablage/" + urlCodiere(id), objekt("name", name), true);
    }

    /** Mehrere Dokumente auf einmal ablegen (POST /ablage). */
    public void ablagesBestaetigen(List<String> ids, List<String> namen) throws Fehler {
        JSONArray eintraege = new JSONArray();
        for (int i = 0; i < ids.size(); i++) {
            JSONObject e = new JSONObject();
            try {
                e.put("id", ids.get(i));
                e.put("name", namen.get(i));
            } catch (Exception ignored) {
            }
            eintraege.put(e);
        }
        JSONObject o = new JSONObject();
        try {
            o.put("eintraege", eintraege);
        } catch (Exception ignored) {
        }
        rufe("POST", "/ablage", o, true);
    }

    /** Ein Dokument verwerfen (POST /ablage/&lt;id&gt;/verwerfen). */
    public void ablageVerwerfen(String id) throws Fehler {
        rufe("POST", "/ablage/" + urlCodiere(id) + "/verwerfen", null, true);
    }

    // ---------------------------------------------------------------- Papierkorb

    /** Mails mit Dokumenten aus dem Papierkorb (GET /papierkorb). */
    public List<AblageDaten.PapierkorbEintrag> papierkorb() throws Fehler {
        return AblageDaten.papierkorbParsen(rufe("GET", "/papierkorb", null, true).toString());
    }

    /**
     * Angehakte Mails in den Papierkorb verschieben (POST /papierkorb).
     * Gibt die Antwort des Dienstes zurück: {@code ok}, {@code ids}, {@code ignoriert}.
     */
    public JSONObject papierkorbFreigeben(List<String> ids) throws Fehler {
        JSONArray idListe = new JSONArray();
        for (String id : ids) {
            idListe.put(id);
        }
        JSONObject o = new JSONObject();
        try {
            o.put("ids", idListe);
        } catch (Exception ignored) {
        }
        return rufe("POST", "/papierkorb", o, true);
    }

    // ---------------------------------------------------------------- Dokumente

    /** Unterordner und Dateien eines Ordners (GET /dokumente?ordner=&lt;rel&gt;). */
    public AblageDaten.DokumenteOrdner dokumente(String ordner) throws Fehler {
        String query = "ordner=" + urlCodiere(ordner == null ? "" : ordner);
        return AblageDaten.dokumenteParsen(rufe("GET", "/dokumente", null, true, query).toString());
    }

    /** PDF-Bytes eines wartenden Dokuments (GET /ablage/&lt;id&gt;/pdf). */
    public byte[] ablagePdf(String id) throws Fehler {
        String token = prefs().getString("token_" + pc.uuid, null);
        if (token == null) {
            throw new Fehler("Noch nicht gekoppelt", true, false);
        }
        List<String> adressen = adressen();
        if (adressen.isEmpty()) {
            throw new Fehler("Keine Adresse für diesen PC bekannt", false, true);
        }
        for (String adresse : adressen) {
            String host = adresse.contains(":") ? "[" + adresse + "]" : adresse;
            String url = "http://" + host + ":" + PORT + "/ablage/" + urlCodiere(id) + "/pdf";
            Request req = new Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer " + token)
                    .build();
            try (Response resp = CLIENT.newCall(req).execute()) {
                prefs().edit().putString("adresse_" + pc.uuid, adresse).apply();
                if (resp.code() == 401) {
                    entkoppeln();
                    throw new Fehler("Der PC kennt dieses Handy nicht mehr, bitte neu koppeln", true, false);
                }
                if (!resp.isSuccessful()) {
                    throw new Fehler("Fehler " + resp.code(), false, false);
                }
                return resp.body() != null ? resp.body().bytes() : new byte[0];
            } catch (java.io.IOException e) {
                // Nächste Adresse probieren
            }
        }
        throw new Fehler("Hub-Dienst nicht erreichbar. Läuft er auf dem PC?", false, true);
    }

    // ---------------------------------------------------------------- Technik

    /** URL-kodiert ein Pfad- oder Query-Element (z. B. Chat-ID, Suchbegriff). */
    private static String urlCodiere(String wert) {
        try {
            return java.net.URLEncoder.encode(wert, "UTF-8");
        } catch (Exception e) {
            return wert;
        }
    }

    private static JSONObject objekt(String... paare) {
        JSONObject o = new JSONObject();
        try {
            for (int i = 0; i + 1 < paare.length; i += 2) {
                o.put(paare[i], paare[i + 1]);
            }
        } catch (Exception ignored) {
            // put mit String-Schlüsseln wirft nicht
        }
        return o;
    }

    /** Mögliche Adressen des PCs, die zuletzt funktionierende zuerst. */
    private List<String> adressen() {
        Set<String> liste = new LinkedHashSet<>();
        String letzte = prefs().getString("adresse_" + pc.uuid, null);
        if (letzte != null) {
            liste.add(letzte);
        }
        for (ComputerDetails.AddressTuple a : new ComputerDetails.AddressTuple[]{
                pc.activeAddress, pc.manualAddress, pc.preferredAddress, pc.localAddress, pc.ipv6Address}) {
            if (a != null && a.address != null && !a.address.isEmpty()) {
                liste.add(a.address);
            }
        }
        return new ArrayList<>(liste);
    }

    private JSONObject rufe(String methode, String pfad, JSONObject daten, boolean mitSchluessel) throws Fehler {
        return rufe(methode, pfad, daten, mitSchluessel, null);
    }

    /** Wie {@link #rufe(String, String, JSONObject, boolean)}, mit Query-String (ohne `?`). */
    private JSONObject rufe(String methode, String pfad, JSONObject daten, boolean mitSchluessel,
                            String query) throws Fehler {
        String token = prefs().getString("token_" + pc.uuid, null);
        if (mitSchluessel && token == null) {
            throw new Fehler("Noch nicht gekoppelt", true, false);
        }
        List<String> adressen = adressen();
        if (adressen.isEmpty()) {
            throw new Fehler("Keine Adresse für diesen PC bekannt", false, true);
        }
        for (String adresse : adressen) {
            String host = adresse.contains(":") ? "[" + adresse + "]" : adresse;
            String url = "http://" + host + ":" + PORT + pfad
                    + (query != null && !query.isEmpty() ? "?" + query : "");
            Request.Builder req = new Request.Builder().url(url);
            if (mitSchluessel) {
                req.header("Authorization", "Bearer " + token);
            }
            if ("POST".equals(methode)) {
                req.post(RequestBody.create(daten != null ? daten.toString() : "{}", JSON));
            }
            try (Response resp = CLIENT.newCall(req.build()).execute()) {
                prefs().edit().putString("adresse_" + pc.uuid, adresse).apply();
                String text = resp.body() != null ? resp.body().string() : "";
                JSONObject json;
                try {
                    json = new JSONObject(text);
                } catch (Exception e) {
                    json = new JSONObject();
                }
                if (resp.code() == 401) {
                    entkoppeln();
                    throw new Fehler("Der PC kennt dieses Handy nicht mehr, bitte neu koppeln", true, false);
                }
                if (!resp.isSuccessful()) {
                    throw new Fehler(json.optString("fehler", "Fehler " + resp.code()), false, false);
                }
                return json;
            } catch (java.io.IOException e) {
                // Nächste Adresse probieren
            }
        }
        throw new Fehler("Hub-Dienst nicht erreichbar. Läuft er auf dem PC?", false, true);
    }
}
