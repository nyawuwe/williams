package pc.faucon.mobile;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import pc.faucon.coeur.Coeur;

/**
 * Le lien avec le cœur Go (pc.faucon.coeur.Coeur), un seul par processus. Les méthodes du cœur sont bloquantes :
 * un exécuteur unique fait les actions dans l'ordre (envoyer, réagir, transférer, media, historique, appairer, fil),
 * un fil à part attend les événements, et tout résultat revient sur le fil principal.
 * Quand aucune activité de Faucon n'est à l'écran, la réponse en direct d'un agent produit une notification.
 * Rien n'est journalisé : ni texte de message, ni code d'appairage, ni clé.
 */
final class Lien {
    interface Ecouteur {
        void evenement(JSONObject e);
    }

    interface Suite {
        void apres(JSONObject r);
    }

    private static final String CANAL = "agents";
    private static final int NOTIF_SATURATION = 0x5A7;
    private static final int NOTIF_SEUILS = 0x5A8;
    private static final int VEILLE = 1;
    private static Lien seul;

    private final Context app;
    private final Handler principal = new Handler(Looper.getMainLooper());
    private final ExecutorService actions = Executors.newSingleThreadExecutor();
    private final List<Ecouteur> ecouteurs = new ArrayList<>();
    // état lu et écrit sur le fil principal seulement
    private boolean lance, pret, appaire, connecte, rejeu, clePerdue;
    private String erreur = "";
    private int visibles;

    static synchronized Lien de(Context c) {
        if (seul == null) seul = new Lien(c.getApplicationContext());
        return seul;
    }

    private Lien(Context app) {
        this.app = app;
        NotificationChannel canal = new NotificationChannel(CANAL, "Réponses des agents",
                NotificationManager.IMPORTANCE_DEFAULT);
        canal.setDescription("Quand techlead, agy, une autre session ou la garde du poste répond et que Williams"
                + " n'est pas à l'écran.");
        canal.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
        NotificationManager nm = app.getSystemService(NotificationManager.class);
        if (nm != null) nm.createNotificationChannel(canal);
    }

    // ---------------------------------------------------------------- démarrage

    /** Une fois par processus : clé de session, cœur, mode essai, puis le fil d'événements. Fil principal. */
    void demarrer() {
        if (lance) return;
        lance = true;
        erreur = "";
        actions.execute(() -> {
            String err;
            boolean perdue = false;
            JSONObject etat = null;
            try {
                Cle cle = new Cle(app);
                String hex = cle.hex();
                perdue = cle.perdue;
                err = Coeur.demarrer(new File(app.getFilesDir(), "wa").getPath(), hex);
                if (err == null) err = "";
                if (err.isEmpty()) {
                    rejouerSiEssai();
                    etat = new JSONObject(Coeur.etat());
                }
            } catch (Exception x) {
                err = "erreur " + x.getClass().getSimpleName();   // jamais le message : il pourrait citer un chemin
            }
            final String e = err;
            final boolean p = perdue;
            final JSONObject et = etat;
            principal.post(() -> {
                erreur = e;
                clePerdue = clePerdue || p;
                pret = e.isEmpty();
                if (pret) {
                    rejeu = et != null && et.optBoolean("rejeu", false);
                    connecte = et != null && et.optBoolean("connecte", false);
                    majAppaire(et != null && et.optBoolean("appaire", false));
                    ecouterLeCoeur();
                } else {
                    lance = false;   // « Réessayer » relance tout
                }
                diffuser(evenement("pret"));
            });
        });
    }

    /**
     * Mode essai, pour l'émulateur : dans une application débogable seulement, un fichier rejouer.json déposé dans
     * le dossier externe de l'application est rejoué une fois, puis renommé. L'APK livrée n'est pas débogable.
     */
    private void rejouerSiEssai() {
        if ((app.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0) return;
        File dossier = app.getExternalFilesDir(null);
        if (dossier == null) return;
        File f = new File(dossier, "rejouer.json"), lu = new File(dossier, "rejouer.json.lu");
        if (!f.isFile()) return;
        Coeur.rejouer(f.getPath());
        //noinspection ResultOfMethodCallIgnored
        lu.delete();
        //noinspection ResultOfMethodCallIgnored
        f.renameTo(lu);
    }

    private void ecouterLeCoeur() {
        Thread t = new Thread(() -> {
            while (true) {
                String s;
                try {
                    s = Coeur.attendre(25_000);
                } catch (RuntimeException x) {
                    s = "";
                    try {
                        Thread.sleep(1000);
                    } catch (InterruptedException fin) {
                        return;
                    }
                }
                if (s == null || s.isEmpty()) continue;
                try {
                    JSONObject e = new JSONObject(s);
                    principal.post(() -> recevoir(e));
                } catch (JSONException x) {
                    // événement illisible : ignoré, sans le journaliser (il peut porter un texte de message)
                }
            }
        }, "faucon-evenements");
        t.setDaemon(true);
        t.start();
    }

    private void recevoir(JSONObject e) {
        switch (e.optString("type")) {
            case "etat":
                connecte = e.optBoolean("connecte", connecte);
                majAppaire(e.optBoolean("appaire", appaire));
                break;
            case "appaire":
                majAppaire(true);
                break;
            case "deconnecte":
                connecte = false;
                majAppaire(false);
                break;
            case "message":
                if (visibles == 0) notifier(e.optJSONObject("m"));
                break;
            default:
                break;
        }
        diffuser(e);
    }

    private void majAppaire(boolean oui) {
        if (oui && !appaire) programmerVeille();
        if (!oui && appaire) annulerVeille();
        appaire = oui;
        if (rejeu) return;
        if (oui && permanent()) Liaison.lancer(app, Liaison.CONNECTE);
        else if (oui) Liaison.arreter(app);
        else Liaison.arreterSi(app, Liaison.CONNECTE);
    }

    // ---------------------------------------------------------------- connexion permanente

    static boolean permanentReglage(Context c) {
        return c.getSharedPreferences("faucon", Context.MODE_PRIVATE).getBoolean("connexion_permanente", true);
    }

    boolean permanent() {
        return permanentReglage(app);
    }

    /** Réglage de l'onglet PC, appliqué aussitôt. */
    void permanent(boolean oui) {
        app.getSharedPreferences("faucon", Context.MODE_PRIVATE).edit().putBoolean("connexion_permanente", oui).apply();
        if (oui && appaire && !rejeu) Liaison.lancer(app, Liaison.CONNECTE);
        if (!oui) Liaison.arreterSi(app, Liaison.CONNECTE);
    }

    // ---------------------------------------------------------------- écouteurs et actions

    /**
     * demarrer() ne diffuse « pret » qu'une fois par processus (clePerdue ignoré ici) : une activité recréée alors
     * que le service de premier plan a gardé le processus vivant (notification touchée après que le système a
     * détruit l'activité mais pas le processus) s'abonne APRÈS ce tir unique et ne l'apprend jamais, ce qui laisse
     * sa vue d'attente affichée pour toujours. Un abonné qui arrive une fois la session déjà prête reçoit donc
     * aussitôt le même événement, comme s'il venait de se produire.
     */
    void ecouter(Ecouteur e) {
        if (!ecouteurs.contains(e)) ecouteurs.add(e);
        if (pret) principal.post(() -> e.evenement(evenement("pret")));
    }

    void taire(Ecouteur e) {
        ecouteurs.remove(e);
    }

    private void diffuser(JSONObject e) {
        for (Ecouteur x : new ArrayList<>(ecouteurs)) x.evenement(e);
    }

    /**
     * Fait travail() sur l'exécuteur, dans l'ordre des demandes, et rend son JSON sur le fil principal :
     * un tableau devient {"liste":[…]}, une chaîne vide {} (réussite), un texte nu {"erreur":"…"}.
     */
    void action(Callable<String> travail, Suite suite) {
        actions.execute(() -> {
            JSONObject r;
            try {
                r = lire(travail.call());
            } catch (JSONException x) {
                r = erreur("réponse illisible du cœur");   // le message d'origine citerait la réponse
            } catch (Exception x) {
                r = erreur(x.getMessage() != null ? x.getMessage() : x.getClass().getSimpleName());
            }
            final JSONObject fr = r;
            if (suite != null) principal.post(() -> suite.apres(fr));
        });
    }

    static JSONObject lire(String s) throws JSONException {
        s = s == null ? "" : s.trim();
        if (s.startsWith("[")) return new JSONObject().put("liste", new JSONArray(s));
        if (s.startsWith("{")) return new JSONObject(s);
        return s.isEmpty() ? new JSONObject() : erreur(s);
    }

    static JSONObject erreur(String detail) {
        JSONObject r = new JSONObject();
        try {
            r.put("erreur", detail);
        } catch (JSONException x) {
            // clé et valeur non nulles : n'arrive pas
        }
        return r;
    }

    /** Le texte d'erreur d'une réponse, pour l'écran. */
    static String quelleErreur(JSONObject r) {
        String e = r.optString("erreur", "").trim();
        return e.isEmpty() ? "réponse inattendue du cœur" : e;
    }

    private static JSONObject evenement(String type) {
        JSONObject e = new JSONObject();
        try {
            e.put("type", type);
        } catch (JSONException x) {
            // n'arrive pas
        }
        return e;
    }

    // ---------------------------------------------------------------- état

    boolean pret() {
        return pret;
    }

    String erreur() {
        return erreur;
    }

    boolean appaire() {
        return appaire;
    }

    boolean connecte() {
        return connecte;
    }

    boolean rejeu() {
        return rejeu;
    }

    /** Vrai une fois : la session a été effacée faute de clé, l'écran d'appairage doit le dire. */
    boolean clePerdue() {
        boolean p = clePerdue;
        clePerdue = false;
        return p;
    }

    /** Faucon est à l'écran : une notification n'apprendrait rien. */
    boolean aLEcran() {
        return visibles > 0;
    }

    /** Une activité de Faucon passe à l'écran (onStart) ou le quitte (onStop). */
    void visible(boolean oui) {
        visibles = Math.max(0, visibles + (oui ? 1 : -1));
        if (oui) {
            NotificationManager nm = app.getSystemService(NotificationManager.class);
            if (nm != null) nm.cancelAll();
        }
    }

    // ---------------------------------------------------------------- notifications et veille

    /**
     * Réponse en direct d'un agent (techlead, agy, autre session, garde du poste), jamais de Kevin ni d'un échange
     * technique : titre = l'agent, texte = un extrait ; écran verrouillé : « Nouveau message de techlead ».
     */
    private void notifier(JSONObject j) {
        if (j == null || Agents.technique(j)) return;
        Agents.Msg m = Agents.seul(j);
        if (m.humain() || m.technique) return;   // technique : aussi une réponse réduite à sa ligne d'émotion (3.0.9)
        if (Build.VERSION.SDK_INT >= 33
                && app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        NotificationManager nm = app.getSystemService(NotificationManager.class);
        if (nm == null) return;
        Intent ouvrir = new Intent(app, Principal.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent toucher = PendingIntent.getActivity(app, 0, ouvrir,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        String texte = Agents.resume(m);
        Notification publique = new Notification.Builder(app, CANAL)
                .setSmallIcon(R.drawable.ic_notif)
                .setColor(Jetons.BOULE)
                .setContentTitle("Williams")
                .setContentText("Nouveau message de " + m.nom)
                .build();
        Notification n = new Notification.Builder(app, CANAL)
                .setSmallIcon(R.drawable.ic_notif)
                .setColor(Jetons.BOULE)
                .setContentTitle(m.nom)
                .setContentText(Agents.extrait(texte, 120))
                .setStyle(new Notification.BigTextStyle().bigText(Agents.extrait(texte, 600)))
                .setWhen(m.ts > 0 ? m.ts : System.currentTimeMillis())
                .setShowWhen(true)
                .setCategory(Notification.CATEGORY_MESSAGE)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setPublicVersion(publique)
                .setContentIntent(toucher)
                .setAutoCancel(true)
                .build();
        nm.notify(m.auteur.hashCode(), n);
    }

    /**
     * Saturation prévue par Faucon PC (passerelle, /saturation), avec les mots de son alerte Windows, sur le canal déjà
     * déclaré. Rien si Faucon est à l'écran ou sans la permission de notifier ; vrai si la notification est partie.
     */
    boolean notifierSaturation(JSONObject s) {
        if (s == null) return false;
        Double dans = StatutPc.num(s, "dans_s"), hausse = StatutPc.num(s, "hausse"), fenetre = StatutPc.num(s, "fenetre_s");
        long minutes = Math.max(1, Math.round((dans != null ? dans : 60) / 60));
        String quoi = "reservee".equals(s.optString("cible")) ? "la mémoire réservée atteindra sa limite"
                : "la RAM sera pleine";
        String coupable = StatutPc.txt(s.opt("coupable"), 80);
        String qui = !coupable.isEmpty() && hausse != null && fenetre != null
                ? " " + coupable + " a pris " + PcTexte.go(hausse) + " en " + Math.round(fenetre / 60) + PcTexte.NB + "min." : "";
        return notifierPc(NOTIF_SATURATION, "Saturation du PC dans ~" + minutes + PcTexte.NB + "min",
                "Au rythme actuel, " + quoi + "." + qui);
    }

    /**
     * Mesures du PC au-dessus des seuils réglés dans Williams (passerelle 3.0.10, /saturation) : processeur, mémoire,
     * disque le plus plein. Mêmes conditions que la saturation ; vrai si la notification est partie.
     */
    boolean notifierSeuils(List<JSONObject> depasse) {
        if (depasse.isEmpty()) return false;
        StringBuilder texte = new StringBuilder();
        for (JSONObject x : depasse) {
            String m = x.optString("mesure");
            String nom = "processeur".equals(m) ? "Processeur" : "memoire".equals(m) ? "Mémoire"
                    : "Disque" + (StatutPc.txt(x.opt("lecteur"), 4).isEmpty() ? "" : " " + StatutPc.txt(x.opt("lecteur"), 4));
            if (texte.length() > 0) texte.append(' ');
            texte.append(nom).append(" à ").append(Math.round(x.optDouble("valeur"))).append(PcTexte.NB).append("% (seuil ")
                    .append(x.optInt("seuil")).append(PcTexte.NB).append("%).");
        }
        return notifierPc(NOTIF_SEUILS, depasse.size() > 1 ? "Le PC dépasse ses seuils" : "Le PC dépasse un seuil", texte.toString());
    }

    /** Une alerte du PC sur le canal déjà déclaré. Rien si Williams est à l'écran ou sans la permission de notifier. */
    private boolean notifierPc(int id, String titre, String texte) {
        if (visibles > 0) return false;
        if (Build.VERSION.SDK_INT >= 33
                && app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        NotificationManager nm = app.getSystemService(NotificationManager.class);
        if (nm == null) return false;
        Intent ouvrir = new Intent(app, Principal.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent toucher = PendingIntent.getActivity(app, 2, ouvrir,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification publique = new Notification.Builder(app, CANAL)
                .setSmallIcon(R.drawable.ic_notif)
                .setColor(Jetons.BOULE)
                .setContentTitle("Williams")
                .setContentText("Alerte du PC")
                .build();
        Notification n = new Notification.Builder(app, CANAL)
                .setSmallIcon(R.drawable.ic_notif)
                .setColor(Jetons.BOULE)
                .setContentTitle(titre)
                .setContentText(texte)
                .setStyle(new Notification.BigTextStyle().bigText(texte))
                .setShowWhen(true)
                .setCategory(Notification.CATEGORY_STATUS)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setPublicVersion(publique)
                .setContentIntent(toucher)
                .setAutoCancel(true)
                .build();
        nm.notify(id, n);
        return true;
    }

    /**
     * Relève toutes les 15 minutes dès que l'appareil est appairé. Sans contrainte de réseau (elle exigerait
     * ACCESS_NETWORK_STATE) ; non persistée au redémarrage (elle exigerait RECEIVE_BOOT_COMPLETED).
     */
    private void programmerVeille() {
        JobScheduler js = app.getSystemService(JobScheduler.class);
        if (js == null || js.getPendingJob(VEILLE) != null) return;
        js.schedule(new JobInfo.Builder(VEILLE, new ComponentName(app, Veille.class))
                .setPeriodic(15 * 60_000L)
                .setPersisted(false)
                .build());
    }

    private void annulerVeille() {
        JobScheduler js = app.getSystemService(JobScheduler.class);
        if (js != null) js.cancel(VEILLE);
    }
}
