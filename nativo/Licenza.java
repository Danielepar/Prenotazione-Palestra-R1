package __PKG__;

import android.content.Context;
import android.provider.Settings;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Licenza: il telefono ha un seriale (ricavato dall'Android ID, non modificabile) che viene
 * confrontato con un foglio Google del proprietario. Funziona anche con l'app chiusa.
 */
final class Licenza {
    private Licenza() { }

    /** Seriale del telefono, es. K7QX-5M2R. Non e' un dato personale e non contiene l'Android ID in chiaro. */
    static String seriale(Context c) {
        try {
            String id = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ANDROID_ID);
            if (id == null) id = "sconosciuto";
            byte[] h = MessageDigest.getInstance("SHA-256").digest(("prenota-rowing:" + id).getBytes("UTF-8"));
            String alf = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < 8; i++) {
                s.append(alf.charAt(h[i] & 31));
                if (i == 3) s.append('-');
            }
            return s.toString();
        } catch (Exception e) {
            return "SCONOSCIUTO";
        }
    }

    private static String enc(String s) throws Exception {
        return URLEncoder.encode(s == null ? "" : s, "UTF-8");
    }

    private static long fineGiorno(String data) {
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
            f.setTimeZone(TimeZone.getTimeZone("Europe/Rome"));
            return f.parse(data + " 23:59:59").getTime();
        } catch (Exception e) {
            return 0L;
        }
    }

    /** Interroga il foglio. Lancia eccezione se non raggiungibile o se la risposta non e' valida. */
    private static JSONObject online(Context c, String url, String attivazione, String versione) throws Exception {
        String q = url + (url.contains("?") ? "&" : "?") + "id=" + enc(seriale(c)) + "&serial=" + enc(attivazione == null ? "" : attivazione.trim()) + "&v=" + enc(versione);
        HttpURLConnection hc = (HttpURLConnection) new URL(q).openConnection();
        hc.setRequestMethod("GET");
        hc.setConnectTimeout(8000);
        hc.setReadTimeout(12000);
        hc.setInstanceFollowRedirects(true);
        StringBuilder sb = new StringBuilder();
        BufferedReader br = new BufferedReader(new InputStreamReader(hc.getInputStream(), "UTF-8"));
        String riga;
        while ((riga = br.readLine()) != null) sb.append(riga);
        br.close();
        JSONObject j = new JSONObject(sb.toString());
        JSONObject r = new JSONObject();
        r.put("stato", j.optString("stato", "attesa"));
        r.put("msg", j.optString("msg", ""));
        String sc = j.optString("scadenza", "");
        r.put("scadenzaMs", sc.length() >= 10 ? fineGiorno(sc.substring(0, 10)) : 0L);
        r.put("scadenza", sc.length() >= 10 ? sc.substring(0, 10) : "");
        r.put("online", true);
        return r;
    }

    /** Controlla la licenza (senza mai lanciare eccezioni). Se offline usa l'ultima risposta valida. */
    static JSONObject controlla(Context c, String url, String attivazione, String versione) {
        JSONObject r = new JSONObject();
        try {
            if (url == null || url.trim().length() == 0) {
                r.put("stato", "ok");
                r.put("scadenzaMs", Long.MAX_VALUE);
                r.put("scadenza", "");
                r.put("online", false);
                r.put("nonConfigurata", true);
                return r;
            }
            try {
                r = online(c, url.trim(), attivazione, versione);
                Memoria.sp(c).edit().putString("lic", r.toString()).apply();
                return r;
            } catch (Exception e) {
                String s = Memoria.sp(c).getString("lic", null);
                if (s != null) {
                    JSONObject v = new JSONObject(s);
                    v.put("online", false);
                    return v;
                }
                r = new JSONObject();
                r.put("stato", "offline");
                r.put("scadenzaMs", 0L);
                r.put("scadenza", "");
                r.put("online", false);
                return r;
            }
        } catch (Exception e) {
            return r;
        }
    }

    /** null = tutto ok, altrimenti il messaggio da mostrare. */
    static String blocco(JSONObject r) {
        String stato = r.optString("stato", "offline");
        if ("ok".equals(stato)) {
            if (System.currentTimeMillis() > r.optLong("scadenzaMs", 0L)) return "App non attiva: contatta il proprietario dell'app.";
            return null;
        }
        if ("scaduta".equals(stato)) return "App non attiva: contatta il proprietario dell'app.";
        if ("bloccata".equals(stato)) return "App non attiva: contatta il proprietario dell'app.";
        if ("seriale".equals(stato)) return "Seriale di attivazione non valido: controllalo o contatta il proprietario dell'app.";
        if ("attesa".equals(stato)) return "App da attivare: comunica il tuo codice dispositivo al proprietario dell'app.";
        return "Impossibile verificare la licenza: controlla la connessione a internet.";
    }
}
