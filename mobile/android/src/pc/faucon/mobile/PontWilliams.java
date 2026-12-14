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
import android.webkit.MimeTypeMap;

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
            "transferer", "envoyerPiece", "lierPoste", "oublierPoste", "appairer", "oublierAppareil", "agirPoste", "demanderReleve",
            "connexionPermanente", "exporterPoste", "exporterStats", "ouvrirLien", "copier", "commencerVocal", "historique",
            "ouvrirWhatsapp"));
    /**
     * Ce que la page peut demander au poste, rien d'autre : les routes de la passerelle que Faucon 2.4.1 appelait
     * (OngletPc, Panneaux), paramètres compris. Lectures d'abord, puis actions (POST, après un geste).
     */
    private static final java.util.regex.Pattern LECTURES = java.util.regex.Pattern.compile("/api/status|/api/file"
            + "|/api/nettoyage|/api/stats/bilan|/etat|/saturation|/poste/commandes|/poste/fichiers|/api/group\\?key=[A-Za-z0-9%._~-]{1,600}"
            + "|/api/file/journal\\?id=[0-9a-f]{8}|/api/stats/day\\?date=\\d{4}-\\d{2}-\\d{2}"
            + "|/api/stats/range\\?from=\\d{1,12}&to=\\d{1,12}|/api/stats/calendrier\\?jours=\\d{1,3}"
            + "|/api/stats/app\\?key=[A-Za-z0-9%._~-]{1,600}&from=\\d{1,12}&to=\\d{1,12}");
    private static final Set<String> ACTIONS = new HashSet<>(Arrays.asList("/api/action", "/api/settings",
            "/api/file/action", "/api/file/reglages", "/api/file/ajouter", "/api/nettoyage/analyser",
            "/api/nettoyage/supprimer", "/api/chrome/commande", "/alertes/suspendre", "/alertes/reprendre",
            // commandes du poste, passerelle 3.0.10 : verrouiller et veille exigent en plus { confirme: true }
            "/poste/verrouiller", "/poste/veille", "/poste/volume", "/poste/luminosite", "/poste/ouvrir", "/poste/seuils"));
    private static final long ATTENTE_LIEN = 180_000L;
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
    private volatile long attenteLien, demandeReleve, apercuEcrit;
    /** Code d'appairage en cours (3.0.10) : son échéance, et combien de fois il a été renouvelé sans être saisi. */
    private volatile long codeExpire;
    private volatile int renouvellements;
    private volatile String numeroCode = "";   // numéro saisi au dernier « Obtenir un code », repris par les renouvellements
    private volatile boolean codeCoupe;
    private volatile String etapeLien = "";
    private volatile JSONObject dernierStatut, posteConnu, apercuPc, statsBrutes;
    private volatile long dernierGeste = Long.MIN_VALUE / 2;
    /** 3.0.11 : la pièce jointe en attente d'envoi (copie privée), et le fil qui la copie puis la téléverse. */
    private volatile File pieceFichier;
    private volatile String pieceMime = "", pieceNom = "";
    private final ExecutorService envois = Executors.newSingleThreadExecutor();
    /** 3.0.11 : les messages écrits ont leur propre fil, pour ne jamais attendre derrière le téléversement d'une pièce. */
    private final ExecutorService textes = Executors.newSingleThreadExecutor();
    private final AtomicBoolean pieceEnCours = new AtomicBoolean();
    /** Tient ensemble « pièce jointe » et « pièce en cours d'envoi » : une copie qui finit ne remplace pas celle qui part. */
    private final Object pieceVerrou = new Object();
    /** Une seule purge par processus : une activité recréée (police, langue) ne doit pas effacer une pièce qui part. */
    private static final AtomicBoolean PIECES_PURGEES = new AtomicBoolean();
    /** Attente d'un message écrit par la page, dont le fil se fige pendant ce temps. */
    private static final long ATTENTE_ENVOI_MS = 2000;

    PontWilliams(Principal activite, Lien lien) {
        this.activite = activite;
        this.lien = lien;
        this.direct = LiaisonDirecte.de(activite);
        this.equipage = new Equipage(activite);
        this.prefs = activite.getSharedPreferences("williams", android.content.Context.MODE_PRIVATE);
        // les copies d'une session précédente (application fermée avant l'envoi), et celle de la 3.0.10
        if (PIECES_PURGEES.compareAndSet(false, true)) envois.execute(() -> {
            effacer(new File(activite.getCacheDir(), "pieces"));
            effacer(new File(activite.getCacheDir(), "piece-williams"));
        });
        // la liaison a changé : la page relit l'état connu, sans nouvel appel au poste (sinon chaque appel en relance un)
        this.direct.surChangement = () -> activite.runOnUiThread(this::signalerPoste);
        // comme la 2.4.1 : le dernier relevé gardé sur le téléphone s'affiche dès l'ouverture, avant tout réseau
        Apercu.lirePc(activite, env -> {
            if (env == null || env.optJSONObject("doc") == null) return;
            apercuPc = env;
            if (posteConnu == null) rafraichirPoste();
        });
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
                case "envoyerPiece": return envoyerPiece(p).toString();
                case "retirerPiece": {
                    if (pieceEnCours.get()) throw new IllegalStateException("La pièce est en cours d'envoi.");
                    oublierPiece(null);
                    return new JSONObject().toString();
                }
                case "commencerVocal": return commencerVocal(p).toString();
                case "terminerVocal": return terminerVocal(p).toString();
                case "pretVisuel": activite.runOnUiThread(activite::pageDessinee); return new JSONObject().toString();
                case "reagir": return reagir(p).toString();
                case "transferer": return transferer(p).toString();
                case "epingle": return epingle(p).toString();
                case "marquerLus": return marquerLus(p).toString();
                case "preference": return preference(p).toString();
                case "ouvrirMedia": return ouvrirMedia(p).toString();
                case "vignettes": return vignettes(p).toString();
                case "copier": return copier(p).toString();
                case "ouvrirLien": return ouvrirLien(p).toString();
                case "appairer": return appairer(p).toString();
                case "renouvelerCode": return renouvelerCode().toString();
                case "ouvrirWhatsapp": return ouvrirWhatsapp(p).toString();
                case "oublierAppareil": return oublierAppareil().toString();
                case "lierPoste": return lierPoste().toString();
                case "oublierPoste": return oublierPoste().toString();
                case "poste": return poste().toString();
                case "actualiserPoste": rafraichirPoste(); return poste().toString();
                case "lirePoste": return appelPoste(p, false).toString();
                case "agirPoste": return appelPoste(p, true).toString();
                case "demanderReleve": return demanderReleve().toString();
                case "connexionPermanente": {
                    if (p.has("valeur")) lien.permanent(p.optBoolean("valeur"));
                    return new JSONObject().put("permanent", lien.permanent()).toString();
                }
                case "exporterPoste": return exporterPoste().toString();
                case "exporterStats": return exporterStats(p).toString();
                case "historique": return historique().toString();
                case "apercuEnvoi": {   // 3.0.10 : « Part ainsi », ce que l'envoi ajoutera au texte (préfixe, consigne d'émotion)
                    String dest = p.optString("destinataire"), texte = p.optString("texte");
                    String tout = Emotion.composer(prefixe(dest), texte, emotionActive());
                    String consigne = tout.endsWith("\n" + Emotion.CONSIGNE) ? Emotion.CONSIGNE : "";
                    return new JSONObject().put("prefixe", prefixe(dest)).put("consigne", consigne).toString();
                }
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
        e.put("piece", pieceJson());   // 3.0.11 : la page rechargée retrouve la pièce jointe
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
            // 3.0.10, comme l'équipage de la 2.4.1 : les sujets de chaque agent, du plus récent, 30 au plus
            JSONArray sujets = new JSONArray();
            for (Agents.SujetAgent s : e.sujets.subList(0, Math.min(30, e.sujets.size())))
                sujets.put(new JSONObject().put("nom", s.nom).put("nb", s.nb).put("dernier", s.dernier));
            sortie.put(new JSONObject().put("id", e.id).put("nom", "kevin".equals(e.id) ? "Moi" : e.nom)
                    .put("famille", e.famille).put("groupe", Agents.groupeFamille(e.famille, null))
                    .put("etat", etat).put("activite", activite).put("sujet", sujet)
                    .put("nonLus", equipage.nonLus(e.id, tous)).put("dernier", e.dernier).put("sujets", sujets));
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
        String corps = Emotion.composer(prefixe(destinataire), texte, emotionActive());
        // 3.0.11 : l'envoi passe sur son propre fil, la page attend 2 s au plus. Pendant que la liaison se refait, le
        // cœur peut attendre 60 s : la 3.0.10 attendait sur le fil des demandes, la page restait figée puis voyait « La
        // demande n'a pas abouti » au bout de 30 s (message parfois parti quand même, d'où des doublons au « Réessayer »).
        // Au-delà de 2 s, l'issue arrive après coup (événement « envoi »), y compris si la demande elle-même est coupée.
        AtomicBoolean reclame = new AtomicBoolean();
        Future<String> envoi = textes.submit(() -> {
            String r = Coeur.envoyer(corps, cite);
            if (!reclame.compareAndSet(false, true)) {
                try { execution.execute(() -> finirEnvoiTardif(r, texte, destinataire)); }
                catch (java.util.concurrent.RejectedExecutionException ignored) { /* activité fermée : le fil se relira */ }
            }
            return r;
        });
        try {
            return messageEnvoye(envoi.get(ATTENTE_ENVOI_MS, TimeUnit.MILLISECONDS));
        } catch (java.util.concurrent.TimeoutException e) {
            if (reclame.compareAndSet(false, true)) return new JSONObject().put("attente", true);
            return messageEnvoye(attendre(envoi));
        } catch (InterruptedException e) {
            // la demande a dépassé 30 s (fil des demandes occupé) : le message part quand même, son issue suivra
            reclame.compareAndSet(false, true);
            throw new IllegalStateException("Envoi en cours : son issue s'affichera dans le fil.");
        } catch (java.util.concurrent.ExecutionException e) {
            throw new IllegalStateException("L'envoi a échoué.");
        }
    }

    private static String attendre(Future<String> f) {
        try { return f.get(); } catch (Exception e) { throw new IllegalStateException("L'envoi a échoué."); }
    }

    /** Issue d'un envoi que la page n'a pas attendu : la bulle, ou le texte rendu en « non envoyé » (Réessayer). */
    private void finirEnvoiTardif(String r, String texte, String destinataire) {
        JSONObject e = new JSONObject();
        try {
            JSONObject reponse = Lien.lire(r);
            e.put("type", "envoi").put("destinataire", destinataire);
            if (reponse.optJSONObject("m") == null) {
                e.put("etat", "echec").put("texte", texte).put("message", Lien.quelleErreur(reponse));
            } else {
                JSONObject m = null;
                try { m = messageEnvoye(r).optJSONObject("m"); } catch (Exception ignored) { /* parti : la page relit le fil */ }
                e.put("etat", "envoye").put("m", m);
            }
        } catch (JSONException ignored) {
            return;
        }
        activite.runOnUiThread(() -> activite.transmettre(e));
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
     * propre résolveur de contenu, hors de la WebView, qui n'a donc pas besoin de l'accès aux contenus. 3.0.11, comme
     * la 2.4.1 : choisir ne fait que joindre. La pièce attend dans le champ, la page la montre, et elle part avec le
     * texte tapé ensuite quand on touche Envoyer (envoyerPiece).
     */
    private JSONObject choisirPiece(JSONObject p) {
        if (pieceEnCours.get()) throw new IllegalStateException("Une pièce est en cours d'envoi : attendez qu'elle soit partie.");
        activite.runOnUiThread(activite::ouvrirSelecteurPiece);
        return new JSONObject();
    }

    /** Réponse du sélecteur de document relevée par Principal ; jamais appelé depuis le fil de la page. */
    void piecePrete(Uri uri) {
        if (uri == null) {
            pousserPiece("annulee", "Aucune pièce choisie.");
            return;
        }
        pousserPiece("copie", "Préparation de la pièce…");
        envois.execute(() -> {
            try {
                copierPiece(uri);
                Object piece = pieceJson();
                activite.runOnUiThread(() -> {
                    try { activite.transmettre(new JSONObject().put("type", "piece").put("etat", "choisie").put("piece", piece)); }
                    catch (JSONException ignored) { }
                });
            } catch (Exception e) {
                // « refusee » et non « echec » : la page ne confond pas ce refus avec l'échec de la pièce qui part
                pousserPiece("refusee", messageDe(e, "La pièce n'a pas pu être lue."));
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

    private static String messageDe(Exception e, String defaut) {
        String m = e.getMessage();
        return m == null || m.trim().isEmpty() ? defaut : m;
    }

    private Object pieceJson() throws JSONException {
        File f = pieceFichier;
        if (f == null) return JSONObject.NULL;
        return new JSONObject().put("nom", pieceNom).put("type", pieceMime).put("taille", f.length()).put("enCours", pieceEnCours.get());
    }

    /**
     * Copie privée du document choisi, faite tout de suite (l'accès accordé par le sélecteur ne dure pas), dans un
     * dossier à elle et sous son nom d'origine : le cœur nomme le document d'après le fichier, et la copie unique
     * « piece-williams » de la 3.0.10 faisait recevoir un document sans nom ni extension. Remplace la pièce précédente.
     */
    private void copierPiece(Uri uri) throws IOException {
        String nom = null, mime = null;
        long taille = -1;
        try (Cursor c = activite.getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                nom = c.getString(0);
                if (!c.isNull(1)) taille = c.getLong(1);
            }
        }
        if (taille > MAX_PIECE) throw new IOException("La pièce dépasse 64 Mo.");
        if (pieceEnCours.get()) throw new IOException("Une pièce est en cours d'envoi : attendez qu'elle soit partie.");
        String propre = nomDeFichier(nom);
        String type = activite.getContentResolver().getType(uri);
        if (type != null && !type.isEmpty()) mime = type;
        if (mime == null && propre.lastIndexOf('.') > 0) {
            mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(propre.substring(propre.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT));
        }
        File dossier = new File(new File(activite.getCacheDir(), "pieces"), Long.toString(System.nanoTime()));
        if (!dossier.mkdirs()) throw new IOException("Le dossier d'envoi est indisponible.");
        File cible = new File(dossier, propre);
        boolean ok = false;
        try (InputStream in = activite.getContentResolver().openInputStream(uri);
             OutputStream out = new FileOutputStream(cible)) {
            if (in == null) throw new IOException("La pièce est illisible.");
            byte[] tampon = new byte[65536];
            long total = 0;
            int n;
            while ((n = in.read(tampon)) >= 0) {
                total += n;
                if (total > MAX_PIECE) throw new IOException("La pièce dépasse 64 Mo.");
                out.write(tampon, 0, n);
            }
            ok = true;
        } finally {
            if (!ok) effacer(dossier);
        }
        synchronized (pieceVerrou) {
            if (pieceEnCours.get()) {   // un envoi a commencé pendant la copie : il garde sa pièce
                effacer(dossier);
                throw new IOException("Une pièce est en cours d'envoi : attendez qu'elle soit partie.");
            }
            oublierPiece(null);
            pieceNom = nom == null || nom.trim().isEmpty() ? propre : nom.trim();
            pieceMime = mime == null ? "application/octet-stream" : mime;
            pieceFichier = cible;
        }
    }

    /** Le nom d'origine, accents compris ; seuls les caractères interdits dans un nom de fichier sont remplacés. */
    static String nomDeFichier(String nom) {
        String s = nom == null ? "" : nom.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        while (s.startsWith(".")) s = s.substring(1);
        if (s.isEmpty()) s = "piece";
        // 180 octets au plus (UTF-8) : le système en accepte 255, un nom en caractères non latins dépassait à 120 signes
        if (s.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 180) {
            int p = s.lastIndexOf('.');
            String ext = p > 0 && s.length() - p <= 12 ? s.substring(p) : "", base = s.substring(0, s.length() - ext.length());
            while (base.length() > 1 && (base + ext).getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 180) {
                base = base.substring(0, base.length() - Character.charCount(base.codePointBefore(base.length())));
            }
            s = base + ext;
        }
        return s;
    }

    /**
     * 3.0.11 : envoie la pièce choisie avec le texte tapé et la citation en cours. Le téléversement passe sur son
     * propre fil : la 3.0.10 le faisait sur celui des demandes de la page, qui attendaient alors jusqu'à 30 s chacune
     * (page figée, puis « La demande n'a pas abouti »). L'issue arrive par l'événement « piece ».
     */
    private JSONObject envoyerPiece(JSONObject p) throws JSONException {
        verifierEnvoi();
        String destinataire = p.optString("destinataire", "techlead");
        if (!destinataire.matches("techlead|agy|note|kevin|releve|garde|prime|session-[a-z0-9-]+")) {
            throw new IllegalStateException("Destinataire inconnu.");
        }
        JSONObject citation = p.optJSONObject("citation");
        String cite = citation != null ? citation.optString("id") : "";
        String legende = Emotion.composer(prefixe(destinataire), p.optString("texte").trim(), emotionActive());
        File f;
        String mime;
        synchronized (pieceVerrou) {
            f = pieceFichier;
            mime = pieceMime;
            if (f == null || !f.isFile()) throw new IllegalStateException("Aucune pièce choisie.");
            if (!pieceEnCours.compareAndSet(false, true)) throw new IllegalStateException("La pièce est déjà en cours d'envoi.");
        }
        envois.execute(() -> {
            String r;
            byte[] vignette = faireVignette(f, mime);
            try {
                r = Coeur.envoyerFichier(f.getPath(), mime, legende, cite);
            } catch (Exception e) {
                r = Lien.erreur(messageDe(e, "L'envoi de la pièce a échoué.")).toString();
            }
            String reponse = r;
            try {
                execution.execute(() -> finirPiece(f, reponse, vignette));
            } catch (java.util.concurrent.RejectedExecutionException e) {
                pieceEnCours.set(false);   // l'activité est fermée : rien à montrer
            }
        });
        return new JSONObject().put("enCours", true);
    }

    /** Sur le fil des messages (bruts) : la bulle envoyée, ou l'échec ; après un échec la pièce reste jointe. */
    private void finirPiece(File f, String r, byte[] vignette) {
        try {
            JSONObject reponse = Lien.lire(r);
            if (reponse.optJSONObject("m") == null) {
                pousserPiece("echec", Lien.quelleErreur(reponse));
                return;
            }
            garderVignette(reponse.optJSONObject("m").optString("id"), vignette);
            oublierPiece(f);
            JSONObject m = null;
            try { m = messageEnvoye(r).optJSONObject("m"); } catch (Exception ignored) { /* partie : la page relit le fil */ }
            pousserPieceEnvoyee(m);
        } catch (Exception e) {
            pousserPiece("echec", messageDe(e, "L'envoi de la pièce a échoué."));
        } finally {
            pieceEnCours.set(false);
        }
    }

    /**
     * 3.0.11 : le cœur n'attache aucune vignette aux images et vidéos envoyées d'ici, et la galerie les montrait en
     * simple icône. Celle-ci est faite à l'envoi (192 px au plus, sens de la photo respecté) et gardée sur le téléphone.
     */
    private static byte[] faireVignette(File f, String mime) {
        try {
            android.graphics.Bitmap b = null;
            if (mime.startsWith("image/")) {
                android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                android.graphics.BitmapFactory.decodeFile(f.getPath(), o);
                int cote = Math.max(o.outWidth, o.outHeight), echantillon = 1;
                while (cote / (echantillon * 2) >= 192) echantillon *= 2;
                o = new android.graphics.BitmapFactory.Options();
                o.inSampleSize = echantillon;
                b = android.graphics.BitmapFactory.decodeFile(f.getPath(), o);
                int sens = new android.media.ExifInterface(f.getPath()).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1);
                int degres = sens == 6 ? 90 : sens == 3 ? 180 : sens == 8 ? 270 : 0;
                if (b != null && degres != 0) {
                    android.graphics.Matrix m = new android.graphics.Matrix();
                    m.postRotate(degres);
                    b = android.graphics.Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
                }
            } else if (mime.startsWith("video/")) {
                android.media.MediaMetadataRetriever lecteur = new android.media.MediaMetadataRetriever();
                try {
                    lecteur.setDataSource(f.getPath());
                    b = lecteur.getFrameAtTime(0);
                } finally {
                    lecteur.release();
                }
            }
            if (b == null) return null;
            float k = 192f / Math.max(b.getWidth(), b.getHeight());
            if (k < 1) b = android.graphics.Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * k)), Math.max(1, Math.round(b.getHeight() * k)), true);
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 75, out);
            return out.toByteArray();
        } catch (Exception | OutOfMemoryError e) {
            return null;   // sans vignette, la galerie garde l'icône du type
        }
    }

    private File fichierVignette(String id) {
        return id != null && id.matches("[A-Za-z0-9]{1,64}") ? new File(new File(activite.getFilesDir(), "vignettes"), id + ".jpg") : null;
    }

    private void garderVignette(String id, byte[] vignette) {
        File f = fichierVignette(id);
        if (f == null || vignette == null) return;
        //noinspection ResultOfMethodCallIgnored
        f.getParentFile().mkdirs();
        try (OutputStream out = new FileOutputStream(f)) { out.write(vignette); } catch (IOException ignored) { }
        // 400 vignettes au plus (6 Ko chacune) : les plus anciennes partent
        File[] toutes = f.getParentFile().listFiles();
        if (toutes != null && toutes.length > 400) {
            java.util.Arrays.sort(toutes, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
            //noinspection ResultOfMethodCallIgnored
            for (int i = 0; i < toutes.length - 400; i++) toutes[i].delete();
        }
    }

    /** Efface la copie de la pièce jointe (f : seulement si c'est encore elle). */
    private void oublierPiece(File f) {
        File actuelle = pieceFichier;
        if (actuelle == null || (f != null && !f.equals(actuelle))) return;
        pieceFichier = null;
        effacer(actuelle.getParentFile());
    }

    private static void effacer(File f) {
        if (f == null || !f.exists()) return;
        File[] dedans = f.listFiles();
        if (dedans != null) for (File x : dedans) effacer(x);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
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
        // comme la 2.4.1 : un vocal ou un autocollant part seul, sans préfixe ni commentaire (la page le dit)
        String type = brut.optString("type", "texte");
        if ("audio".equals(type) || "sticker".equals(type)) prefixe = "";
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
        if (!nom.equals("destinataire") && !nom.equals("numero_appairage") && !nom.equals("garde_envois") && !nom.equals("emotion") && !nom.equals("envois_echec") && !nom.startsWith("brouillon_")) throw new IllegalStateException("Préférence inconnue.");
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

    /**
     * 3.0.11 : les vignettes que WhatsApp joint aux images, vidéos, autocollants et documents (champ « vignette » du
     * fil, en base64), pour la galerie des Médias ; 60 par demande au plus. Lues dans le fil déjà chargé, sans réseau :
     * une pièce trop ancienne pour être encore téléchargée garde ainsi son aperçu.
     */
    private JSONObject vignettes(JSONObject p) throws JSONException {
        JSONArray ids = p.optJSONArray("ids");
        JSONObject out = new JSONObject();
        for (int i = 0; ids != null && i < ids.length() && i < 60; i++) {
            JSONObject j = bruts.get(ids.optString(i));
            Object v = j == null ? null : j.opt("vignette");
            if (!(v instanceof String) || ((String) v).isEmpty()) v = vignetteGardee(ids.optString(i));
            if (!(v instanceof String) || ((String) v).isEmpty() || ((String) v).length() > 600_000) continue;
            String b = (String) v;
            String type = b.startsWith("iVBOR") ? "png" : b.startsWith("UklGR") ? "webp" : b.startsWith("R0lG") ? "gif" : "jpeg";
            out.put(ids.optString(i), "data:image/" + type + ";base64," + b);
        }
        return new JSONObject().put("vignettes", out);
    }

    /** La vignette faite à l'envoi d'une pièce partie d'ici, en base64, ou null. */
    private String vignetteGardee(String id) {
        File f = fichierVignette(id);
        if (f == null || !f.isFile() || f.length() > 400_000) return null;
        try (InputStream in = new FileInputStream(f)) {
            byte[] b = new byte[(int) f.length()];
            int lu = 0, n;
            while (lu < b.length && (n = in.read(b, lu, b.length - lu)) > 0) lu += n;
            return android.util.Base64.encodeToString(b, 0, lu, android.util.Base64.NO_WRAP);
        } catch (IOException e) {
            return null;
        }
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
        numeroCode = numero;
        renouvellements = 0;
        return demanderCode();
    }

    private JSONObject demanderCode() throws JSONException {
        activite.runOnUiThread(() -> Liaison.lancer(activite, Liaison.APPAIRAGE));
        JSONObject r = Lien.lire(Coeur.appairer(numeroCode));
        codeCoupe = false;
        if (r.optString("code").isEmpty()) {
            codeExpire = 0;
            activite.runOnUiThread(() -> Liaison.arreter(activite));
        } else codeExpire = r.optLong("expire", System.currentTimeMillis() + 160_000L);
        return r;
    }

    /**
     * Comme la 2.4.1 : un code qui arrive à expiration sans avoir été saisi est remplacé, six fois au plus. Sans geste
     * (la page le demande seule), donc seulement pour un code déjà obtenu d'un geste, dans ses quinze dernières
     * secondes ou après une coupure annoncée par le cœur.
     */
    private JSONObject renouvelerCode() throws JSONException {
        long reste = codeExpire - System.currentTimeMillis();
        if (lien.rejeu() || codeExpire == 0 || lien.appaire() || (reste > 15_000 && !codeCoupe)) {
            throw new IllegalStateException("Aucun code à renouveler.");
        }
        if (renouvellements >= 6) {
            codeExpire = 0;
            activite.runOnUiThread(() -> Liaison.arreter(activite));
            throw new IllegalStateException("Le code a été renouvelé plusieurs fois sans être saisi.");
        }
        renouvellements++;
        return demanderCode();
    }

    /** « Copier le code et ouvrir WhatsApp » (2.4.1) : le code dans le presse-papiers, puis WhatsApp. */
    private JSONObject ouvrirWhatsapp(JSONObject p) {
        String code = p.optString("code").replaceAll("[^A-Za-z0-9]", "");
        if (!code.matches("[A-Za-z0-9]{4,12}")) throw new IllegalStateException("Aucun code à copier.");
        PackageManager pm = activite.getPackageManager();
        Intent wa = pm.getLaunchIntentForPackage("com.whatsapp");
        if (wa == null) wa = pm.getLaunchIntentForPackage("com.whatsapp.w4b");
        final Intent ouvrir = wa;
        activite.runOnUiThread(() -> {
            ClipboardManager c = activite.getSystemService(ClipboardManager.class);
            if (c != null) c.setPrimaryClip(ClipData.newPlainText("Code Williams", code));
            if (ouvrir != null) activite.startActivity(ouvrir);
        });
        if (wa == null) throw new IllegalStateException("Code copié, mais WhatsApp n'est pas installé sur ce téléphone.");
        return new JSONObject();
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
        etapeLien = "Demande envoyée à " + Vues.heure(attenteLien) + ". Le poste répond en général en moins d'une minute.";
        return r;
    }

    /** « Rafraîchir » sans liaison directe : « faucon json », et le répondeur du poste renvoie son relevé. */
    private JSONObject demanderReleve() throws JSONException {
        verifierEnvoi();
        JSONObject r = messageEnvoye(Coeur.envoyer("faucon json", ""));
        demandeReleve = System.currentTimeMillis();
        return r;
    }

    /**
     * Une route de la passerelle, sans attendre : la page reçoit la réponse par l'événement « posteReponse » (son
     * jeton, le code HTTP, la réponse). Une action réussie relance un relevé, comme la 2.4.1 (sonderBientot).
     */
    private JSONObject appelPoste(JSONObject p, boolean action) throws JSONException {
        String chemin = p.optString("chemin"), jeton = p.optString("jeton");
        if (!jeton.matches("[a-z0-9]{1,24}")) throw new IllegalStateException("Demande au poste mal formée.");
        if (action ? !ACTIONS.contains(chemin) : !LECTURES.matcher(chemin).matches()) {
            throw new IllegalStateException("Cette demande au poste n'est pas permise.");
        }
        if (lien.rejeu()) throw new IllegalStateException("Mode essai : aucune demande ne part vers le poste.");
        if (!direct.appaire()) throw new IllegalStateException("Le poste n'est pas lié en direct.");
        JSONObject corps = action ? p.optJSONObject("corps") : null;
        if (action && corps == null) corps = new JSONObject();
        final JSONObject envoi = corps;
        activite.runOnUiThread(() -> direct.appeler(action ? "POST" : "GET", chemin, envoi, (code, r) -> {
            try {
                if (code == 200 && r != null && chemin.matches("/api/stats/(day|range).*")) {
                    statsBrutes = new JSONObject(r.toString()).put("_nom", chemin.startsWith("/api/stats/day")
                            ? "faucon-journee-" + chemin.substring(chemin.indexOf('=') + 1) + ".csv"
                            : "faucon-periode-" + new SimpleDateFormat("yyyy-MM-dd", Locale.FRANCE).format(new Date()) + ".csv");
                }
                activite.transmettre(new JSONObject().put("type", "posteReponse").put("jeton", jeton).put("code", code)
                        .put("r", r != null ? r : new JSONObject()).put("forme", forme(chemin, code, r)));
            } catch (JSONException ignored) { }
            if (action && code == 200) rafraichirPoste();
        }));
        return new JSONObject().put("jeton", jeton);
    }

    /** Les statistiques mises en forme comme la 2.4.1 les affichait (StatutPc), à côté de la réponse brute. */
    private static Object forme(String chemin, int code, JSONObject r) {
        if (code != 200 || r == null || r.has("erreur")) return JSONObject.NULL;
        try {
            if (chemin.startsWith("/api/stats/day")) return StatutPc.jour(r);
            if (chemin.startsWith("/api/stats/range")) return StatutPc.periode(r);
            if (chemin.startsWith("/api/stats/calendrier")) return StatutPc.calendrier(r);
            if (chemin.equals("/api/stats/bilan")) {
                return new JSONObject().put("bilan", StatutPc.bilan(r)).put("resume", StatutPc.resumeStats(r.optJSONObject("summary")));
            }
        } catch (JSONException | RuntimeException e) {
            return JSONObject.NULL;
        }
        return JSONObject.NULL;
    }

    /** Les dernières statistiques lues (journée ou période), en CSV comme Faucon PC les exporte. */
    private JSONObject exporterStats(JSONObject p) {
        JSONObject d = statsBrutes;
        JSONObject series = d != null ? d.optJSONObject("series") : null;
        JSONArray t = series != null ? series.optJSONArray("t") : null;
        if (t == null || t.length() == 0) throw new IllegalStateException("Rien à exporter pour cette période.");
        String texte = StatutPc.csv(d, java.util.TimeZone.getDefault()), nom = d.optString("_nom", "faucon.csv");
        activite.runOnUiThread(() -> activite.exporter(texte, "text/csv", nom));
        return new JSONObject();
    }

    private JSONObject oublierPoste() throws JSONException {
        verifierEnvoi();
        activite.runOnUiThread(() -> { direct.oublier(); rafraichirPoste(); });
        return messageEnvoye(Coeur.envoyer("faucon oublier", ""));
    }

    /** Fil principal. La page relit ensuite par requete(), qui passe derrière ce qui est mis en file ici. */
    void evenement(JSONObject e) {
        String type = e.optString("type");
        if ("appairage_echec".equals(type)) {
            String raison = e.optString("raison");
            if ("expire".equals(raison) || "coupure".equals(raison)) codeCoupe = true; else codeExpire = 0;
        }
        if ("appaire".equals(type)) codeExpire = 0;
        if ("deconnecte".equals(type)) {
            execution.execute(() -> { bruts.clear(); equipage.vider(); });
            Apercu.effacerTout(activite);   // comme la 2.4.1 : plus rien de la conversation ne reste sur le téléphone
            effacer(new File(activite.getFilesDir(), "vignettes"));   // 3.0.11 : vignettes des pièces envoyées d'ici
            prefs.edit().remove("envois_echec").apply();
            posteConnu = null;
            apercuPc = null;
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
            if (j != null && attenteLien > 0 && j.optLong("ts") >= attenteLien - 5_000) lienRecu(j);
        }
        if ("historique".equals(type)) {
            execution.execute(() -> {
                try { messages(new JSONObject().put("avant", 0).put("limite", 300)); }
                catch (Exception ignored) { }
            });
        }
        activite.transmettre(e);
    }

    /**
     * 3.0.10 : tout le fil gardé ici est affiché ; le téléphone de Kevin envoie les 100 messages qui précèdent le plus
     * ancien (Coeur.historique, comme Conversation.chargerAnciens de la 2.4.1). La réponse arrive en évènement
     * « historique » ({ nombre }), ou jamais si le téléphone est éteint.
     */
    private JSONObject historique() throws JSONException {
        if (lien.rejeu()) throw new IllegalStateException("Mode essai : le téléphone n'est pas sollicité.");
        return Lien.lire(Coeur.historique(100));
    }

    /** Pendant l'attente seulement : le code « Faucon lien » du poste, ou son refus (Tailscale, passerelle). */
    private void lienRecu(JSONObject j) {
        String[] l = Direct.lireLien(j.optString("texte"));
        if (l == null) {
            Agents.Msg m = Agents.seul(j);
            if (!m.humain() && (m.corps.contains("Tailscale") || m.corps.contains("passerelle"))) {
                attenteLien = 0;
                etapeLien = "Le poste répond : " + StatutPc.txt(m.corps, 300);
                signalerPoste();
            }
            return;
        }
        attenteLien = 0;
        etapeLien = "Code reçu. Liaison avec " + l[0] + "...";
        signalerPoste();
        direct.appairer(l, (code, r) -> {
            if (code == 200) etapeLien = "Liaison faite avec " + direct.nomPc() + ". Le poste est suivi en direct.";
            else if (code == 0) etapeLien = "Le poste n'a pas pu être joint : " + Lien.quelleErreur(r) + ".";
            else etapeLien = "Le poste refuse la liaison (" + code + ") : " + Lien.quelleErreur(r) + ".";
            rafraichirPoste();
        });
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
        JSONObject out = connu == null ? posteVide() : new JSONObject(connu.toString());
        long d = demandeReleve;
        return out.put("liaison", liaison()).put("demande", d).put("maintenant", System.currentTimeMillis());
    }

    private JSONObject liaison() throws JSONException {
        long a = attenteLien;
        if (a > 0 && System.currentTimeMillis() - a > ATTENTE_LIEN) {
            attenteLien = a = 0;
            etapeLien = "Pas de réponse du poste en trois minutes : le répondeur est peut-être arrêté.";
        }
        return new JSONObject().put("appaire", direct.appaire()).put("repond", direct.repond()).put("nom", direct.nomPc())
                .put("detail", Direct.detail()).put("permanent", lien.permanent()).put("attente", a > 0)
                .put("etape", etapeLien);
    }

    /** Fil réseau seulement. */
    private JSONObject releverPoste() throws Exception {
        JSONObject out = posteVide();
        try {
            if (direct.appaire()) {
                JSONObject brut = appelDirect("GET", "/api/status", null);
                double maintenant = System.currentTimeMillis() / 1000.0;
                JSONObject pc = StatutPc.releve(brut, maintenant);
                dernierStatut = brut;
                remplirPoste(out, pc, true);
                out.put("reglages", brut.optJSONObject("settings") != null ? brut.optJSONObject("settings") : JSONObject.NULL);
                long ms = System.currentTimeMillis();
                out.put("genere", (long) maintenant).put("recu", ms);
                if (ms - apercuEcrit > 60_000L) {   // le dernier relevé direct reste lisible hors liaison, gardé chaque minute
                    JSONObject doc = new JSONObject().put("faucon", 1).put("genere", (long) maintenant).put("pc", pc);
                    Apercu.ecrirePc(activite, ms, doc);
                    apercuPc = new JSONObject().put("ts", ms).put("doc", doc);
                    apercuEcrit = ms;
                }
                return out;
            }
        } catch (Exception ignored) {
            out.put("erreurDirect", "Le poste lié ne répond pas.");
        }
        try {
            JSONObject[] trouve = dernierReleveWhatsapp();
            JSONObject doc = trouve != null ? trouve[0] : null;
            long recu = trouve != null ? trouve[1].optLong("ts") : 0;
            JSONObject env = apercuPc;
            boolean apercu = false;
            if (env != null && (doc == null || doc.optJSONObject("pc") == null || env.optLong("ts") > recu)) {
                doc = env.optJSONObject("doc");
                recu = env.optLong("ts");
                apercu = true;
            }
            JSONObject pc = doc != null ? doc.optJSONObject("pc") : null;
            if (pc != null) {
                dernierStatut = doc;
                remplirPoste(out, pc, false);
                out.put("mode", apercu ? "apercu" : "whatsapp").put("genere", doc.optLong("genere", 0)).put("recu", recu);
                if (!apercu) {
                    long d = demandeReleve;
                    if (d > 0 && recu >= d - 5_000) demandeReleve = 0;
                    JSONObject vu = apercuPc;
                    if (vu == null || recu > vu.optLong("ts")) {
                        Apercu.ecrirePc(activite, recu, doc);
                        apercuPc = new JSONObject().put("ts", recu).put("doc", doc);
                    }
                }
            }
        } catch (Exception e) {
            out.put("erreurDirect", "Le dernier relevé n'a pas pu être lu.");
        }
        return out;
    }

    /** Un poste dont rien n'est connu : pas de relevé, et aucune valeur inventée (3.0.10). */
    private JSONObject posteVide() throws JSONException {
        JSONObject systeme = new JSONObject().put("batterie", JSONObject.NULL).put("reseau", "Non relié")
                .put("memoire", JSONObject.NULL).put("processeur", JSONObject.NULL).put("stockage", JSONObject.NULL)
                .put("uptime", "inconnue");
        return new JSONObject().put("relie", false).put("mode", "aucun").put("systeme", systeme).put("pc", JSONObject.NULL)
                .put("genere", 0).put("recu", 0).put("reglages", JSONObject.NULL)
                // commandes de la maquette gardées en attendant la décision de Kevin (la passerelle ne les offre pas)
                .put("fichiers", new JSONArray()).put("commandes", new JSONObject().put("volume", 0).put("luminosite", 100))
                .put("seuils", new JSONObject().put("processeur", 85).put("memoire", 85).put("stockage", 90))
                .put("appareils", new JSONArray().put(new JSONObject().put("id", "telephone").put("nom", "Ce téléphone")
                        .put("date", "maintenant").put("actuel", true)))
                .put("liaison", liaison());
    }

    /** Le relevé entier (pc) pour la page, et un résumé (systeme) pour l'Accueil et les Agents. */
    private void remplirPoste(JSONObject out, JSONObject pc, boolean enDirect) throws JSONException {
        JSONObject mem = pc.optJSONObject("memoire");
        Double charge = StatutPc.num(mem, "charge"), occupee = StatutPc.num(mem, "occupee"), totale = StatutPc.num(mem, "totale");
        Double cpu = StatutPc.num(pc, "processeur");
        JSONObject sante = pc.optJSONObject("sante"), batterie = sante != null ? sante.optJSONObject("batterie") : null;
        Double niveauBatterie = StatutPc.num(batterie, "charge");
        Double allume = StatutPc.num(pc, "allume_depuis");
        String uptime = allume != null ? Agents.dureeCourt((long) (allume * 1000)) : "inconnue";
        JSONObject systeme = new JSONObject().put("batterie", nombre(niveauBatterie)).put("reseau", enDirect ? "Tailscale" : "WhatsApp")
                .put("memoire", nombre(charge)).put("processeur", nombre(cpu)).put("uptime", uptime);
        if (occupee != null && totale != null) systeme.put("memoireDetail", PcTexte.go(occupee) + " / " + PcTexte.go(totale));
        out.put("systeme", systeme).put("relie", true).put("mode", enDirect ? "direct" : "whatsapp").put("pc", pc);
    }

    private static Object nombre(Double n) {
        if (n == null || Double.isNaN(n) || Double.isInfinite(n)) return JSONObject.NULL;
        return Math.round(n * 10) / 10.0;
    }

    /** Le dernier relevé reçu dans la conversation : { document, message qui le porte }, ou null. */
    private JSONObject[] dernierReleveWhatsapp() throws Exception {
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
            // décodé d'un seul tenant : coupé par morceaux, un caractère accentué à cheval sur deux lectures se perdait
            java.io.ByteArrayOutputStream octets = new java.io.ByteArrayOutputStream();
            try (InputStream in = new FileInputStream(f)) {
                byte[] b = new byte[16384]; int n;
                while ((n = in.read(b)) > 0) octets.write(b, 0, n);
            }
            return new JSONObject[]{new JSONObject(new String(octets.toByteArray(), StandardCharsets.UTF_8)), j};
        }
        return null;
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
        envois.shutdown();   // un téléversement commencé va à son terme
        textes.shutdown();
    }
}
