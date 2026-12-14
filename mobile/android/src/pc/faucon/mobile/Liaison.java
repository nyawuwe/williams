package pc.faucon.mobile;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

/**
 * Service de premier plan qui garde la connexion à WhatsApp quand Faucon n'est pas à l'écran. Sans lui, Android
 * gèle l'application dès qu'on passe dans WhatsApp pour saisir le code : la connexion qui porte le code meurt, et
 * l'appairage échoue. Deux modes : « appairage » (le temps de saisir le code) et « connecte » (réglable dans
 * l'onglet PC, activé par défaut) pour recevoir les réponses des agents en direct. Le cœur Go tourne déjà dans le
 * processus ; le service garde seulement la veille de saturation de la liaison directe (LiaisonDirecte.veille).
 */
public final class Liaison extends Service {
    static final String APPAIRAGE = "appairage", CONNECTE = "connecte";
    private static final String CANAL_CODE = "liaison_code", CANAL = "liaison";
    private static final int NOTIF = 2;
    /** android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING (Android 14) */
    private static final int TYPE = 512;

    private static Liaison active;
    private static String mode;
    private String montre;

    /** Fil principal. Depuis l'arrière-plan, Android peut refuser le démarrage : on le laisse dire non. */
    static void lancer(Context c, String m) {
        mode = m;
        if (active != null) {
            active.montrer();
            return;
        }
        try {
            c.startForegroundService(new Intent(c, Liaison.class));
        } catch (RuntimeException refus) {
            mode = null;
        }
    }

    static void arreter(Context c) {
        mode = null;
        if (active != null) active.stopSelf();
    }

    /** N'arrête que le mode donné : la connexion permanente ne coupe pas un appairage en cours. */
    static void arreterSi(Context c, String m) {
        if (m.equals(mode)) arreter(c);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        active = this;
        LiaisonDirecte.de(this).veille(true);
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) {
            NotificationChannel code = new NotificationChannel(CANAL_CODE, "Appairage en cours",
                    NotificationManager.IMPORTANCE_LOW);
            code.setDescription("Pendant que tu saisis le code dans WhatsApp, Williams garde la connexion.");
            NotificationChannel lie = new NotificationChannel(CANAL, "Connexion permanente",
                    NotificationManager.IMPORTANCE_MIN);
            lie.setDescription("Williams reste connecté pour te notifier quand un agent répond.");
            nm.createNotificationChannel(code);
            nm.createNotificationChannel(lie);
        }
    }

    @Override
    public int onStartCommand(Intent intention, int drapeaux, int id) {
        if (mode == null) {
            // relancé par le système après un arrêt : seule la connexion permanente revient, si Kevin la garde
            if (Lien.permanentReglage(this)) {
                mode = CONNECTE;
                Lien.de(this).demarrer();
            } else {
                // startForegroundService exige startForeground, même pour s'arrêter aussitôt
                mode = CONNECTE;
                montrer();
                mode = null;
                stopSelf();
                return START_NOT_STICKY;
            }
        }
        montrer();
        return START_STICKY;
    }

    private void montrer() {
        if (mode == null || mode.equals(montre)) return;
        boolean code = APPAIRAGE.equals(mode);
        Intent ouvrir = new Intent(this, Principal.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent toucher = PendingIntent.getActivity(this, 1, ouvrir,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(this, code ? CANAL_CODE : CANAL)
                .setSmallIcon(R.drawable.ic_notif)
                .setColor(Jetons.BOULE)
                .setContentTitle(code ? "Williams attend ton code" : "Williams reste connecté")
                .setContentText(code ? "Saisis le code dans WhatsApp : la connexion reste ouverte."
                        : "Pour te notifier quand un agent répond. Réglable dans l'onglet PC.")
                .setOngoing(true)
                .setShowWhen(false)
                .setContentIntent(toucher)
                .build();
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(NOTIF, n, TYPE);
            else startForeground(NOTIF, n);
            montre = mode;
        } catch (RuntimeException refus) {
            stopSelf();
        }
    }

    @Override
    public void onDestroy() {
        LiaisonDirecte.de(this).veille(false);
        active = null;
        montre = null;
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }
}
