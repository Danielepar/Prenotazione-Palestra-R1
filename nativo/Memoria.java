package __PKG__;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

/** Impostazioni e registro eventi, salvati sul telefono e leggibili anche con l'app chiusa. */
final class Memoria {
    private Memoria() { }

    static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("prenota", Context.MODE_PRIVATE);
    }

    static void salva(Context c, String cfg, boolean attivo) {
        sp(c).edit().putString("cfg", cfg).putBoolean("attivo", attivo).apply();
    }

    static boolean attivo(Context c) {
        return sp(c).getBoolean("attivo", false);
    }

    static JSONObject cfg(Context c) {
        try {
            String s = sp(c).getString("cfg", null);
            return s == null ? null : new JSONObject(s);
        } catch (Exception e) {
            return null;
        }
    }

    static synchronized void reg(Context c, String testo, boolean errore) {
        try {
            SharedPreferences p = sp(c);
            JSONArray vecchio = new JSONArray(p.getString("reg", "[]"));
            JSONArray nuovo = new JSONArray();
            for (int i = Math.max(0, vecchio.length() - 79); i < vecchio.length(); i++) nuovo.put(vecchio.get(i));
            long n = p.getLong("regN", 0) + 1;
            JSONObject r = new JSONObject();
            r.put("n", n);
            r.put("t", System.currentTimeMillis());
            r.put("m", testo == null ? "" : testo);
            r.put("e", errore);
            nuovo.put(r);
            p.edit().putString("reg", nuovo.toString()).putLong("regN", n).apply();
        } catch (Exception e) { }
    }

    static synchronized JSONArray righe(Context c) {
        try {
            return new JSONArray(sp(c).getString("reg", "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    /** Esito di una prenotazione (per la schermata LOG e per la home). Ne tiene gli ultimi 100. */
    static synchronized void esito(Context c, long t, String corso, String giorno, String data, String ora, boolean ok, String motivo) {
        try {
            SharedPreferences p = sp(c);
            JSONArray vecchio = new JSONArray(p.getString("esiti", "[]"));
            JSONArray nuovo = new JSONArray();
            for (int i = Math.max(0, vecchio.length() - 99); i < vecchio.length(); i++) nuovo.put(vecchio.get(i));
            long n = p.getLong("esitiN", 0) + 1;
            JSONObject r = new JSONObject();
            r.put("n", n);
            r.put("t", t);
            r.put("corso", corso == null ? "" : corso);
            r.put("giorno", giorno == null ? "" : giorno);
            r.put("data", data == null ? "" : data);
            r.put("ora", ora == null ? "" : ora);
            r.put("ok", ok);
            r.put("motivo", motivo == null ? "" : motivo);
            nuovo.put(r);
            p.edit().putString("esiti", nuovo.toString()).putLong("esitiN", n).apply();
        } catch (Exception e) { }
    }

    static synchronized JSONArray esiti(Context c) {
        try {
            return new JSONArray(sp(c).getString("esiti", "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }
}
