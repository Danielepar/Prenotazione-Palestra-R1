package __PKG__;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Calendar;
import java.util.Locale;

/** Calcola la prossima partenza e imposta la sveglia esatta di Android (funziona anche con l'app chiusa). */
final class Pianifica {
    static final long ANTICIPO = 90000L; // il servizio parte 90 secondi prima della partenza
    private static final String[] SIGLE = {"dom", "lun", "mar", "mer", "gio", "ven", "sab"};

    private Pianifica() { }

    static int indiceGiorno(String nome) {
        if (nome == null) return -1;
        String n = nome.trim().toLowerCase(Locale.ITALY);
        if (n.length() < 3) return -1;
        String p = n.substring(0, 3);
        for (int i = 0; i < SIGLE.length; i++) if (SIGLE[i].equals(p)) return i;
        return -1;
    }

    static boolean esatta(Context c) {
        if (Build.VERSION.SDK_INT < 31) return true;
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        return am.canScheduleExactAlarms();
    }

    /** Partenza di una singola prenotazione (pDay + pTime) strettamente dopo "da", oppure -1. */
    static long triggerRiga(JSONObject x, long da) {
        int g = indiceGiorno(x.optString("pDay"));
        String[] hm = x.optString("pTime").split(":");
        if (g < 0 || hm.length < 2) return -1;
        int h, m;
        try {
            h = Integer.parseInt(hm[0].trim());
            m = Integer.parseInt(hm[1].trim());
        } catch (Exception e) {
            return -1;
        }
        Calendar t = Calendar.getInstance();
        t.setTimeInMillis(da);
        t.set(Calendar.HOUR_OF_DAY, h);
        t.set(Calendar.MINUTE, m);
        t.set(Calendar.SECOND, 0);
        t.set(Calendar.MILLISECOND, 0);
        int dow = t.get(Calendar.DAY_OF_WEEK) - 1;
        t.add(Calendar.DAY_OF_MONTH, (g - dow + 7) % 7);
        if (t.getTimeInMillis() <= da) t.add(Calendar.DAY_OF_MONTH, 7);
        return t.getTimeInMillis();
    }

    /** Prossima partenza (millisecondi) tra tutte le prenotazioni, oppure -1 se non ce ne sono. */
    static long prossimoTrigger(JSONObject cfg, long da) {
        JSONArray b = cfg.optJSONArray("prenotazioni");
        if (b == null) return -1;
        long best = -1;
        for (int i = 0; i < b.length(); i++) {
            JSONObject x = b.optJSONObject(i);
            if (x == null) continue;
            long t = triggerRiga(x, da);
            if (t > 0 && (best < 0 || t < best)) best = t;
        }
        return best;
    }

    private static PendingIntent pi(Context c, long t) {
        Intent i = new Intent(c, WakeReceiver.class);
        i.putExtra("t", t);
        return PendingIntent.getBroadcast(c, 42, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Imposta (o cancella) la sveglia per la prossima partenza. Restituisce la partenza o -1. */
    static long prossima(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        JSONObject cfg = Memoria.cfg(c);
        if (!Memoria.attivo(c) || cfg == null) {
            am.cancel(pi(c, 0));
            return -1;
        }
        long now = System.currentTimeMillis();
        long t = prossimoTrigger(cfg, now);
        if (t < 0) {
            am.cancel(pi(c, 0));
            return -1;
        }
        long quando = Math.max(t - ANTICIPO, now + 2000);
        try {
            if (esatta(c)) {
                Intent apri = c.getPackageManager().getLaunchIntentForPackage(c.getPackageName());
                PendingIntent show = PendingIntent.getActivity(c, 2, apri,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                am.setAlarmClock(new AlarmManager.AlarmClockInfo(quando, show), pi(c, t));
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, quando, pi(c, t));
                Memoria.reg(c, "Sveglia NON esatta: consenti 'Sveglie e promemoria' all'app.", true);
            }
        } catch (Exception e) {
            Memoria.reg(c, "Sveglia non impostata: " + e.getMessage(), true);
        }
        return t;
    }
}
