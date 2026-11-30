package com.limelight.hub;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import com.limelight.R;
import com.limelight.binding.input.KeyboardTranslator;
import com.limelight.nvstream.NvConnection;
import com.limelight.ui.gamemenu.GameMenuFragment;

/**
 * Abmelden, Herunterfahren, Energie sparen und Neustart aus dem Spielmenü.
 * Ist der PC mit dem Hub-Dienst gekoppelt, läuft es darüber. Sonst wird
 * Win+R geöffnet und der passende Windows-Befehl eingetippt. Das klappt
 * unabhängig von der Windows-Sprache, anders als die alten Win+X-Menübuchstaben.
 */
public final class EnergieBefehl {
    public enum Art {
        ABMELDEN("abmelden", "shutdown /l", true),
        HERUNTERFAHREN("herunterfahren", "shutdown /s /t 0", true),
        ENERGIE_SPAREN("energie_sparen", "rundll32.exe powrprof.dll,SetSuspendState 0,1,0", false),
        NEUSTART("neustart", "shutdown /r /t 0", true);

        final String id;
        final String windowsBefehl;
        final boolean rueckfrage;

        Art(String id, String windowsBefehl, boolean rueckfrage) {
            this.id = id;
            this.windowsBefehl = windowsBefehl;
            this.rueckfrage = rueckfrage;
        }
    }

    private EnergieBefehl() {}

    public static void ausfuehren(Activity activity, NvConnection conn, String uuid, String host,
                                  Art art, String titel) {
        Runnable los = () -> senden(activity, conn, uuid, host, art, titel);
        if (art.rueckfrage) {
            new AlertDialog.Builder(activity)
                    .setTitle(titel)
                    .setMessage(activity.getString(R.string.hub_werkzeuge_wirklich, titel))
                    .setPositiveButton(R.string.hub_werkzeuge_ja, (d, w) -> los.run())
                    .setNegativeButton(R.string.hub_abbrechen, null)
                    .show();
        } else {
            los.run();
        }
    }

    private static void senden(Activity activity, NvConnection conn, String uuid, String host,
                               Art art, String titel) {
        HubDienst dienst = uuid != null ? new HubDienst(activity, uuid, host) : null;
        if (dienst == null || !dienst.gekoppelt()) {
            perTastatur(conn, art);
            return;
        }
        new Thread(() -> {
            boolean ok;
            try {
                dienst.fuehreAus(art.id);
                ok = true;
            } catch (HubDienst.Fehler e) {
                ok = false;
            }
            final boolean geklappt = ok;
            activity.runOnUiThread(() -> {
                if (geklappt) {
                    Toast.makeText(activity, activity.getString(R.string.hub_werkzeuge_ausgefuehrt, titel),
                            Toast.LENGTH_SHORT).show();
                } else {
                    // Befehl fehlt in der Liste des PCs oder Dienst nicht erreichbar
                    perTastatur(conn, art);
                }
            });
        }).start();
    }

    private static void perTastatur(NvConnection conn, Art art) {
        if (conn == null) {
            return;
        }
        Handler h = new Handler(Looper.getMainLooper());
        GameMenuFragment.sendKeys(conn, new short[]{KeyboardTranslator.VK_LWIN, KeyboardTranslator.VK_R});
        // Das Ausführen-Fenster braucht über den Stream manchmal über eine Sekunde, bis es den
        // Fokus hat. Vorher getippter Text geht verloren, deshalb großzügig warten.
        h.postDelayed(() -> conn.sendUtf8Text(art.windowsBefehl), 1800);
        h.postDelayed(() -> GameMenuFragment.sendKeys(conn, new short[]{KeyboardTranslator.VK_RETURN}), 2800);
    }
}
