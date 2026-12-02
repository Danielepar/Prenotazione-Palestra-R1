package __PKG__;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;

import androidx.core.content.ContextCompat;

/** Scatta con la sveglia esatta e avvia il servizio di prenotazione (anche con l'app chiusa). */
public class WakeReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        try {
            PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
            PowerManager.WakeLock w = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "prenota:sveglia");
            w.acquire(30000L);
        } catch (Exception e) { }
        Intent s = new Intent(c, PrenotaService.class);
        s.putExtra("t", intent.getLongExtra("t", 0L));
        try {
            ContextCompat.startForegroundService(c, s);
        } catch (Exception e) {
            Memoria.reg(c, "Servizio non avviato: " + e.getMessage(), true);
            Notifiche.allarme(c, "Prenotazione non avviata: apri l'app Prenota Rowing");
        }
    }
}
