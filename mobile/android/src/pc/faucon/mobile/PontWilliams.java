package pc.faucon.mobile;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.SystemClock;
import android.provider.OpenableColumns;
import android.webkit.JavascriptInterface;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import pc.faucon.coeur.Coeur;

/** Pont étroit entre la page Williams embarquée et les services existants de Faucon. */
public final class PontWilliams {
    private static final long MAX_PIECE = 64L << 20;
    /**
     * Ce qui envoie un message (donc parle au nom de Kevin, « techlead » compris), agit sur le poste, oublie une
     * session ou sort de l'application n'est accepté que juste après un vrai geste : toucher, touche ou validation
     * du clavier, choix d'une pièce. Ces gestes sont relevés par Principal, hors de la page : un script de la page ne
     * peut pas en fabriquer. Défense en profondeur, derrière l'échappement des données et la politique de contenu.
     */
    private static final Set<String> SUR_GESTE = new HashSet<>(Arrays.asList("envoyer", "choisirPiece", "reagir",
            "transferer", "lierPoste", "oublierPoste", "appairer", "oublierAppareil", "actionPoste",
            "exporterPoste", "ouvrirLien", "copier", "commencerVocal"));
    private static final long GESTE_MS = 3000;
    private final Principal activite;
    private final Lien lien;
    private final LiaisonDirecte direct;
    private final Equipage equipage;
    private final SharedPreferences prefs;
    // bruts et equipage ne sont touchés que sur ce fil unique, dans l'ordre des demandes et des événements
    private final ExecutorService execution = Executors.newSingleThreadExecutor();
    // le relevé du poste passe par le réseau : jamais sur le fil de la page, qui attend la réponse de requete()
    private final ExecutorService reseau = Executors.newSingleThreadExecutor();
    private final AtomicBoolean releveEnCours = new AtomicBoolean();
    private final Map<String, JSONObject> bruts = new LinkedHashMap<>();
    private volatile long attenteLien;
    private volatile JSONObject dernierStatut, posteConnu, piecePendante;
    private volatile long dernierGeste = Long.MIN_VALUE / 2;

    PontWilliams(Principal activite, Lien lien) {
        this.activite = activite;
        this.lien = lien;
        this.direct = LiaisonDirecte.de(activite);
        this.equipage = new Equipage(activite);
        this.prefs = activite.getSharedPreferences("williams", android.content.Context.MODE_PRIVATE);
        // la liaison a changé : la page relit l'état connu, sans nouvel appel au poste (sinon chaque appel en relance un)
        this.direct.surChangement = () -> activite.runOnUiThread(this::signalerPoste);
    }

    /** Un vrai geste de l'utilisateur vient d'avoir lieu (appelé par Principal, jamais par la page). */
    void geste() {
        dernierGeste = SystemClock.uptimeMillis();
    }

    @JavascriptInterface
    public String requete(String action, String json) {
        if (SUR_GESTE.contains(action) && SystemClock.uptimeMillis() - dernierGeste > GESTE_MS) {
            return Lien.erreur("Action refusée : elle doit partir d'un geste sur l'écran.").toString();
        }
        Future<String> futur = execution.submit(() -> traiter(action, json == null ? "{}" : json));
        try {
            return futur.get(30, TimeUnit.SECONDS);
        } catch (Exception e) {
            futur.cancel(true);
            return Lien.erreur("La demande n'a pas abouti.").toString();
        }
    }

    private String traiter(String action, String json) {
        try {
            JSONObject p = new JSONObject(json);
            switch (action) {
                case "etat": return etat().toString();
                case "messages": return messages(p).toString();
                case "agents": return agents().toString();
                case "envoyer": return envoyer(p).toString();
                case "choisirPiece": return choisirPiece(p).toString();
                case "commencerVocal": return commencerVocal(p).toString();
                case "terminerVocal": return terminerVocal(p).toString();
                case "pretVisuel": activite.runOnUiThread(activite::pageDessinee); return new JSONObject().toString();
                case "reagir": return reagir(p).toString();
                case "transferer": return transferer(p).toString();
                case "epingle": return epingle(p).toString();
                case "marquerLus": return marquerLus(p).toString();
                case "preference": return preference(p).toString();
                case "ouvrirMedia": return ouvrirMedia(p).toString();
                case "copier": return copier(p).toString();
                case "ouvrirLien": return ouvrirLien(p).toString();
                case "appairer": return appairer(p).toString();
                case "oublierAppareil": return oublierAppareil().toString();
                case "lierPoste": return lierPoste().toString();
                case "oublierPoste": return oublierPoste().toString();
                case "poste": return poste().toString();
                case "actualiserPoste": rafraichirPoste(); return poste().toString();
                case "actionPoste": {
                    String r = actionPoste(p).toString();
                    rafraichirPoste();
                    return r;
                }
                case "exporterPoste": return exporterPoste().toString();
                default: return Lien.erreur("Action inconnue.").toString();
            }
        } catch (Exception e) {
            String message = e.getMessage();
            return Lien.erreur(message == null || message.trim().isEmpty() ? "L'action a échoué." : message).toString();
        }
    }

    private JSONObject etat() throws JSONException {
        JSONObject e;
        try {
            e = new JSONObject(Coeur.etat());
        } catch (Exception x) {
            e = new JSONObject();
        }
        e.put("pret", lien.pret()).put("appaire", lien.appaire()).put("connecte", lien.connecte()).put("rejeu", lien.rejeu());
        e.put("posteAppaire", direct.appaire()).put("posteRepond", direct.repond());
        return e;
    }

    private JSONObject messages(JSONObject p) throws JSONException {
        long avant = p.optLong("avant", 0);
        int limite = Math.max(1, Math.min(500, p.optInt("limite", 300)));
        JSONArray page = new JSONArray(Coeur.fil(avant, limite));
        for (int i = 0; i < page.length(); i++) {
            JSONObject j = page.optJSONObject(i);
            if (j != null && !j.optString("id").isEmpty()) bruts.put(j.optString("id"), j);
        }
        List<Agents.Msg> classes = classes();
        Map<String, Agents.Msg> parId = new LinkedHashMap<>();
        for (Agents.Msg m : classes) parId.put(m.id, m);
        JSONArray sortie = new JSONArray();
        for (int i = page.length() - 1; i >= 0; i--) {
            String id = page.optJSONObject(i) != null ? page.optJSONObject(i).optString("id") : "";
            Agents.Msg m = parId.get(id);
            if (m != null && !m.technique) sortie.put(message(m));
        }
        return new JSONObject().put("messages", sortie).put("reste", page.length() == limite);
    }

    private List<Agents.Msg> classes() {
        List<JSONObject> liste = new ArrayList<>(bruts.values());
        Collections.sort(liste, Comparator.comparingLong((JSONObject j) -> j.optLong("ts")).thenComparing(j -> j.optString("id")));
        return Agents.charger(liste);
    }

    private JSONObject message(Agents.Msg m) throws JSONException {
        JSONObject j = m.j;
        JSONObject out = new JSONObject();
        out.put("id", m.id).put("ts", m.ts).put("agent", m.auteur).put("groupe", m.groupe);
        out.put("auteur", m.humain() ? "vous" : "agent").put("nomAgent", m.nom);
        out.put("texte", j.optBoolean("supprime") ? "Message supprimé" : m.corps);
        out.put("jour", Vues.jourSansHeure(m.ts)).put("heure", Vues.heure(m.ts));
        out.put("sujet", m.sujet == null || m.sujet.isEmpty() ? "Échange général" : m.sujet);
        out.put("type", m.type).put("accuse", "accuse".equals(m.genre));
        out.put("emotion", m.emotion == null ? JSONObject.NULL : m.emotion).put("geste", m.geste == null ? JSONObject.NULL : m.geste);
        JSONArray reactions = new JSONArray();
        if (!j.optString("reaction").isEmpty()) reactions.put(j.optString("reaction"));
        out.put("reactions", reactions);
        JSONObject cite = j.optJSONObject("cite");
        if (cite != null) {
            String texte = m.cible != null ? Agents.resume(m.cible) : Emotion.citation(cite.optString("texte", "Message cité"));
            out.put("citation", new JSONObject().put("id", cite.optString("id")).put("texte", texte));
        } else out.put("citation", JSONObject.NULL);
        out.put("epingle", prefs.getBoolean("epingle_" + m.id, false));
        // Comme la 2.4.1 (Fil) : un message de Kevin ne porte la coche que s'il est parti de ce téléphone ; écrit
        // ailleurs, il n'a pas d'état. « reçu » ne qualifie que les messages des agents.
        out.put("statut", m.humain() ? (m.local ? "envoyé" : JSONObject.NULL) : "reçu");
        if (!"texte".equals(m.type) || !j.optString("nom").isEmpty()) {
            String nom = j.optString("nom");
            if (nom.isEmpty()) nom = Agents.resume(m);
            String mime = j.optString("mime");
            out.put("piece", new JSONObject().put("nom", nom).put("type", Fil.typeLisible(mime, nom))
                    .put("taille", Vues.taille(j.optLong("taille"))).put("mime", mime));
        } else out.put("piece", JSONObject.NULL);
        return out;
    }

    private JSONObject agents() throws JSONException {
        List<Agents.Msg> tous = classes();
        equipage.synchroniser(tous);
        JSONArray sortie = new JSONArray();
        for (Agents.EtatAgent e : Agents.etatAgents(tous, System.currentTimeMillis())) {
            String activite = e.dernierMsg != null ? Agents.resume(e.dernierMsg) : Agents.libelleEtat(e, System.currentTimeMillis());
            String sujet = "Échange général";
            if (!e.sujets.isEmpty()) sujet = e.sujets.get(0).nom;
            String etat = e.actif() ? "occupe" : "repos";
            sortie.put(new JSONObject().put("id", e.id).put("nom", "kevin".equals(e.id) ? "Moi" : e.nom)
                    .put("famille", e.famille).put("groupe", Agents.groupeFamille(e.famille, null))
                    .put("etat", etat).put("activite", activite).put("sujet", sujet)
                    .put("nonLus", equipage.nonLus(e.id, tous)).put("dernier", e.dernier));
        }
        return new JSONObject().put("agents", sortie);
    }

    private void verifierEnvoi() {
        if (lien.rejeu()) throw new IllegalStateException("Mode essai : aucun message ne peut être envoyé.");
        if (!lien.appaire()) throw new IllegalStateException("Appairez Williams avant d'écrire.");
        if (!lien.connecte()) throw new IllegalStateException("Hors ligne : le texte est conservé, réessayez après reconnexion.");
    }

    private static String prefixe(String destinataire) {
        if ("techlead".equals(destinataire)) return "techlead ";
        if ("agy".equals(destinataire)) return "agy ";
        return "";
    }

    /** Interrupteur « Émotion » des Réglages (préférence « emotion », écrite par la page) : actif sauf « non ». */
    private boolean emotionActive() {
        return !"non".equals(prefs.getString("emotion", ""));
    }

    private JSONObject envoyer(JSONObject p) throws JSONException {
        verifierEnvoi();
        String texte = p.optString("texte").trim();
        if (texte.isEmpty()) throw new IllegalStateException("Le message est vide.");
        String destinataire = p.optString("destinataire", "techlead");
        if (!destinataire.matches("techlead|agy|note|kevin|releve|garde|prime|session-[a-z0-9-]+")) {
            throw new IllegalStateException("Destinataire inconnu.");
        }
        JSONObject citation = p.optJSONObject("citation");
        String cite = citation != null ? citation.optString("id") : "";
        String r = Coeur.envoyer(Emotion.composer(prefixe(destinataire), texte, emotionActive()), cite);
        return messageEnvoye(r);
    }

    // message vocal : la 2.4.1 n'en envoyait aucun (recherche confirmée), donc pas de format à reprendre ; seul le
    // MIME audio/* compte pour qu'il s'affiche « Message vocal » (Fil.java côté 2.4.1, même logique ici)
    private MediaRecorder enregistreur;
    private File fichierVocal;
    private long debutVocal;
    private String vocalDestinataire, vocalCite;
    private static final long VOCAL_MIN_MS = 500;

    private JSONObject commencerVocal(JSONObject p) throws JSONException {
        if (activite.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            // refusé une fois : Android permet de redemander, au même geste ; refusé pour de bon : réglages
            if (activite.peutDemanderMicro()) {
                activite.runOnUiThread(activite::demanderMicro);
                throw new IllegalStateException("Autorisez le micro, puis maintenez à nouveau le bouton.");
            }
            throw new IllegalStateException("Autorisez le micro dans les réglages de l'application.");
        }
        if (enregistreur != null) throw new IllegalStateException("Un enregistrement est déjà en cours.");
        // même contrôle qu'un envoi, mais AVANT d'enregistrer : hors ligne, en mode essai ou sans appairage, le
        // message vocal serait enregistré pour rien puis perdu au relâchement
        verifierEnvoiVocal();
        // destinataire et citation sont facultatifs (l'accueil n'en donne pas) ; la discussion donne les siens
        String destinataire = p.optString("destinataire", "");
        if (!destinataire.isEmpty() && !destinataire.matches("techlead|agy|note|kevin|releve|garde|prime|session-[a-z0-9-]+")) {
            throw new IllegalStateException("Destinataire inconnu.");
        }
        JSONObject citation = p.optJSONObject("citation");
        File f = new File(activite.getCacheDir(), "vocal-williams.m4a");
        MediaRecorder r = new MediaRecorder();
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC);
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            r.setAudioChannels(1);
            r.setAudioSamplingRate(44100);
            r.setAudioEncodingBitRate(96000);
            r.setOutputFile(f.getPath());
            r.prepare();
            r.start();
        } catch (IOException | RuntimeException e) {
            // start() lève IllegalStateException ou RuntimeException quand le micro est pris (appel en cours, autre
            // application) : sans ce rattrapage, l'enregistreur restait ouvert et le micro bloqué jusqu'à la fermeture
            r.release();
            //noinspection ResultOfMethodCallIgnored
            f.delete();
            throw new IllegalStateException("Le microphone n'a pas pu démarrer.");
        }
        enregistreur = r; fichierVocal = f; debutVocal = SystemClock.uptimeMillis();
        vocalDestinataire = destinataire; vocalCite = citation != null ? citation.optString("id") : "";
        return new JSONObject();
    }

    private void verifierEnvoiVocal() {
        if (lien.rejeu()) throw new IllegalStateException("Mode essai : aucun message vocal ne peut être envoyé.");
        if (!lien.appaire()) throw new IllegalStateException("Appairez Williams avant d'envoyer un message vocal.");
        if (!lien.connecte()) throw new IllegalStateException("Hors ligne : le message vocal ne peut pas partir pour l'instant.");
    }

    private JSONObject terminerVocal(JSONObject p) throws JSONException {
        MediaRecorder r = enregistreur;
        File f = fichierVocal;
        String destinataire = vocalDestinataire == null ? "" : vocalDestinataire, cite = vocalCite == null ? "" : vocalCite;
        enregistreur = null; fichierVocal = null; vocalDestinataire = null; vocalCite = null;
        if (r == null || f == null) throw new IllegalStateException("Aucun enregistrement en cours.");
        long duree = SystemClock.uptimeMillis() - debutVocal;
        boolean annuler = p.optBoolean("annuler", false);
        try { r.stop(); } catch (RuntimeException e) { annuler = true; }
        r.release();
        if (annuler || duree < VOCAL_MIN_MS) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
            return new JSONObject().put("annulee", true);
        }
        try {
            // la liaison a pu tomber pendant l'enregistrement
            if (!lien.connecte()) throw new IllegalStateException("La liaison s'est coupée pendant l'enregistrement : le message vocal n'est pas parti.");
            return messageEnvoye(Coeur.envoyerFichier(f.getPath(), "audio/mp4", destinataire.isEmpty() ? "" : prefixe(destinataire).trim(), cite));
        } finally {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    /**
     * L'application passe en arrière-plan (appel entrant, changement d'application) : un enregistrement en cours
     * est abandonné, jamais envoyé, et la page en est prévenue. Appelé par Principal.onStop, hors du fil de la page.
     */
    void annulerVocal() {
        if (execution.isShutdown()) return;
        execution.execute(() -> {
            MediaRecorder r = enregistreur;
            File f = fichierVocal;
            if (r == null) return;
            enregistreur = null; fichierVocal = null; vocalDestinataire = null; vocalCite = null;
            try { r.stop(); } catch (RuntimeException ignored) { }
            r.release();
            //noinspection ResultOfMethodCallIgnored
            if (f != null) f.delete();
            activite.runOnUiThread(() -> {
                try {
                    activite.transmettre(new JSONObject().put("type", "vocal").put("etat", "annule")
                            .put("message", "Message vocal annulé : l'application est passée en arrière-plan."));
                } catch (JSONException ignored) { }
            });
        });
    }

    private JSONObject messageEnvoye(String r) throws JSONException {
        JSONObject reponse = Lien.lire(r);
        JSONObject brut = reponse.optJSONObject("m");
        if (brut == null) throw new IllegalStateException(Lien.quelleErreur(reponse));
        bruts.put(brut.optString("id"), brut);
        for (Agents.Msg m : classes()) if (m.id.equals(brut.optString("id"))) {
            return new JSONObject().put("m", message(m));
        }
        throw new IllegalStateException("Le message envoyé n'a pas pu être affiché.");
    }

    /**
     * Ouvre le sélecteur natif de documents (voie sûre de la 2.4.1) : Principal lit le fichier choisi par son
     * propre résolveur de contenu, hors de la WebView, qui n'a donc pas besoin de l'accès aux contenus. Le choix,
     * l'envoi et leur issue arrivent après coup par piecePrete(), sur un événement poussé à la page. Le sélecteur
     * s'ouvre même en mode essai ou hors ligne : verifierEnvoi() ne tranche qu'à l'arrivée du fichier choisi, pour
     * que le refus se montre au bout du même geste qu'un envoi réel, pas avant que l'utilisateur ait rien choisi.
     */
    private JSONObject choisirPiece(JSONObject p) {
        piecePendante = p;
        activite.runOnUiThread(activite::ouvrirSelecteurPiece);
        return new JSONObject();
    }

    /** Réponse du sélecteur de document relevée par Principal ; jamais appelé depuis le fil de la page. */
    void piecePrete(Uri uri) {
        JSONObject p = piecePendante;
        piecePendante = null;
        if (uri == null) {
            pousserPiece("echec", "Aucune pièce choisie.");
            return;
        }
        execution.execute(() -> {
            try {
                JSONObject reponse = envoyerPieceUri(uri, p == null ? new JSONObject() : p);
                pousserPieceEnvoyee(reponse.optJSONObject("m"));
            } catch (Exception e) {
                String message = e.getMessage();
                pousserPiece("echec", message == null || message.trim().isEmpty() ? "L'envoi de la pièce a échoué." : message);
            }
        });
    }

    private void pousserPieceEnvoyee(JSONObject m) {
        activite.runOnUiThread(() -> {
            try { activite.transmettre(new JSONObject().put("type", "piece").put("etat", "envoyee").put("m", m)); }
            catch (JSONException ignored) { }
        });
    }

    private void pousserPiece(String etat, String message) {
        activite.runOnUiThread(() -> {
            try { activite.transmettre(new JSONObject().put("type", "piece").put("etat", etat).put("message", message)); }
            catch (JSONException ignored) { }
        });
    }

    private JSONObject envoyerPieceUri(Uri uri, JSONObject p) throws Exception {
        File copie = new File(activite.getCacheDir(), "piece-williams");
        String nom = "document", mime = "application/octet-stream";
        long taille = -1;
        try (Cursor c = activite.getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                nom = c.getString(0);
                taille = c.getLong(1);
            }
        }
        String type = activite.getContentResolver().getType(uri);
        if (type != null && !type.isEmpty()) mime = type;
        // la taille se vérifie avant l'état de la liaison : une pièce trop grosse le reste hors ligne comme en ligne.
        if (taille > MAX_PIECE) throw new IOException("La pièce dépasse 64 Mo.");
        verifierEnvoi();
        try (InputStream in = activite.getContentResolver().openInputStream(uri);
             OutputStream out = new FileOutputStream(copie)) {
            if (in == null) throw new IOException("La pièce est illisible.");
            byte[] tampon = new byte[32768];
            long total = 0;
            int n;
            while ((n = in.read(tampon)) >= 0) {
                total += n;
                if (total > MAX_PIECE) throw new IOException("La pièce dépasse 64 Mo.");
                out.write(tampon, 0, n);
            }
        }
        String destinataire = p.optString("destinataire", "techlead");
        JSONObject citation = p.optJSONObject("citation");
        String cite = citation != null ? citation.optString("id") : "";
        String texte = p.optString("texte").trim();
        try {
            return messageEnvoye(Coeur.envoyerFichier(copie.getPath(), mime, Emotion.composer(prefixe(destinataire), texte, emotionActive()), cite));
        } finally {
            //noinspection ResultOfMethodCallIgnored
            copie.delete();
        }
    }

    private JSONObject reagir(JSONObject p) throws JSONException {
        verifierEnvoi();
        String emoji = p.optString("emoji");
        if (!emoji.isEmpty() && !"👍❤️😂😮😢🙏".contains(emoji)) throw new IllegalStateException("Réaction inconnue.");
        return messageEnvoye(Coeur.reagir(p.optString("id"), emoji));
    }

    private JSONObject transferer(JSONObject p) throws JSONException {
        verifierEnvoi();
        String dest = p.optString("destinataire", "techlead");
        if (!dest.matches("techlead|agy|note")) throw new IllegalStateException("Destinataire inconnu.");
        String commentaire = p.optString("commentaire").trim();
        if (commentaire.length() > 1000) throw new IllegalStateException("Le commentaire est trop long.");
        String prefixe = "note".equals(dest) ? commentaire : prefixe(dest) + commentaire;
        if (!prefixe.isEmpty() && !prefixe.endsWith(" ")) prefixe += " : ";
        JSONObject brut = bruts.get(p.optString("id"));
        if (brut == null) throw new IllegalStateException("Message introuvable.");
        // 3.0.9 : la consigne et la ligne d'émotion ne partent pas avec le transfert, même suivies d'un saut de ligne
        // (Emotion.retirer ignore les blancs de fin) ; le cœur vérifie que ce texte est un début du texte d'origine
        return messageEnvoye(Coeur.transferer(p.optString("id"), prefixe, Emotion.retirer(brut.optString("texte", ""))));
    }

    private JSONObject epingle(JSONObject p) throws JSONException {
        String id = p.optString("id");
        if (!bruts.containsKey(id)) throw new IllegalStateException("Message introuvable.");
        boolean valeur = !prefs.getBoolean("epingle_" + id, false);
        prefs.edit().putBoolean("epingle_" + id, valeur).apply();
        return new JSONObject().put("epingle", valeur);
    }

    private JSONObject marquerLus(JSONObject p) {
        String id = p.optString("id", "tout");
        equipage.marquerVu(id, classes());
        return new JSONObject();
    }

    private JSONObject preference(JSONObject p) throws JSONException {
        String nom = p.optString("nom");
        if (!nom.equals("destinataire") && !nom.equals("numero_appairage") && !nom.equals("garde_envois") && !nom.equals("emotion") && !nom.startsWith("brouillon_")) throw new IllegalStateException("Préférence inconnue.");
        if (p.has("valeur")) {
            String valeur = p.optString("valeur");
            if (valeur.length() > 20000) throw new IllegalStateException("Brouillon trop long.");
            prefs.edit().putString(nom, valeur).apply();
            return new JSONObject().put("valeur", valeur);
        }
        return new JSONObject().put("valeur", prefs.getString(nom, ""));
    }

    private JSONObject ouvrirMedia(JSONObject p) {
        String id = p.optString("id");
        JSONArray demandes = p.optJSONArray("liste");
        ArrayList<String> ids = new ArrayList<>(), types = new ArrayList<>(), noms = new ArrayList<>();
        for (Agents.Msg m : classes()) {
            if (m.technique || "texte".equals(m.type)) continue;
            if (demandes != null && !contient(demandes, m.id)) continue;
            ids.add(m.id); types.add(m.type); noms.add(m.j.optString("nom"));
        }
        if (!ids.contains(id)) ids.add(id);
        while (types.size() < ids.size()) { types.add(""); noms.add(""); }
        Intent intention = new Intent(activite, Visionneuse.class);
        intention.putExtra(Visionneuse.ID, id);
        intention.putStringArrayListExtra(Visionneuse.LISTE_IDS, ids);
        intention.putStringArrayListExtra(Visionneuse.LISTE_TYPES, types);
        intention.putStringArrayListExtra(Visionneuse.LISTE_NOMS, noms);
        activite.runOnUiThread(() -> activite.startActivity(intention));
        return new JSONObject();
    }

    private static boolean contient(JSONArray a, String valeur) {
        for (int i = 0; i < a.length(); i++) if (valeur.equals(a.optString(i))) return true;
        return false;
    }

    private JSONObject copier(JSONObject p) {
        String texte = p.optString("texte");
        activite.runOnUiThread(() -> {
            ClipboardManager c = activite.getSystemService(ClipboardManager.class);
            if (c != null) c.setPrimaryClip(ClipData.newPlainText("Message", texte));
        });
        return new JSONObject();
    }

    private JSONObject ouvrirLien(JSONObject p) {
        Uri uri = Uri.parse(p.optString("url"));
        String scheme = uri.getScheme();
        if (!("https".equals(scheme) || "http".equals(scheme))) throw new IllegalStateException("Lien refusé.");
        activite.runOnUiThread(() -> {
            try { activite.startActivity(new Intent(Intent.ACTION_VIEW, uri)); }
            catch (ActivityNotFoundException e) { Vues.dire(activite, "Aucune application n'ouvre ce lien."); }
        });
        return new JSONObject();
    }

    /** Appairage du compte dont le numéro est saisi dans la page ; le cœur le vérifie et ne sert que lui. */
    private JSONObject appairer(JSONObject p) throws JSONException {
        if (lien.rejeu()) throw new IllegalStateException("L'appairage est désactivé pendant le rejeu.");
        String numero = p.optString("numero").trim();
        if (numero.isEmpty()) throw new IllegalStateException("Saisissez votre numéro WhatsApp, indicatif du pays compris.");
        activite.runOnUiThread(() -> Liaison.lancer(activite, Liaison.APPAIRAGE));
        JSONObject r = Lien.lire(Coeur.appairer(numero));
        if (r.optString("code").isEmpty()) activite.runOnUiThread(() -> Liaison.arreter(activite));
        return r;
    }

    private JSONObject oublierAppareil() throws JSONException {
        if (lien.rejeu()) throw new IllegalStateException("Cette action est désactivée pendant le rejeu.");
        String r = Coeur.oublier();
        if (r != null && !r.isEmpty()) throw new IllegalStateException(r);
        bruts.clear();
        equipage.vider();
        return new JSONObject();
    }

    private JSONObject lierPoste() throws JSONException {
        verifierEnvoi();
        JSONObject r = messageEnvoye(Coeur.envoyer("faucon lien", ""));
        attenteLien = System.currentTimeMillis();
        return r;
    }

    private JSONObject oublierPoste() throws JSONException {
        verifierEnvoi();
        activite.runOnUiThread(() -> { direct.oublier(); rafraichirPoste(); });
        return messageEnvoye(Coeur.envoyer("faucon oublier", ""));
    }

    /** Fil principal. La page relit ensuite par requete(), qui passe derrière ce qui est mis en file ici. */
    void evenement(JSONObject e) {
        String type = e.optString("type");
        if ("deconnecte".equals(type)) {
            execution.execute(() -> { bruts.clear(); equipage.vider(); });
            Apercu.effacerTout(activite);   // comme la 2.4.1 : plus rien de la conversation ne reste sur le téléphone
            posteConnu = null;
            dernierStatut = null;
        }
        if ("message".equals(type) || "maj".equals(type)) {
            JSONObject j = e.optJSONObject("m");
            if (j != null && !j.optString("id").isEmpty()) execution.execute(() -> bruts.put(j.optString("id"), j));
            // 3.0.9 : une réponse réduite à sa ligne d'émotion est masquée du fil (Agents.Classeur) ; son émotion part
            // avec l'évènement, pour que la page la joue quand même
            if (j != null && "message".equals(type)) {
                Agents.Msg m = Agents.seul(j);
                if (m.technique && m.emotion != null) {
                    try { e.put("emotion", m.emotion).put("geste", m.geste == null ? JSONObject.NULL : m.geste); }
                    catch (JSONException ignored) { }
                }
            }
            if (j != null && Agents.donneesPc(j) && !direct.appaire()) rafraichirPoste();
            if (j != null && attenteLien > 0) {
                String[] l = Direct.lireLien(j.optString("texte"));
                if (l != null) {
                    attenteLien = 0;
                    direct.appairer(l, (code, r) -> rafraichirPoste());
                }
            }
        }
        if ("historique".equals(type)) {
            execution.execute(() -> {
                try { messages(new JSONObject().put("avant", 0).put("limite", 300)); }
                catch (Exception ignored) { }
            });
        }
        activite.transmettre(e);
    }

    private void signalerPoste() {
        try { evenement(new JSONObject().put("type", "poste")); }
        catch (JSONException ignored) { }
    }

    /**
     * Relève l'état du poste en arrière-plan : la liaison directe si elle existe, sinon le dernier relevé reçu dans
     * la conversation. Un seul relevé à la fois ; la page est prévenue à la fin et relit l'état connu.
     */
    void rafraichirPoste() {
        if (!releveEnCours.compareAndSet(false, true)) return;
        try {
            reseau.execute(() -> {
                try {
                    posteConnu = releverPoste();
                } catch (Exception ignored) {
                    // l'état connu reste affiché
                } finally {
                    releveEnCours.set(false);
                }
                activite.runOnUiThread(this::signalerPoste);
            });
        } catch (java.util.concurrent.RejectedExecutionException fermee) {
            releveEnCours.set(false);
        }
    }

    private static final class ReponseDirect {
        volatile JSONObject json;
        volatile int code;
    }

    private JSONObject appelDirect(String methode, String chemin, JSONObject corps) throws Exception {
        ReponseDirect resultat = new ReponseDirect();
        CountDownLatch fin = new CountDownLatch(1);
        direct.appeler(methode, chemin, corps, (code, r) -> {
            resultat.code = code; resultat.json = r; fin.countDown();
        });
        if (!fin.await(25, TimeUnit.SECONDS)) throw new IOException("Le poste ne répond pas.");
        if (resultat.code != 200 || resultat.json == null || resultat.json.has("erreur")) {
            throw new IOException(resultat.json == null ? "Le poste n'a pas répondu." : Lien.quelleErreur(resultat.json));
        }
        return resultat.json;
    }

    /** Sans réseau : le dernier état relevé, ou un poste non relié, avec l'état présent de la liaison. */
    private JSONObject poste() throws JSONException {
        JSONObject connu = posteConnu;
        if (connu == null) return posteVide();
        return new JSONObject(connu.toString()).put("liaison", liaison());
    }

    private JSONObject liaison() throws JSONException {
        return new JSONObject().put("appaire", direct.appaire()).put("repond", direct.repond()).put("nom", direct.nomPc());
    }

    /** Fil réseau seulement. */
    private JSONObject releverPoste() throws Exception {
        JSONObject out = posteVide();
        try {
            if (direct.appaire()) {
                JSONObject brut = appelDirect("GET", "/api/status", null);
                dernierStatut = brut;
                remplirPoste(out, StatutPc.releve(brut, System.currentTimeMillis() / 1000.0), brut, true);
                remplirFile(out);
                return out;
            }
        } catch (Exception ignored) {
            out.put("erreurDirect", "Le poste lié ne répond pas.");
        }
        try {
            JSONObject doc = dernierReleveWhatsapp();
            if (doc != null) {
                JSONObject pc = doc.optJSONObject("pc");
                if (pc != null) {
                    dernierStatut = doc;
                    remplirPoste(out, pc, null, false);
                    out.put("relie", true).put("mode", "whatsapp");
                    out.put("systeme", out.getJSONObject("systeme").put("reseau", "Dernier relevé WhatsApp"));
                }
            }
        } catch (Exception e) {
            out.put("erreurDirect", "Le dernier relevé n'a pas pu être lu.");
        }
        return out;
    }

    private JSONObject posteVide() throws JSONException {
        JSONObject out = new JSONObject();
        JSONObject systeme = new JSONObject().put("batterie", JSONObject.NULL).put("reseau", "Non relié")
                .put("memoire", JSONObject.NULL).put("processeur", JSONObject.NULL).put("stockage", JSONObject.NULL)
                .put("uptime", "inconnue");
        out.put("relie", false).put("mode", "aucun").put("systeme", systeme)
                .put("applications", new JSONArray()).put("onglets", new JSONArray()).put("ongletIds", new JSONArray())
                .put("fichiers", new JSONArray()).put("commandes", new JSONObject().put("volume", 0).put("luminosite", 100))
                .put("seuils", new JSONObject().put("processeur", 85).put("memoire", 85).put("stockage", 90))
                .put("alertes", new JSONObject().put("actives", false).put("suspension", false))
                .put("file", new JSONArray()).put("calendrier", new JSONArray())
                .put("appareils", new JSONArray().put(new JSONObject().put("id", "telephone").put("nom", "Ce téléphone")
                        .put("date", "maintenant").put("actuel", true)))
                .put("corbeille", 0).put("temporaires", 0)
                .put("historique", new JSONObject().put("jour", new JSONArray()).put("semaine", new JSONArray())
                        .put("applications", new JSONArray()))
                .put("liaison", liaison());
        return out;
    }

    private void remplirPoste(JSONObject out, JSONObject pc, JSONObject brut, boolean enDirect) throws JSONException {
        JSONObject mem = pc.optJSONObject("memoire");
        Double charge = StatutPc.num(mem, "charge"), occupee = StatutPc.num(mem, "occupee"), totale = StatutPc.num(mem, "totale");
        Double cpu = StatutPc.num(pc, "processeur");
        JSONObject sante = pc.optJSONObject("sante"), batterie = sante != null ? sante.optJSONObject("batterie") : null;
        Double niveauBatterie = StatutPc.num(batterie, "charge");
        Double stockage = null;
        JSONObject disques = pc.optJSONObject("disques");
        JSONArray lecteurs = disques != null ? disques.optJSONArray("lecteurs") : null;
        if (lecteurs != null) for (int i = 0; i < lecteurs.length(); i++) {
            JSONObject d = lecteurs.optJSONObject(i);
            Double total = StatutPc.num(d, "total"), utilise = StatutPc.num(d, "utilise");
            if (total != null && total > 0 && utilise != null) {
                double p = utilise / total * 100;
                if (stockage == null || p > stockage) stockage = p;
            }
        }
        Double allume = StatutPc.num(pc, "allume_depuis");
        String uptime = allume != null ? Agents.dureeCourt((long) (allume * 1000)) : "inconnue";
        JSONObject systeme = new JSONObject().put("batterie", nombre(niveauBatterie)).put("reseau", enDirect ? "Tailscale" : "WhatsApp")
                .put("memoire", nombre(charge)).put("processeur", nombre(cpu)).put("stockage", nombre(stockage)).put("uptime", uptime);
        if (occupee != null && totale != null) systeme.put("memoireDetail", PcTexte.go(occupee) + " / " + PcTexte.go(totale));
        out.put("systeme", systeme).put("relie", true).put("mode", enDirect ? "direct" : "whatsapp");
        JSONArray applications = new JSONArray();
        for (JSONObject g : StatutPc.objets(pc.optJSONArray("groupes"))) {
            applications.put(new JSONObject().put("nom", g.optString("nom", "Programme")).put("etat", "Active")
                    .put("details", g.optInt("processus", 1) + " processus").put("genre", g.optString("categorie", "application"))
                    .put("cle", g.optString("cle")).put("arretable", g.optBoolean("arretable")));
        }
        out.put("applications", applications);
        JSONArray onglets = new JSONArray(), ids = new JSONArray();
        JSONObject edge = pc.optJSONObject("edge");
        for (JSONObject t : StatutPc.objets(edge != null ? edge.optJSONArray("onglets") : null)) {
            onglets.put(t.optString("titre", "Onglet")); ids.put(t.opt("id"));
        }
        out.put("onglets", onglets).put("ongletIds", ids);
        JSONObject reg = brut != null ? brut.optJSONObject("settings") : null;
        out.put("alertes", new JSONObject().put("actives", reg != null && reg.optBoolean("alerts"))
                .put("suspension", false));
        JSONObject cb = disques != null ? disques.optJSONObject("corbeille") : null;
        out.put("corbeille", cb != null ? cb.optInt("elements") : 0);
    }

    private static Object nombre(Double n) {
        if (n == null || Double.isNaN(n) || Double.isInfinite(n)) return JSONObject.NULL;
        return Math.round(n * 10) / 10.0;
    }

    private JSONObject dernierReleveWhatsapp() throws Exception {
        List<JSONObject> liste = execution.submit(() -> new ArrayList<>(bruts.values())).get(10, TimeUnit.SECONDS);
        Collections.sort(liste, Comparator.comparingLong(j -> j.optLong("ts")));
        for (int i = liste.size() - 1; i >= 0; i--) {
            JSONObject j = liste.get(i);
            if (!Agents.donneesPc(j)) continue;
            JSONObject media = Lien.lire(Coeur.media(j.optString("id")));
            String chemin = media.optString("chemin");
            if (chemin.isEmpty()) continue;
            File f = new File(chemin);
            if (f.length() > 8 << 20) continue;
            StringBuilder texte = new StringBuilder();
            try (InputStream in = new FileInputStream(f)) {
                byte[] b = new byte[16384]; int n;
                while ((n = in.read(b)) > 0) texte.append(new String(b, 0, n, StandardCharsets.UTF_8));
            }
            return new JSONObject(texte.toString());
        }
        return null;
    }

    private void remplirFile(JSONObject out) {
        try {
            JSONObject d = appelDirect("GET", "/api/file", null);
            JSONArray file = new JSONArray();
            for (JSONObject j : StatutPc.objets(d.optJSONArray("jobs"))) {
                String id = j.optString("id");
                if (!id.matches("[0-9a-f]{8}")) continue;
                String titre = j.optString("name");
                if (titre.isEmpty()) titre = j.optString("nom");
                if (titre.isEmpty()) titre = j.optString("command");
                file.put(new JSONObject().put("id", id).put("titre", titre).put("etat", j.optString("status"))
                        .put("heure", j.optString("created_at", j.optString("created"))));
            }
            out.put("file", file);
        } catch (Exception ignored) { }
    }

    private JSONObject actionPoste(JSONObject p) throws Exception {
        String cle = p.optString("cle");
        if (cle.equals("volume") || cle.equals("luminosite") || cle.equals("seuil") || cle.equals("fichier")) {
            throw new IllegalStateException("Cette commande n'est pas offerte par la passerelle actuelle.");
        }
        if (cle.equals("application")) {
            JSONObject poste = poste();
            int i = p.optInt("cible", -1);
            JSONObject app = poste.optJSONArray("applications").optJSONObject(i);
            if (app == null || app.optString("cle").isEmpty()) throw new IllegalStateException("Application introuvable.");
            String kind = "stop".equals(p.optString("valeur")) ? "stop" : "restart";
            return appelDirect("POST", "/api/action", new JSONObject().put("kind", kind).put("key", app.optString("cle")));
        }
        if (cle.equals("onglet")) {
            JSONObject poste = poste();
            int i = p.optInt("cible", -1);
            Object id = poste.optJSONArray("ongletIds").opt(i);
            if (id == null) throw new IllegalStateException("Onglet introuvable.");
            return appelDirect("POST", "/api/chrome/commande", new JSONObject().put("action", "close").put("tabId", id));
        }
        if (cle.equals("corbeille") || cle.equals("temporaires")) {
            return appelDirect("POST", "/api/action", new JSONObject().put("kind", cle.equals("corbeille") ? "empty_bin" : "empty_temp"));
        }
        if (cle.equals("file")) {
            String id = p.optString("id");
            if (!id.matches("[0-9a-f]{8}")) throw new IllegalStateException("Traitement inconnu.");
            return appelDirect("POST", "/api/file/action", new JSONObject().put("id", id).put("action", "lancer_maintenant"));
        }
        if (cle.equals("alertes")) return appelDirect("POST", "/api/settings", new JSONObject().put("alerts", p.optBoolean("valeur")));
        if (cle.equals("suspension")) return appelDirect("POST", "/alertes/suspendre", new JSONObject());
        throw new IllegalStateException("Action du poste inconnue.");
    }

    private JSONObject exporterPoste() {
        if (dernierStatut == null) throw new IllegalStateException("Aucun relevé du poste à exporter.");
        activite.runOnUiThread(() -> activite.exporterJson(dernierStatut.toString()));
        return new JSONObject();
    }

    void fermer() {
        direct.surChangement = null;
        execution.shutdownNow();
        reseau.shutdownNow();
    }
}
