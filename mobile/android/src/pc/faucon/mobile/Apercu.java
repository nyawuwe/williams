package pc.faucon.mobile;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Cache privé d'aperçu pour l'ouverture instantanée : les derniers messages du fil, le dernier relevé du PC,
 * les coches d'envoi et les messages locaux en échec, gardés dans le dossier exclu des sauvegardes
 * (getNoBackupFilesDir), ainsi que le témoin d'appairage connu. Aucun contenu de fichier ni exception n'est journalisé.
 */
final class Apercu {
    interface SuiteFil {
        void pret(JSONArray liste);
    }

    interface SuitePc {
        void pret(JSONObject etat);
    }

    interface SuiteCoches {
        void pret(Set<String> coches);
    }

    private static final String PREFS = "faucon";
    private static final String CLE_APPAIRE = "etat_connu_appaire";
    private static final String FICHIER_FIL = "apercu_fil.json";
    private static final String FICHIER_PC = "apercu_pc.json";
    private static final String FICHIER_COCHES = "apercu_coches.json";
    private static final String FICHIER_ECHECS = "apercu_echecs.json";
    private static final String DOSSIER_ENVOI = "envoi";
    private static final int MAX_OCTETS = 16 << 20;
    private static final int MAX_COCHES = 500;

    private static final Handler PRINCIPAL = new Handler(Looper.getMainLooper());
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "faucon-apercu");
        t.setDaemon(true);
        return t;
    });

    private Apercu() {
    }

    static boolean estAppaireConnu(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(CLE_APPAIRE, false);
    }

    static void definirAppaireConnu(Context c, boolean connu) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(CLE_APPAIRE, connu).apply();
    }

    static void effacerTout(Context c) {
        definirAppaireConnu(c, false);
        Context app = c.getApplicationContext();
        IO.execute(() -> {
            supprimer(app, FICHIER_FIL);
            supprimer(app, FICHIER_PC);
            supprimer(app, FICHIER_COCHES);
            supprimer(app, FICHIER_ECHECS);
            viderDossierEnvoiSync(app);
        });
    }

    static File dossierEnvoi(Context c) {
        Context app = c.getApplicationContext();
        File dir = app.getNoBackupFilesDir();
        return new File(dir != null ? dir : app.getCacheDir(), DOSSIER_ENVOI);
    }

    static void nettoyerDossierEnvoi(Context c) {
        Context app = c.getApplicationContext();
        IO.execute(() -> viderDossierEnvoiSync(app));
    }

    private static void viderDossierEnvoiSync(Context app) {
        File dir = app.getNoBackupFilesDir();
        if (dir != null) viderDossier(new File(dir, DOSSIER_ENVOI));
        viderDossier(new File(app.getCacheDir(), DOSSIER_ENVOI));
    }

    private static void viderDossier(File dossier) {
        File[] fichiers = dossier.listFiles();
        if (fichiers == null) return;
        for (File f : fichiers) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    static void lireFil(Context c, SuiteFil suite) {
        Context app = c.getApplicationContext();
        IO.execute(() -> {
            JSONArray resultat = null;
            String s = lireTexte(app, FICHIER_FIL);
            if (s != null && !s.isEmpty()) {
                try {
                    resultat = new JSONArray(s);
                } catch (JSONException e) {
                    resultat = null;
                }
            }
            final JSONArray finalResultat = resultat;
            if (suite != null) PRINCIPAL.post(() -> suite.pret(finalResultat));
        });
    }

    static void ecrireFil(Context c, JSONArray liste) {
        if (liste == null || liste.length() == 0) {
            effacerFil(c);
            return;
        }
        Context app = c.getApplicationContext();
        IO.execute(() -> ecrireAtomique(app, FICHIER_FIL, liste.toString()));
    }

    static void effacerFil(Context c) {
        Context app = c.getApplicationContext();
        IO.execute(() -> supprimer(app, FICHIER_FIL));
    }

    static void lirePc(Context c, SuitePc suite) {
        Context app = c.getApplicationContext();
        IO.execute(() -> {
            JSONObject resultat = null;
            String s = lireTexte(app, FICHIER_PC);
            if (s != null && !s.isEmpty()) {
                try {
                    resultat = new JSONObject(s);
                } catch (JSONException e) {
                    resultat = null;
                }
            }
            final JSONObject finalResultat = resultat;
            if (suite != null) PRINCIPAL.post(() -> suite.pret(finalResultat));
        });
    }

    static void ecrirePc(Context c, long ts, JSONObject doc) {
        if (doc == null) return;
        Context app = c.getApplicationContext();
        IO.execute(() -> {
            try {
                JSONObject enveloppe = new JSONObject();
                enveloppe.put("ts", ts);
                enveloppe.put("doc", doc);
                ecrireAtomique(app, FICHIER_PC, enveloppe.toString());
            } catch (JSONException e) {
                // clé et valeur valides : ignoré sans journalisation
            }
        });
    }

    static void effacerPc(Context c) {
        Context app = c.getApplicationContext();
        IO.execute(() -> supprimer(app, FICHIER_PC));
    }

    static void lireCoches(Context c, SuiteCoches suite) {
        Context app = c.getApplicationContext();
        IO.execute(() -> {
            Set<String> res = new LinkedHashSet<>();
            String s = lireTexte(app, FICHIER_COCHES);
            if (s != null && !s.isEmpty()) {
                try {
                    JSONArray arr = new JSONArray(s);
                    for (int i = 0; i < arr.length(); i++) {
                        String id = arr.optString(i, "");
                        if (!id.isEmpty()) res.add(id);
                    }
                } catch (JSONException ignored) {
                }
            }
            if (suite != null) PRINCIPAL.post(() -> suite.pret(res));
        });
    }

    static void ecrireCoches(Context c, Set<String> coches) {
        if (coches == null || coches.isEmpty()) {
            Context app = c.getApplicationContext();
            IO.execute(() -> supprimer(app, FICHIER_COCHES));
            return;
        }
        List<String> copie = new ArrayList<>(coches);
        int debut = Math.max(0, copie.size() - MAX_COCHES);
        JSONArray arr = new JSONArray();
        for (int i = debut; i < copie.size(); i++) arr.put(copie.get(i));
        Context app = c.getApplicationContext();
        IO.execute(() -> ecrireAtomique(app, FICHIER_COCHES, arr.toString()));
    }

    static void lireEchecs(Context c, SuiteFil suite) {
        Context app = c.getApplicationContext();
        IO.execute(() -> {
            JSONArray res = null;
            String s = lireTexte(app, FICHIER_ECHECS);
            if (s != null && !s.isEmpty()) {
                try {
                    res = new JSONArray(s);
                } catch (JSONException ignored) {
                    res = null;
                }
            }
            final JSONArray finalRes = res;
            if (suite != null) PRINCIPAL.post(() -> suite.pret(finalRes));
        });
    }

    static void ecrireEchecs(Context c, JSONArray liste) {
        Context app = c.getApplicationContext();
        if (liste == null || liste.length() == 0) {
            IO.execute(() -> supprimer(app, FICHIER_ECHECS));
            return;
        }
        IO.execute(() -> ecrireAtomique(app, FICHIER_ECHECS, liste.toString()));
    }

    private static File fichier(Context app, String nom) {
        File dir = app.getNoBackupFilesDir();
        if (dir == null) return null;
        if (!dir.isDirectory() && !dir.mkdirs()) return null;
        return new File(dir, nom);
    }

    private static void supprimer(Context app, String nom) {
        File f = fichier(app, nom);
        if (f != null) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
        File tmp = fichier(app, nom + ".tmp");
        if (tmp != null) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        }
    }

    private static void ecrireAtomique(Context app, String nom, String contenu) {
        File cible = fichier(app, nom);
        File tmp = fichier(app, nom + ".tmp");
        if (cible == null || tmp == null) return;
        try {
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(contenu.getBytes(StandardCharsets.UTF_8));
                out.flush();
            }
            if (!tmp.renameTo(cible)) {
                //noinspection ResultOfMethodCallIgnored
                cible.delete();
                if (!tmp.renameTo(cible)) {
                    //noinspection ResultOfMethodCallIgnored
                    tmp.delete();
                }
            }
        } catch (IOException | RuntimeException e) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        }
    }

    private static String lireTexte(Context app, String nom) {
        File f = fichier(app, nom);
        if (f == null || !f.isFile()) return null;
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > MAX_OCTETS) return null;
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
