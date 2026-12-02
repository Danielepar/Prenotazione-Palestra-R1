package __PKG__;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;

import androidx.core.app.NotificationCompat;

/** Notifiche di esito e allarme, inviate direttamente dal codice nativo. */
final class Notifiche {
    private Notifiche() { }

    private static NotificationManager nm(Context c) {
        return (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
    }

    private static void canali(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = nm(c);
        nm.createNotificationChannel(new NotificationChannel("rowing_esito", "Esito prenotazioni", NotificationManager.IMPORTANCE_HIGH));
        NotificationChannel a = new NotificationChannel("rowing_allarme", "Allarme prenotazione", NotificationManager.IMPORTANCE_HIGH);
        AudioAttributes aa = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
        a.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), aa);
        a.enableVibration(true);
        a.setVibrationPattern(new long[]{0, 500, 300, 500, 300, 500});
        nm.createNotificationChannel(a);
    }

    private static PendingIntent apri(Context c) {
        Intent i = c.getPackageManager().getLaunchIntentForPackage(c.getPackageName());
        return PendingIntent.getActivity(c, 3, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void esito(Context c, String titolo, String testo) {
        try {
            canali(c);
            Notification n = new NotificationCompat.Builder(c, "rowing_esito")
                    .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                    .setContentTitle(titolo)
                    .setContentText(testo)
                    .setStyle(new NotificationCompat.BigTextStyle().bigText(testo))
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setAutoCancel(true)
                    .setContentIntent(apri(c))
                    .build();
            nm(c).notify((int) (System.currentTimeMillis() % 1000000) + 10, n);
        } catch (Exception e) { }
    }

    static void allarme(Context c, String testo) {
        try {
            canali(c);
            Notification n = new NotificationCompat.Builder(c, "rowing_allarme")
                    .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                    .setContentTitle("ATTENZIONE prenotazione")
                    .setContentText(testo)
                    .setStyle(new NotificationCompat.BigTextStyle().bigText(testo))
                    .setPriority(NotificationCompat.PRIORITY_MAX)
                    .setCategory(NotificationCompat.CATEGORY_ALARM)
                    .setAutoCancel(true)
                    .setContentIntent(apri(c))
                    .build();
            nm(c).notify((int) (System.currentTimeMillis() % 1000000) + 10, n);
        } catch (Exception e) { }
    }

    /** Suona la suoneria della sveglia per qualche secondo (blocca il thread chiamante). */
    @SuppressWarnings("deprecation")
    static void suona(Context c, long ms) {
        try {
            Uri u = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            Ringtone r = RingtoneManager.getRingtone(c, u);
            if (r == null) return;
            r.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
            if (Build.VERSION.SDK_INT >= 28) r.setLooping(true);
            r.play();
            Thread.sleep(ms);
            r.stop();
        } catch (Exception e) { }
    }
}
