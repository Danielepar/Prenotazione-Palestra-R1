package __PKG__;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Dopo un riavvio (o un aggiornamento dell'app) rimette la sveglia per la prossima partenza. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        Pianifica.prossima(c);
    }
}
