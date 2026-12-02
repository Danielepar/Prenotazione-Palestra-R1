package __PKG__;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/** Motore di prenotazione nativo: stessa logica della versione web, ma funziona con l'app chiusa. */
final class Motore {
    static final String BASE = "https://inforyouwebgw.teamsystem.com/api/v1";
    static final String IYES = "http://2.40.178.26:65432";
    static final int COMPANY = 2;
    static final int TENTATIVI = 20;
    static final long PAUSA = 250L;
    static final int FINESTRA = 7; // giorni, dopo la partenza, in cui cerco la lezione indicata
    private static final String[] NOMI = {"Domenica", "Lunedì", "Martedì", "Mercoledì", "Giovedì", "Venerdì", "Sabato"};
    static volatile long skew = 0; // ms: orologio del server meno orologio del telefono (solo se supera 2 s)

    private Motore() { }

    static long adesso() {
        return System.currentTimeMillis() + skew;
    }

    static void dormi(long ms) {
        try {
            Thread.sleep(Math.max(1, ms));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // ---------- date ----------
    static Calendar cal(long ms) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        return c;
    }

    static String ymd(Calendar c) {
        return String.format(Locale.US, "%04d-%02d-%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    static long inizioMs(String data, String ora) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(Integer.parseInt(data.substring(0, 4)), Integer.parseInt(data.substring(5, 7)) - 1,
                Integer.parseInt(data.substring(8, 10)), Integer.parseInt(ora.substring(0, 2)), Integer.parseInt(ora.substring(3, 5)), 0);
        return c.getTimeInMillis();
    }

    static String giornoDi(JSONObject l) {
        String d = l.optString("DateLesson").substring(0, 10);
        return NOMI[cal(inizioMs(d, "12:00")).get(Calendar.DAY_OF_WEEK) - 1];
    }

    static String descrivi(JSONObject l) {
        String d = l.optString("DateLesson").substring(0, 10);
        return giornoDi(l) + " " + d.substring(8, 10) + "/" + d.substring(5, 7) + " " + l.optString("StartTime").substring(11, 16);
    }

    static String descriviPartenza(long t) {
        Calendar c = cal(t);
        return NOMI[c.get(Calendar.DAY_OF_WEEK) - 1] + String.format(Locale.US, " %02d:%02d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE));
    }

    // ---------- rete ----------
    static class Risposta {
        JSONObject json;
        long serverMs;
    }

    private static String leggiTutto(InputStream is) throws Exception {
        if (is == null) return "";
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[4096];
        int n;
        while ((n = is.read(b)) > 0) o.write(b, 0, n);
        is.close();
        return o.toString("UTF-8");
    }

    static Risposta http(String metodo, String percorso, JSONObject corpo, String auth, String appToken) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(BASE + percorso).openConnection();
        try {
            h.setRequestMethod(metodo);
            h.setConnectTimeout(8000);
            h.setReadTimeout(8000);
            h.setRequestProperty("Accept", "application/json");
            h.setRequestProperty("Accept-Language", "en");
            h.setRequestProperty("Content-Type", "application/json");
            h.setRequestProperty("AppToken", appToken == null ? "" : appToken);
            h.setRequestProperty("IYESUrl", IYES);
            if (auth != null) h.setRequestProperty("AuthToken", auth);
            if (corpo != null) {
                h.setDoOutput(true);
                h.getOutputStream().write(corpo.toString().getBytes("UTF-8"));
                h.getOutputStream().close();
            }
            int code = h.getResponseCode();
            String txt = leggiTutto(code >= 400 ? h.getErrorStream() : h.getInputStream());
            Risposta r = new Risposta();
            r.serverMs = h.getHeaderFieldDate("Date", 0L);
            try {
                r.json = new JSONObject(txt);
            } catch (Exception e) {
                throw new Exception("Risposta non valida dal server (HTTP " + code + ")");
            }
            return r;
        } finally {
            h.disconnect();
        }
    }

    static String login(JSONObject cfg) throws Exception {
        String q = "/security/authenticate?login=" + URLEncoder.encode(cfg.optString("username"), "UTF-8")
                + "&password=" + URLEncoder.encode(cfg.optString("password"), "UTF-8") + "&companyid=" + COMPANY;
        Risposta r = http("GET", q, null, null, cfg.optString("appToken"));
        if (!r.json.optBoolean("Successful") || r.json.isNull("Item")) {
            throw new Exception("Login fallito: " + r.json.optString("Comment", r.json.optString("ErrorMessage", "controlla account e password")));
        }
        if (r.serverMs > 0) {
            long s = r.serverMs - System.currentTimeMillis();
            skew = Math.abs(s) > 2000 ? s + 500 : 0;
        }
        return r.json.getString("Item");
    }

    static JSONArray elenco(String token, String appToken, String da, String a) throws Exception {
        JSONObject b = new JSONObject();
        b.put("CompanyID", COMPANY);
        b.put("StartDate", da + "T00:00:00");
        b.put("EndDate", a + "T23:30:00");
        b.put("TimeStart", da + "T06:00:00");
        b.put("TimeEnd", da + "T23:30:00");
        b.put("Types", new JSONArray());
        JSONArray it = http("POST", "/webbooking/listwithmine", b, token, appToken).json.optJSONArray("Items");
        return it == null ? new JSONArray() : it;
    }

    static JSONObject corpoPrenotazione(JSONObject l) throws Exception {
        String g = l.optString("DateLesson").substring(0, 10);
        JSONObject b = new JSONObject();
        b.put("BookNr", 1);
        b.put("BookingID", l.optInt("IDServizio"));
        b.put("IDDurata", l.isNull("IDDurata") ? 0 : l.optInt("IDDurata", 0));
        b.put("EndTime", g + "T" + l.optString("EndTime").substring(11));
        b.put("IDLesson", l.opt("IDLesson"));
        b.put("Note", "");
        b.put("StartTime", g + "T" + l.optString("StartTime").substring(11));
        b.put("Type", l.isNull("Type") ? 0 : l.optInt("Type", 0));
        return b;
    }

    // ---------- scelta delle lezioni ----------
    static class Prep {
        String token;
        JSONArray items;
        List<JSONObject> lezioni;
        List<String> mancanti;
        List<JSONObject> righeMancanti = new ArrayList<JSONObject>();
    }

    /** Stesso corso se coincide il codice (IDServizio) OPPURE il nome: cosi' un cambio di codice non blocca la prenotazione. */
    static boolean stessoCorso(JSONObject x, int corso, String nome) {
        if (x.optInt("IDServizio") == corso) return true;
        String d = x.optString("ServiceDescription", "").trim();
        return !nome.isEmpty() && d.equalsIgnoreCase(nome);
    }

    /**
     * Per ogni prenotazione impostata cerca la lezione corrispondente (corso, giorno e ora di inizio).
     * Se tutte e' false considera solo le prenotazioni che partono proprio all'istante t.
     */
    static Prep scegli(JSONArray items, long t, JSONArray pren, boolean tutte) {
        Prep p = new Prep();
        p.items = items;
        p.lezioni = new ArrayList<JSONObject>();
        p.mancanti = new ArrayList<String>();
        if (pren == null) return p;
        for (int k = 0; k < pren.length(); k++) {
            JSONObject r = pren.optJSONObject(k);
            if (r == null) continue;
            if (!tutte && Pianifica.triggerRiga(r, t - 1000L) != t) continue;
            int corso = r.optInt("corso", 0);
            if (corso == 0) corso = 57;
            final String nome = r.optString("nome", "").trim();
            int g = Pianifica.indiceGiorno(r.optString("day"));
            String ora = r.optString("startTime");
            JSONObject best = null;
            long bestMs = Long.MAX_VALUE;
            boolean presente = false;
            for (int i = 0; i < items.length(); i++) {
                JSONObject x = items.optJSONObject(i);
                if (x == null || !stessoCorso(x, corso, nome)) continue;
                try {
                    String data = x.optString("DateLesson").substring(0, 10);
                    String oraX = x.optString("StartTime").substring(11, 16);
                    long ini = inizioMs(data, oraX);
                    if (ini <= t || !ora.equals(oraX) || cal(ini).get(Calendar.DAY_OF_WEEK) - 1 != g) continue;
                    if (x.optBoolean("IsUserPresent")) {
                        presente = true;
                        continue;
                    }
                    if (ini < bestMs) {
                        best = x;
                        bestMs = ini;
                    }
                } catch (Exception e) { /* lezione con dati incompleti: la salto */ }
            }
            if (best != null) {
                if (!p.lezioni.contains(best)) p.lezioni.add(best);
            } else if (!presente) {
                p.mancanti.add(r.optString("nome", "corso " + corso) + " " + r.optString("day") + " " + ora);
                p.righeMancanti.add(r);
            }
        }
        return p;
    }

    static Prep leggi(JSONObject cfg, long t, boolean tutte) throws Exception {
        String appToken = cfg.optString("appToken");
        String token = login(cfg);
        Calendar fine = cal(t);
        fine.add(Calendar.DAY_OF_MONTH, FINESTRA);
        JSONArray items = elenco(token, appToken, ymd(cal(t)), ymd(fine));
        Prep p = scegli(items, t, cfg.optJSONArray("prenotazioni"), tutte);
        p.token = token;
        return p;
    }

    static String elencoTesto(List<JSONObject> l) {
        StringBuilder s = new StringBuilder();
        for (JSONObject x : l) {
            if (s.length() > 0) s.append(" | ");
            s.append(descrivi(x));
        }
        return s.toString();
    }

    // ---------- prova (senza prenotare) ----------
    static void prova(Context c) {
        JSONObject cfg = Memoria.cfg(c);
        if (cfg == null) {
            Memoria.reg(c, "Prova nativa: nessuna impostazione salvata. Attiva prima lo script.", true);
            return;
        }
        Memoria.reg(c, "Prova nativa (come se la partenza fosse adesso): nessuna prenotazione verra' inviata.", false);
        try {
            Prep p = leggi(cfg, System.currentTimeMillis(), true);
            Memoria.reg(c, "Prova nativa: lezioni trovate nel periodo: " + p.items.length(), false);
            Memoria.reg(c, p.lezioni.isEmpty() ? "Prova nativa: non c'e' nulla da prenotare." : "Prova nativa: prenoterei: " + elencoTesto(p.lezioni), false);
            Memoria.reg(c, "Prova nativa riuscita", false);
        } catch (Exception e) {
            Memoria.reg(c, "Prova nativa fallita: " + e.getMessage(), true);
        }
    }

    // ---------- prenotazione vera ----------
    static boolean tentativi(Context c, String token, String appToken, JSONObject l, long t) {
        long scadenza = t + 60000L; // 20 tentativi veloci, poi uno ogni 2 s fino a 1 minuto dopo la partenza
        String motivo = "Prenotazione non riuscita";
        for (int i = 1; i <= TENTATIVI || adesso() < scadenza; i++) {
            try {
                JSONObject j = http("POST", "/webbooking/book", corpoPrenotazione(l), token, appToken).json;
                boolean ok = j.optBoolean("Successful");
                Memoria.reg(c, descrivi(l) + " - tentativo " + i + ": " + (ok ? "OK" : j.optString("Comment", "no")), !ok);
                if (ok) return true;
                String cm = j.optString("Comment", "");
                motivo = cm.length() > 0 ? cm : "Prenotazione rifiutata dal server";
            } catch (Exception e) {
                Memoria.reg(c, descrivi(l) + " - tentativo " + i + ": errore di rete", true);
                motivo = "Errore di rete (WellTeam non raggiungibile)";
            }
            dormi(i < TENTATIVI ? PAUSA : 2000L);
        }
        try {
            l.put("_motivo", motivo);
        } catch (Exception e) { /* ignoro */ }
        return false;
    }

    // ---------- registro degli esiti (LOG e home) ----------
    static void esitoLezione(Context c, JSONObject l, boolean ok, String motivo) {
        try {
            String d = l.optString("DateLesson").substring(0, 10);
            Memoria.esito(c, System.currentTimeMillis(), l.optString("ServiceDescription"), giornoDi(l),
                    d.substring(8, 10) + "/" + d.substring(5, 7), l.optString("StartTime").substring(11, 16), ok, motivo);
        } catch (Exception e) { /* dati incompleti */ }
    }

    static void esitoRiga(Context c, JSONObject r, boolean ok, String motivo) {
        Memoria.esito(c, System.currentTimeMillis(), r.optString("nome"), r.optString("day"), "", r.optString("startTime"), ok, motivo);
    }

    static void esitiPartenza(Context c, JSONObject cfg, long t, boolean ok, String motivo) {
        JSONArray pren = cfg == null ? null : cfg.optJSONArray("prenotazioni");
        if (pren == null) return;
        for (int k = 0; k < pren.length(); k++) {
            JSONObject r = pren.optJSONObject(k);
            if (r != null && Pianifica.triggerRiga(r, t - 1000L) == t) esitoRiga(c, r, ok, motivo);
        }
    }

    static final long[] RIPROVE = {10 * 60000L, 20 * 60000L}; // nuovi giri 10 e 20 minuti dopo la partenza

    /** Giro principale + eventuali nuovi giri se la prenotazione non riesce. */
    static void run(final Context c, final long t) {
        JSONObject cfg0 = Memoria.cfg(c);
        if (cfg0 != null) {
            String stop = Licenza.blocco(Licenza.controlla(c, cfg0.optString("licenzaUrl"), cfg0.optString("attivazione"), cfg0.optString("versione")));
            if (stop != null) {
                Memoria.reg(c, stop, true);
                esitiPartenza(c, cfg0, t, false, stop);
                Notifiche.esito(c, "Prenotazione corso", stop);
                return;
            }
        }
        if (!giro(c, t, t, RIPROVE.length == 0)) return;
        for (int k = 0; k < RIPROVE.length; k++) {
            long inizio = t + RIPROVE[k];
            boolean ultimo = k == RIPROVE.length - 1;
            Memoria.reg(c, "Riprovo alle " + String.format(Locale.ITALY, "%tH:%<tM", inizio), false);
            while (adesso() < inizio - 60000L) dormi(Math.min(5000L, inizio - 60000L - adesso()));
            if (!giro(c, t, inizio, ultimo)) return;
        }
    }

    /** Un giro completo. "t" identifica le prenotazioni, "inizio" e' l'orario in cui far partire i tentativi.
     *  Restituisce true se conviene riprovare piu' tardi. */
    static boolean giro(final Context c, final long t, final long inizio, final boolean ultimo) {
        JSONObject cfg = Memoria.cfg(c);
        if (cfg == null) {
            Memoria.reg(c, "Nessuna impostazione salvata.", true);
            return false;
        }
        final String appToken = cfg.optString("appToken");
        if (inizio == t) Memoria.reg(c, "Avvio per la partenza di " + descriviPartenza(t), false);

        // 1) preparazione: login + elenco lezioni (se WellTeam non risponde, riprova fino a 2 minuti dopo la partenza)
        Prep p = null;
        boolean allarmato = false;
        while (p == null && adesso() < inizio + 120000L) {
            try {
                p = leggi(cfg, t, false);
            } catch (Exception e) {
                Memoria.reg(c, String.valueOf(e.getMessage()), true);
                if (inizio == t && adesso() >= inizio - 3000L && !allarmato) {
                    allarmato = true;
                    Notifiche.allarme(c, "WellTeam non risponde: " + e.getMessage());
                    Notifiche.esito(c, "Prenotazione corso", "WellTeam non risponde: prenotazione non ancora effettuata");
                }
                dormi(adesso() < inizio - 3000L ? 8000L : 5000L);
            }
        }
        if (p == null) {
            Memoria.reg(c, "Prenotazione NON riuscita: WellTeam non raggiungibile.", true);
            esitiPartenza(c, cfg, t, false, ultimo ? "WellTeam non raggiungibile" : "WellTeam non raggiungibile. Riprovo tra 10 minuti");
            if (!ultimo) {
                Notifiche.esito(c, "Prenotazione corso", "WellTeam non raggiungibile: riprovo piu' tardi");
                return true;
            }
            Notifiche.allarme(c, "Prenotazione NON riuscita: WellTeam non raggiungibile");
            Notifiche.suona(c, 25000);
            return false;
        }
        for (String m : p.mancanti) Memoria.reg(c, "Lezione non trovata: " + m, true);
        if (inizio == t) for (JSONObject r : p.righeMancanti) esitoRiga(c, r, false, "Lezione non trovata in WellTeam (controlla giorno e ora del corso)");
        if (p.lezioni.isEmpty()) {
            Memoria.reg(c, "Niente da prenotare (gia' prenotato o lezione non trovata).", false);
            return false;
        }
        Memoria.reg(c, "Da prenotare: " + elencoTesto(p.lezioni), false);

        // 2) attesa precisa fino alla partenza
        while (adesso() < inizio) {
            long r = inizio - adesso();
            if (r > 1000) dormi(Math.min(r - 500, 1000));
            else if (r > 30) dormi(r - 25);
            else dormi(1);
        }

        // 3) una prenotazione in parallelo per ogni lezione
        final int n = p.lezioni.size();
        final boolean[] esiti = new boolean[n];
        Thread[] th = new Thread[n];
        final String token = p.token;
        for (int i = 0; i < n; i++) {
            final int k = i;
            final JSONObject l = p.lezioni.get(i);
            th[i] = new Thread(new Runnable() {
                @Override
                public void run() {
                    esiti[k] = tentativi(c, token, appToken, l, inizio);
                }
            });
            th[i].start();
        }
        for (Thread x : th) {
            try {
                x.join();
            } catch (InterruptedException e) { /* continuo */ }
        }

        // 4) esito
        boolean qualcuna = false;
        boolean riprova = false;
        List<JSONObject> falliti = new ArrayList<JSONObject>();
        for (int i = 0; i < n; i++) {
            JSONObject l = p.lezioni.get(i);
            if (esiti[i]) {
                qualcuna = true;
                esitoLezione(c, l, true, "");
                Notifiche.esito(c, "Prenotazione corso", "Prenotazione corso " + l.optString("ServiceDescription") + " per " + giornoDi(l) + " effettuata");
            } else {
                falliti.add(l);
            }
        }
        if (!falliti.isEmpty()) {
            JSONArray items = new JSONArray();
            try {
                Calendar fine = cal(t);
                fine.add(Calendar.DAY_OF_MONTH, FINESTRA);
                items = elenco(token, appToken, ymd(cal(t)), ymd(fine));
            } catch (Exception e) { /* controllo finale non riuscito */ }
            boolean suona = false;
            for (JSONObject l : falliti) {
                boolean presente = false;
                for (int i = 0; i < items.length(); i++) {
                    JSONObject x = items.optJSONObject(i);
                    if (x != null && String.valueOf(x.opt("IDLesson")).equals(String.valueOf(l.opt("IDLesson"))) && x.optBoolean("IsUserPresent")) {
                        presente = true;
                        break;
                    }
                }
                if (presente) {
                    qualcuna = true;
                    esitoLezione(c, l, true, "Confermata dall'elenco di WellTeam");
                    Memoria.reg(c, descrivi(l) + ": PRENOTATO (confermato dall'elenco)", false);
                    Notifiche.esito(c, "Prenotazione corso", "Prenotazione corso " + l.optString("ServiceDescription") + " per " + giornoDi(l) + " effettuata");
                } else if (!ultimo) {
                    riprova = true;
                    esitoLezione(c, l, false, l.optString("_motivo", "Prenotazione non riuscita") + ". Riprovo tra 10 minuti");
                    Memoria.reg(c, "Prenotazione NON riuscita: " + descrivi(l) + " - riprovero' piu' tardi", true);
                    Notifiche.esito(c, "Prenotazione corso", "Prenotazione " + l.optString("ServiceDescription") + " per " + giornoDi(l) + " non riuscita: riprovo tra 10 minuti");
                } else {
                    suona = true;
                    esitoLezione(c, l, false, l.optString("_motivo", "Prenotazione non riuscita"));
                    Memoria.reg(c, "Prenotazione NON riuscita: " + descrivi(l), true);
                    Notifiche.allarme(c, "Prenotazione NON riuscita: " + descrivi(l));
                    Notifiche.esito(c, "Prenotazione corso", "Tentativi di prenotazione " + l.optString("ServiceDescription") + " per " + giornoDi(l) + " FALLITA!!");
                }
            }
            if (suona) Notifiche.suona(c, 25000);
        }
        if (qualcuna) Memoria.reg(c, "PRENOTATO", false);
        return riprova;
    }
}
