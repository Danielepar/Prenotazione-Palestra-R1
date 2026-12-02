package __PKG__;

import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;

import androidx.core.app.NotificationManagerCompat;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

@CapacitorPlugin(name = "KeepAlive")
public class KeepAlivePlugin extends Plugin {

    /** Salva le impostazioni sul telefono e imposta la sveglia per la prossima partenza. */
    @PluginMethod
    public void imposta(PluginCall call) {
        Context c = getContext();
        JSObject cfg = call.getObject("cfg");
        boolean attivo = Boolean.TRUE.equals(call.getBoolean("attivo", false));
        Memoria.salva(c, cfg != null ? cfg.toString() : "{}", attivo);
        long t = Pianifica.prossima(c);
        JSObject r = new JSObject();
        r.put("prossimo", t);
        r.put("esatta", Pianifica.esatta(c));
        call.resolve(r);
    }

    /** Prova senza prenotare, eseguita dal codice nativo. */
    @PluginMethod
    public void prova(PluginCall call) {
        final Context c = getContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                Motore.prova(c);
            }
        }).start();
        call.resolve();
    }

    /** Seriale del telefono (non modificabile). */
    @PluginMethod
    public void identita(PluginCall call) {
        JSObject r = new JSObject();
        r.put("seriale", Licenza.seriale(getContext()));
        call.resolve(r);
    }

    /** Controlla la licenza sul foglio del proprietario (o usa l'ultima risposta se offline). */
    @PluginMethod
    public void licenza(final PluginCall call) {
        final Context c = getContext();
        final String url = call.getString("url", "");
        final String att = call.getString("attivazione", "");
        final String ver = call.getString("versione", "");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    org.json.JSONObject r = Licenza.controlla(c, url, att, ver);
                    String blocco = Licenza.blocco(r);
                    JSObject o = new JSObject();
                    o.put("stato", r.optString("stato"));
                    o.put("ok", blocco == null);
                    o.put("msg", blocco == null ? "" : blocco);
                    o.put("scadenza", r.optString("scadenza"));
                    o.put("scadenzaMs", r.optLong("scadenzaMs", 0L));
                    o.put("online", r.optBoolean("online"));
                    o.put("nonConfigurata", r.optBoolean("nonConfigurata"));
                    call.resolve(o);
                } catch (Exception e) {
                    call.reject("Controllo licenza non riuscito: " + e.getMessage());
                }
            }
        }).start();
    }

    @PluginMethod
    public void esiti(PluginCall call) {
        JSObject r = new JSObject();
        r.put("esiti", Memoria.esiti(getContext()));
        call.resolve(r);
    }

    @PluginMethod
    public void registro(PluginCall call) {
        JSObject r = new JSObject();
        r.put("righe", Memoria.righe(getContext()));
        call.resolve(r);
    }

    @PluginMethod
    public void stato(PluginCall call) {
        Context c = getContext();
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        JSObject r = new JSObject();
        r.put("batteria", pm.isIgnoringBatteryOptimizations(c.getPackageName()));
        r.put("esatta", Pianifica.esatta(c));
        r.put("notifiche", NotificationManagerCompat.from(c).areNotificationsEnabled());
        r.put("schermoIntero", true);
        call.resolve(r);
    }

    @PluginMethod
    public void impostazioni(PluginCall call) {
        Context c = getContext();
        String tipo = call.getString("tipo", "app");
        Uri pkg = Uri.parse("package:" + c.getPackageName());
        Intent i;
        if ("batteria".equals(tipo)) {
            i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg);
        } else if ("sveglie".equals(tipo) && Build.VERSION.SDK_INT >= 31) {
            i = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkg);
        } else {
            i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg);
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(i);
            call.resolve();
        } catch (Exception e) {
            call.reject("Impostazione non apribile: " + e.getMessage());
        }
    }
}
