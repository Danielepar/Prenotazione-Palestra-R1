package __PKG__;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import androidx.core.app.NotificationCompat;

import org.json.JSONObject;

import java.util.concurrent.atomic.AtomicBoolean;

/** Servizio in primo piano avviato dalla sveglia: esegue la prenotazione anche con l'app chiusa. */
public class PrenotaService extends Service {
    static final AtomicBoolean IN_CORSO = new AtomicBoolean(false);

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        final Context c = getApplicationContext();
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel("rowing_attesa", "Prenotazione in corso", NotificationManager.IMPORTANCE_LOW));
        }
        Intent apri = getPackageManager().getLaunchIntentForPackage(getPackageName());
        PendingIntent pi = PendingIntent.getActivity(this, 0, apri, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new NotificationCompat.Builder(this, "rowing_attesa")
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("Prenotazione in corso")
                .setContentText("Sto prenotando il corso...")
                .setOngoing(true)
                .setContentIntent(pi)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(7001, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(7001, n);
        }

        if (!IN_CORSO.compareAndSet(false, true)) return START_NOT_STICKY;

        final long tExtra = intent != null ? intent.getLongExtra("t", 0L) : 0L;
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        final PowerManager.WakeLock w = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "prenota:servizio");
        w.acquire(40L * 60 * 1000);

        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    long t = tExtra;
                    if (t <= 0) {
                        JSONObject cfg = Memoria.cfg(c);
                        t = cfg == null ? -1 : Pianifica.prossimoTrigger(cfg, System.currentTimeMillis());
                    }
                    if (t > 0) Motore.run(c, t);
                } catch (Throwable e) {
                    Memoria.reg(c, "Errore nel servizio: " + e, true);
                    Notifiche.allarme(c, "Errore nella prenotazione: " + e.getMessage());
                } finally {
                    try {
                        if (w.isHeld()) w.release();
                    } catch (Exception e) { }
                    IN_CORSO.set(false);
                    Pianifica.prossima(c);
                    stopForeground(STOP_FOREGROUND_REMOVE);
                    stopSelf();
                }
            }
        }).start();
        return START_NOT_STICKY;
    }
}
