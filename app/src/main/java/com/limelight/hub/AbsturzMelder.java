package com.limelight.hub;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.ApplicationExitInfo;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Build;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.limelight.BuildConfig;
import com.limelight.R;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Hält Abstürze fest, damit man sie ohne PC/ADB ansehen kann.
 * Java-Abstürze schreibt ein eigener Handler in eine Datei; Abstürze im nativen Code
 * (Video/Audio/Netz in C) liefert Android ab Version 11 beim nächsten Start nach.
 * Beim nächsten Start des Hubs erscheint der Bericht mit Kopieren/Teilen-Knopf.
 */
public final class AbsturzMelder {
    private static final String ORDNER = "absturz";
    private static final String JAVA_DATEI = "java.txt";
    private static final String LETZTER = "letzter.txt";
    private static final String PREFS = "hub_absturz";
    private static final String KEY_GESEHEN = "exit_gesehen_bis";
    private static final int MAX_ZEICHEN = 120_000;

    private AbsturzMelder() {}

    public static void installiere(Context ctx) {
        final Context app = ctx.getApplicationContext();
        final Thread.UncaughtExceptionHandler vorher = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, fehler) -> {
            try {
                StringWriter sw = new StringWriter();
                PrintWriter pw = new PrintWriter(sw);
                pw.println("Java-Absturz im Thread \"" + thread.getName() + "\"");
                pw.println("Zeit: " + jetzt());
                fehler.printStackTrace(pw);
                pw.flush();
                schreibe(new File(ordner(app), JAVA_DATEI), sw.toString());
            } catch (Throwable ignored) {
                // Beim Absturz darf hier nichts mehr schiefgehen
            }
            if (vorher != null) {
                vorher.uncaughtException(thread, fehler);
            }
        });
    }

    /** Zeigt einen neuen Absturzbericht an, falls es seit dem letzten Mal einen gab. */
    public static void zeigeNeuenBericht(final Activity activity) {
        new Thread(() -> {
            final String bericht = sammle(activity.getApplicationContext());
            if (bericht == null) {
                return;
            }
            activity.runOnUiThread(() -> {
                if (!activity.isFinishing()) {
                    zeige(activity, bericht, true);
                }
            });
        }).start();
    }

    /** Zeigt den zuletzt gespeicherten Bericht nochmal (langer Druck auf den Titel). */
    public static void zeigeLetztenBericht(Activity activity) {
        String text = lies(new File(ordner(activity), LETZTER));
        if (text == null) {
            Toast.makeText(activity, R.string.hub_absturz_keiner, Toast.LENGTH_SHORT).show();
            return;
        }
        zeige(activity, text, false);
    }

    private static String sammle(Context ctx) {
        StringBuilder sb = new StringBuilder();
        boolean neu = false;

        File java = new File(ordner(ctx), JAVA_DATEI);
        String javaText = lies(java);
        if (javaText != null) {
            sb.append(javaText).append('\n');
            //noinspection ResultOfMethodCallIgnored
            java.delete();
            neu = true;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            neu |= sammleExitInfos(ctx, sb, javaText != null);
        }

        if (!neu) {
            return null;
        }

        String logcat = logcat();
        if (logcat != null) {
            sb.append("\n===== Log (letzte Zeilen) =====\n").append(logcat);
        }

        String kopf = "Moonlight DE / Hub, Build " + BuildConfig.HUB_BUILD
                + " (" + BuildConfig.VERSION_NAME + ")\n"
                + "Gerät: " + Build.MANUFACTURER + " " + Build.MODEL
                + ", Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")\n\n";
        String text = kopf + sb;
        if (text.length() > MAX_ZEICHEN) {
            text = text.substring(0, MAX_ZEICHEN) + "\n… (gekürzt)";
        }
        schreibe(new File(ordner(ctx), LETZTER), text);
        return text;
    }

    @android.annotation.TargetApi(Build.VERSION_CODES.R)
    private static boolean sammleExitInfos(Context ctx, StringBuilder sb, boolean javaSchonDa) {
        ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
        if (am == null) {
            return false;
        }
        SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long gesehen = p.getLong(KEY_GESEHEN, 0);
        long neuester = gesehen;
        boolean neu = false;
        List<ApplicationExitInfo> liste;
        try {
            liste = am.getHistoricalProcessExitReasons(ctx.getPackageName(), 0, 10);
        } catch (Exception e) {
            return false;
        }
        for (ApplicationExitInfo info : liste) {
            if (info.getTimestamp() <= gesehen) {
                continue;
            }
            neuester = Math.max(neuester, info.getTimestamp());
            int grund = info.getReason();
            if (grund != ApplicationExitInfo.REASON_CRASH
                    && grund != ApplicationExitInfo.REASON_CRASH_NATIVE
                    && grund != ApplicationExitInfo.REASON_ANR) {
                continue;
            }
            // Java-Absturz steht schon vollständig drin
            if (grund == ApplicationExitInfo.REASON_CRASH && javaSchonDa) {
                continue;
            }
            neu = true;
            sb.append("===== ").append(grundText(grund)).append(" =====\n");
            sb.append("Zeit: ").append(zeit(info.getTimestamp())).append('\n');
            if (info.getDescription() != null) {
                sb.append("Beschreibung: ").append(info.getDescription()).append('\n');
            }
            sb.append("Prozess: ").append(info.getProcessName()).append('\n');
            if (grund != ApplicationExitInfo.REASON_CRASH) {
                try (InputStream in = info.getTraceInputStream()) {
                    if (in != null) {
                        sb.append(lies(in, 60_000)).append('\n');
                    }
                } catch (Exception ignored) {
                    // Trace nicht lesbar, dann eben ohne
                }
            }
            sb.append('\n');
        }
        p.edit().putLong(KEY_GESEHEN, neuester).apply();
        return neu;
    }

    private static String grundText(int grund) {
        switch (grund) {
            case ApplicationExitInfo.REASON_CRASH_NATIVE:
                return "Absturz im nativen Code";
            case ApplicationExitInfo.REASON_ANR:
                return "App hing (reagierte nicht)";
            default:
                return "Java-Absturz";
        }
    }

    private static String logcat() {
        try {
            Process proc = Runtime.getRuntime().exec(new String[]{"logcat", "-d", "-v", "time", "-t", "400"});
            String text = lies(proc.getInputStream(), 50_000);
            proc.destroy();
            return text.isEmpty() ? null : text;
        } catch (Exception e) {
            return null;
        }
    }

    private static void zeige(final Activity activity, final String text, boolean neu) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextIsSelectable(true);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextSize(10);
        int pad = (int) (16 * activity.getResources().getDisplayMetrics().density);
        tv.setPadding(pad, pad / 2, pad, pad / 2);
        ScrollView sv = new ScrollView(activity);
        sv.addView(tv);

        new AlertDialog.Builder(activity)
                .setTitle(neu ? R.string.hub_absturz_titel_neu : R.string.hub_absturz_titel)
                .setView(sv)
                .setPositiveButton(R.string.hub_absturz_kopieren, (d, w) -> {
                    ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("Absturzbericht", text));
                        Toast.makeText(activity, R.string.hub_absturz_kopiert, Toast.LENGTH_SHORT).show();
                    }
                })
                .setNeutralButton(R.string.hub_absturz_teilen, (d, w) -> {
                    Intent i = new Intent(Intent.ACTION_SEND);
                    i.setType("text/plain");
                    i.putExtra(Intent.EXTRA_SUBJECT, "Absturzbericht Hub");
                    i.putExtra(Intent.EXTRA_TEXT, text);
                    try {
                        activity.startActivity(Intent.createChooser(i, activity.getString(R.string.hub_absturz_teilen)));
                    } catch (Exception ignored) {
                        // Nichts zum Teilen da
                    }
                })
                .setNegativeButton(R.string.hub_absturz_schliessen, null)
                .show();
    }

    private static File ordner(Context ctx) {
        File f = new File(ctx.getFilesDir(), ORDNER);
        //noinspection ResultOfMethodCallIgnored
        f.mkdirs();
        return f;
    }

    private static String jetzt() {
        return zeit(System.currentTimeMillis());
    }

    private static String zeit(long ms) {
        return new SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.GERMANY).format(new Date(ms));
    }

    private static void schreibe(File f, String text) {
        try (Writer w = new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8)) {
            w.write(text);
        } catch (Exception ignored) {
            // Dann gibt es eben keinen Bericht
        }
    }

    private static String lies(File f) {
        if (!f.exists()) {
            return null;
        }
        try (InputStream in = new FileInputStream(f)) {
            String s = lies(in, MAX_ZEICHEN);
            return s.isEmpty() ? null : s;
        } catch (Exception e) {
            return null;
        }
    }

    private static String lies(InputStream in, int max) throws java.io.IOException {
        StringBuilder sb = new StringBuilder();
        BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        String zeile;
        while ((zeile = r.readLine()) != null && sb.length() < max) {
            sb.append(zeile).append('\n');
        }
        return sb.toString();
    }
}
