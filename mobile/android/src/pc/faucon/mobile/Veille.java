package pc.faucon.mobile;

import android.app.job.JobParameters;
import android.app.job.JobService;
import android.os.Handler;
import android.os.Looper;

/**
 * La relève, toutes les 15 minutes quand l'appareil est appairé : démarre le lien s'il ne tourne pas (les messages
 * en attente arrivent alors, et les réponses des agents notifient), garde la connexion 25 secondes, puis rend la main.
 */
public final class Veille extends JobService {
    private final Handler minuterie = new Handler(Looper.getMainLooper());

    @Override
    public boolean onStartJob(JobParameters p) {
        Lien.de(this).demarrer();
        minuterie.postDelayed(() -> jobFinished(p, false), 25_000);
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters p) {
        minuterie.removeCallbacksAndMessages(null);
        return false;
    }
}
