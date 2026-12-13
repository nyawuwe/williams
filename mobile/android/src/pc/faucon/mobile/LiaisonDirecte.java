package pc.faucon.mobile;

import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.Key;
import java.security.KeyStore;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * La liaison directe avec un PC : son nom (.ts.net), son adresse 100.x et le jeton d'appareil rendu par la passerelle.
 * Les trois sont gardés dans no_backup/liaison-directe.bin, hors des sauvegardes, chiffrés en AES-256-GCM par une clé
 * de l'AndroidKeyStore (alias « faucon-direct ») qui ne sort pas du téléphone. Le réseau et le Keystore tournent sur
 * un fil à part, jamais sur le fil principal ni sur celui du cœur WhatsApp ; les réponses reviennent sur le fil
 * principal. Le jeton n'est jamais journalisé ni affiché.
 */
final class LiaisonDirecte {
    /** code HTTP rendu par le PC, ou 0 si le PC n'a pas répondu (r porte alors « erreur ») */
    interface Suite {
        void apres(int code, JSONObject r);
    }

    private static final String ALIAS = "faucon-direct", MAGASIN = "AndroidKeyStore", CHIFFRE = "AES/GCM/NoPadding";
    private static final String FICHIER = "liaison-directe.bin";
    private static final long FRAIS = 45_000L;
    private static LiaisonDirecte seule;

    private final Context app;
    private final Handler principal = new Handler(Looper.getMainLooper());
    private final ExecutorService fil = Executors.newSingleThreadExecutor();
    // lus et écrits sur le fil principal seulement
    private String nom, ip, jeton;
    private long reponse, echec;
    private int generation;
    Runnable surChangement;

    private LiaisonDirecte(Context c) {
        app = c.getApplicationContext();
    }

    /** Toutes les 2 min : chaque lecture du statut met Faucon en mesure rapide pendant 30 s. */
    private static final long VEILLE = 120_000, ENTRE_ALERTES = 15 * 60_000;
    private final Runnable veille = this::veiller;
    private boolean enVeille;
    private long derniereAlerte;

    /**
     * Alerte de saturation : tant que le service de premier plan existant (Liaison) tourne, /saturation toutes les
     * 2 minutes, Faucon n'étant pas à l'écran. Aucune autre veille de fond.
     */
    void veille(boolean oui) {
        enVeille = oui;
        principal.removeCallbacks(veille);
        if (oui) principal.postDelayed(veille, VEILLE);
    }

    private void veiller() {
        principal.removeCallbacks(veille);
        if (!enVeille) return;
        if (appaire() && !Lien.de(app).aLEcran()) {
            appeler("GET", "/saturation", null, (code, r) -> {
                if (code == 200) saturation(r);
                else depassesAvant.clear();  // un relevé manqué rompt la suite de deux
            });
        } else {
            depassesAvant.clear();  // deux relevés « de suite » ne se séparent pas d'un passage à l'écran
        }
        principal.postDelayed(veille, VEILLE);
    }

    /** Réponse de /saturation : une saturation prévue se notifie, alertes du PC actives, une fois par quart d'heure au plus. */
    void saturation(JSONObject etat) {
        seuils(etat);
        JSONObject s = etat.optJSONObject("saturation");
        if (s == null || !etat.optBoolean("alertes", false)) return;
        long maintenant = System.currentTimeMillis();
        if (maintenant - derniereAlerte < ENTRE_ALERTES) return;
        if (Lien.de(app).notifierSaturation(s)) derniereAlerte = maintenant;
    }

    /** Mesures au-dessus d'un seuil au relevé précédent : une alerte de seuil en exige deux de suite (4 min). */
    private final java.util.Set<String> depassesAvant = new java.util.HashSet<>();
    private long derniereAlerteSeuil;

    /** Seuils réglés dans Williams (passerelle 3.0.10) : mêmes conditions que la saturation, quart d'heure à part. */
    private void seuils(JSONObject etat) {
        org.json.JSONArray d = etat.optJSONArray("depassements");
        java.util.Set<String> vus = new java.util.HashSet<>();
        java.util.List<JSONObject> confirmes = new java.util.ArrayList<>();
        for (int i = 0; d != null && i < d.length(); i++) {
            JSONObject x = d.optJSONObject(i);
            String m = x == null ? "" : x.optString("mesure");
            if (!m.matches("processeur|memoire|stockage") || !vus.add(m)) continue;
            if (depassesAvant.contains(m)) confirmes.add(x);
        }
        depassesAvant.clear();
        depassesAvant.addAll(vus);
        if (confirmes.isEmpty() || !etat.optBoolean("alertes", false)) return;
        long maintenant = System.currentTimeMillis();
        if (maintenant - derniereAlerteSeuil < ENTRE_ALERTES) return;
        if (Lien.de(app).notifierSeuils(confirmes)) derniereAlerteSeuil = maintenant;
    }

    static LiaisonDirecte de(Context c) {
        if (seule == null) seule = new LiaisonDirecte(c);
        return seule;
    }

    boolean appaire() {
        return jeton != null;
    }

    /** Le PC a répondu en direct il y a moins de 45 s, et aucune requête n'a échoué depuis. */
    boolean repond() {
        return jeton != null && reponse > echec && System.currentTimeMillis() - reponse < FRAIS;
    }

    /** Le nom court du PC (premier mot du nom Tailscale), pour l'écran. */
    String nomPc() {
        if (nom == null) return "le PC";
        int i = nom.indexOf('.');
        return i > 0 ? nom.substring(0, i) : nom;
    }

    /** Au démarrage : relit la liaison gardée (Keystore, disque). Illisible : effacée, il faudra relier. */
    void charger(Runnable fini) {
        fil.execute(() -> {
            String[] l = null;
            try {
                File f = new File(app.getNoBackupFilesDir(), FICHIER);
                if (f.isFile()) {
                    JSONObject o = new JSONObject(new String(dechiffrer(lire(f)), StandardCharsets.UTF_8));
                    String n = o.optString("nom"), a = o.optString("ip"), j = o.optString("jeton");
                    if ((Direct.nomValide(n) || n.isEmpty()) && Direct.adresseTailscale(a) && j.matches("[0-9a-f]{64}")) {
                        l = new String[]{n, a, j};
                    }
                }
            } catch (GeneralSecurityException | IOException | JSONException e) {
                l = null;
            }
            if (l == null) effacerDisque();
            final String[] fl = l;
            principal.post(() -> {
                if (fl != null && jeton == null) {
                    nom = fl[0].isEmpty() ? null : fl[0];
                    ip = fl[1];
                    jeton = fl[2];
                }
                if (fini != null) fini.run();
            });
        });
    }

    /** lien = {nom, adresse, code} lu dans la réponse « Faucon lien » ; le code est envoyé une fois, à ce PC. */
    void appairer(String[] lien, Suite suite) {
        final int gen = ++generation;
        final String n = lien[0], a = lien[1];
        fil.execute(() -> {
            int code = 0;
            JSONObject r;
            try {
                JSONObject corps = new JSONObject().put("code", lien[2]).put("nom_appareil", nomAppareil());
                Direct.Reponse rep = Direct.appeler(n, a, "POST", "/appairer", null,
                        corps.toString().getBytes(StandardCharsets.UTF_8));
                code = rep.code;
                r = json(rep);
                String j = r.optString("jeton", "");
                if (code == 200 && j.matches("[0-9a-f]{64}")) {
                    ecrire(new JSONObject().put("nom", n).put("ip", a).put("jeton", j));
                    r.remove("jeton");   // ne quitte pas ce fil
                    final String fj = j;
                    principal.post(() -> {
                        if (gen != generation) return;
                        nom = n;
                        ip = a;
                        jeton = fj;
                        reponse = System.currentTimeMillis();
                        changer();
                    });
                } else if (code == 200) {
                    code = 502;
                    r = Lien.erreur("réponse inattendue du PC");
                }
            } catch (IOException | JSONException e) {
                r = Lien.erreur(message(e));
            } catch (GeneralSecurityException e) {
                r = Lien.erreur("le jeton n'a pas pu être gardé sur ce téléphone");
                code = 0;
            }
            rendre(gen, code, r, suite);
        });
    }

    /**
     * Une requête vers la passerelle (corps nul pour un GET). Un 401 veut dire que le PC a oublié ce téléphone
     * (« faucon oublier ») : la liaison est effacée ici aussi.
     */
    void appeler(String methode, String chemin, JSONObject corps, Suite suite) {
        if (jeton == null) {
            if (suite != null) suite.apres(0, Lien.erreur("ce téléphone n'est pas lié au PC"));
            return;
        }
        final int gen = generation;
        final String n = nom, a = ip, j = jeton;
        fil.execute(() -> {
            int code = 0;
            JSONObject r;
            try {
                Direct.Reponse rep = Direct.appeler(n, a, methode, chemin, j,
                        corps != null ? corps.toString().getBytes(StandardCharsets.UTF_8) : null);
                code = rep.code;
                r = json(rep);
            } catch (Direct.Envoyee e) {
                r = Lien.erreur("POST".equals(methode) ? "le PC n'a pas répondu à temps ; l'action a peut-être été"
                        + " faite : rafraîchissez avant de recommencer" : message(e));
            } catch (IOException e) {
                r = Lien.erreur(message(e));
            }
            final int fc = code;
            principal.post(() -> {
                if (gen != generation) return;
                if (fc > 0) reponse = System.currentTimeMillis();
                else echec = System.currentTimeMillis();
                if (fc == 401) {
                    oublier();
                } else {
                    changer();
                }
            });
            rendre(gen, code, r, suite);
        });
    }

    /** Efface la liaison de ce téléphone (mémoire, fichier, clé) ; les réponses en route sont ignorées. */
    void oublier() {
        generation++;
        nom = ip = jeton = null;
        reponse = echec = 0;
        fil.execute(LiaisonDirecte.this::effacerDisque);
        changer();
    }

    private void changer() {
        if (surChangement != null) surChangement.run();
    }

    private void rendre(int gen, int code, JSONObject r, Suite suite) {
        if (suite == null) return;
        principal.post(() -> {
            if (gen == generation || code == 401) suite.apres(code, r);
        });
    }

    private static String nomAppareil() {
        String m = Build.MODEL != null ? Build.MODEL.trim() : "";
        return m.isEmpty() ? "Téléphone" : m.length() > 60 ? m.substring(0, 60) : m;
    }

    private static JSONObject json(Direct.Reponse rep) {
        try {
            return Lien.lire(rep.texte());
        } catch (JSONException e) {
            return Lien.erreur("réponse illisible du PC (" + rep.code + ")");
        }
    }

    private static String message(Exception e) {
        if (e instanceof java.net.SocketTimeoutException) return "le PC ne répond pas (Tailscale actif ?)";
        if (e instanceof java.net.UnknownHostException) return "nom du PC introuvable (Tailscale actif sur ce téléphone ?)";
        if (e instanceof java.net.ConnectException) return "le PC refuse la connexion (passerelle arrêtée ?)";
        String m = e.getMessage();
        return m != null && !m.isEmpty() ? m : "liaison directe impossible";
    }

    // ---------------------------------------------------------------- stockage chiffré (fil à part)

    private void ecrire(JSONObject o) throws GeneralSecurityException, IOException {
        KeyStore ks = KeyStore.getInstance(MAGASIN);
        ks.load(null);
        if (ks.containsAlias(ALIAS)) ks.deleteEntry(ALIAS);   // une clé neuve à chaque liaison
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, MAGASIN);
        g.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build());
        Cipher ci = Cipher.getInstance(CHIFFRE);
        ci.init(Cipher.ENCRYPT_MODE, g.generateKey());
        byte[] iv = ci.getIV(), chiffre = ci.doFinal(o.toString().getBytes(StandardCharsets.UTF_8));
        if (iv.length != 12) throw new GeneralSecurityException("IV inattendu");
        File f = new File(app.getNoBackupFilesDir(), FICHIER), provisoire = new File(f.getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(provisoire)) {
            out.write(iv);
            out.write(chiffre);
            out.getFD().sync();
        }
        if (!provisoire.renameTo(f)) throw new IOException("liaison non écrite");
    }

    private static byte[] dechiffrer(byte[] tout) throws GeneralSecurityException, IOException {
        KeyStore ks = KeyStore.getInstance(MAGASIN);
        ks.load(null);
        Key k = ks.getKey(ALIAS, null);
        if (!(k instanceof SecretKey) || tout.length <= 12) throw new GeneralSecurityException("liaison illisible");
        Cipher ci = Cipher.getInstance(CHIFFRE);
        ci.init(Cipher.DECRYPT_MODE, k, new GCMParameterSpec(128, tout, 0, 12));
        return ci.doFinal(tout, 12, tout.length - 12);
    }

    private static byte[] lire(File f) throws IOException {
        if (f.length() > 64 * 1024) throw new IOException("liaison illisible");
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
            return out.toByteArray();
        }
    }

    private void effacerDisque() {
        File f = new File(app.getNoBackupFilesDir(), FICHIER);
        if (f.exists() && !f.delete()) f.deleteOnExit();
        try {
            KeyStore ks = KeyStore.getInstance(MAGASIN);
            ks.load(null);
            if (ks.containsAlias(ALIAS)) ks.deleteEntry(ALIAS);
        } catch (GeneralSecurityException | IOException e) {
            // le fichier est effacé : la clé seule ne déchiffre plus rien
        }
    }
}
