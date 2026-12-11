package pc.faucon.mobile;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

import pc.faucon.coeur.Coeur;

/**
 * L'onglet « PC » : l'en-tête (heure de la photo, son âge, « Rafraîchir ») et, dessous, les écrans natifs de
 * VuePc. Rafraîchir envoie « faucon json » dans la conversation ; le répondeur du PC répond par un document
 * faucon-donnees-*.json, que l'onglet télécharge, lit et affiche. Ces deux messages ne paraissent pas dans le fil.
 *
 * Liaison directe (LiaisonDirecte, par Tailscale) : tant que l'onglet est visible et que le PC répond, il lit
 * /api/status toutes les 5 s et porte des boutons d'action. Toute action qui arrête, ferme ou supprime demande
 * d'abord une confirmation qui nomme sa cible, puis affiche le message rendu par le PC. Sans réponse du PC,
 * l'onglet garde la dernière photo et « Rafraîchir » repasse par WhatsApp.
 */
final class OngletPc {
    private static final long BOUTON = 60_000L, SILENCE = 120_000L, INTERVALLE = 5_000L, ATTENTE_LIEN = 180_000L,
            POULS = 30_000L;
    private static final int MAX_DONNEES = 8 << 20;

    private final Context c;
    private final Lien lien;
    private final Conversation conversation;
    final LinearLayout vue;
    private final TextView photo, age, info;
    private final LogoFaucon faucon;
    private final View oeil;
    private final Button rafraichir;
    private final ScrollView defile;
    private final TextView vide;
    private final Handler minuterie = new Handler(Looper.getMainLooper());
    private final Runnable maj = this::tic;
    Runnable surChangementRafraichissement;

    private final LiaisonDirecte direct;
    private final TextView etatDirect;
    private final Button boutonDirect;
    private final View rangPanneaux;
    private final Runnable sonde = this::sonder, finAttenteLien = this::finAttenteLien, pouls = this::pouls;
    private boolean visibleOnglet, premierPlan, sondage;
    /** demande « faucon lien » envoyée à (ms), réponse attendue ; 0 sinon */
    private long attenteLien;
    private AlertDialog dialogueLien;
    /** dernier relevé direct affiché, et la réponse brute qui l'a donné (pour retrouver un groupe) */
    private JSONObject releveDirect, statutDirect;

    /** heure de la photo affichée (s), instant du message qui l'a portée (ms), demande en cours (ms) */
    private long genere = -1, tsDonnees = -1, demande;
    private String enCours;
    private boolean envoi, dernierRafraichissement;
    private int generation;
    private JSONObject precedentPc;

    OngletPc(Context c, Lien lien, Conversation conversation) {
        this.c = c;
        this.lien = lien;
        this.conversation = conversation;
        direct = LiaisonDirecte.de(c);
        int dp16 = Jetons.dp(c, 16);
        vue = new LinearLayout(c);
        vue.setOrientation(LinearLayout.VERTICAL);

        LinearLayout tete = new LinearLayout(c);
        tete.setOrientation(LinearLayout.VERTICAL);
        tete.setPadding(dp16, Jetons.dp(c, 12), dp16, Jetons.dp(c, 12));

        LinearLayout rang = new LinearLayout(c);
        rang.setOrientation(LinearLayout.HORIZONTAL);
        rang.setGravity(Gravity.CENTER_VERTICAL);
        faucon = new LogoFaucon(c);
        LinearLayout.LayoutParams lf = new LinearLayout.LayoutParams(Jetons.dp(c, 28), Jetons.dp(c, 28));
        lf.setMarginEnd(Jetons.dp(c, 8));
        rang.addView(faucon, lf);
        TextView titre = Vues.titre(c, 20, Jetons.ENCRE);
        titre.setText("État du PC");
        rang.addView(titre, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        rafraichir = Vues.bouton(c, "Rafraîchir", true);
        rafraichir.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            demander();
        });
        rang.addView(rafraichir);
        tete.addView(rang);

        LinearLayout ligne = new LinearLayout(c);
        ligne.setOrientation(LinearLayout.HORIZONTAL);
        ligne.setGravity(Gravity.CENTER_VERTICAL);
        oeil = new View(c);
        oeil.setBackground(c.getDrawable(R.drawable.oeil));
        oeil.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        oeil.setVisibility(View.GONE);
        LinearLayout.LayoutParams lo = new LinearLayout.LayoutParams(Jetons.dp(c, 16), Jetons.dp(c, 16));
        lo.setMarginEnd(Jetons.dp(c, 8));
        ligne.addView(oeil, lo);
        photo = Vues.titre(c, 15, Jetons.ENCRE);
        photo.setFontFeatureSettings("tnum");
        ligne.addView(photo);
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        ll.topMargin = Jetons.dp(c, 8);
        tete.addView(ligne, ll);

        age = Vues.texte(c, 13, Jetons.ENCRE2);
        age.setFontFeatureSettings("tnum");
        tete.addView(age);

        info = Vues.texte(c, 13, Jetons.ENCRE2);
        Vues.interligne(info, 4);
        info.setVisibility(View.GONE);
        LinearLayout.LayoutParams li = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        li.topMargin = Jetons.dp(c, 8);
        tete.addView(info, li);

        // connexion permanente : le service de premier plan qui garde Faucon relié pour les notifications
        Switch permanent = new Switch(c);
        permanent.setText("Rester connecté pour les notifications");
        permanent.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14);
        permanent.setTextColor(Jetons.ENCRE2);
        permanent.setTypeface(Vues.NORMAL);
        permanent.setMinHeight(Jetons.dp(c, 48));
        permanent.setChecked(lien.permanent());
        permanent.setOnCheckedChangeListener((b, oui) -> lien.permanent(oui));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Jetons.dp(c, 4);
        tete.addView(permanent, lp);

        LinearLayout rangDirect = new LinearLayout(c);
        rangDirect.setOrientation(LinearLayout.HORIZONTAL);
        rangDirect.setGravity(Gravity.CENTER_VERTICAL);
        etatDirect = Vues.texte(c, 13, Jetons.ENCRE2);
        rangDirect.addView(etatDirect, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        boutonDirect = Vues.lien(c, "Liaison directe");
        boutonDirect.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            if (direct.appaire()) confirmerOubli();
            else ouvrirLiaison();
        });
        rangDirect.addView(boutonDirect);
        tete.addView(rangDirect);

        // panneaux de la liaison directe : chacun ne sonde le PC que tant qu'il est ouvert
        LinearLayout panneaux = new LinearLayout(c);
        panneaux.setOrientation(LinearLayout.HORIZONTAL);
        panneaux.addView(lienPanneau("Traitements", () -> new Panneaux.Traitements(c, direct).ouvrir()));
        panneaux.addView(lienPanneau("Nettoyage", () -> new Panneaux.Nettoyage(c, direct).ouvrir()));
        panneaux.addView(lienPanneau("Statistiques", () -> new Panneaux.Stats(c, direct).ouvrir()));
        panneaux.addView(lienPanneau("Réglages du PC", () -> new Panneaux.Reglages(c, direct).ouvrir()));
        android.widget.HorizontalScrollView glisse = new android.widget.HorizontalScrollView(c);
        glisse.setHorizontalScrollBarEnabled(false);
        glisse.addView(panneaux);
        rangPanneaux = glisse;
        rangPanneaux.setVisibility(View.GONE);
        tete.addView(rangPanneaux);
        vue.addView(tete);

        View filet = new View(c);
        filet.setBackgroundColor(Jetons.FILET);
        vue.addView(filet, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Jetons.dp(c, 1))));

        defile = new ScrollView(c);
        defile.setFillViewport(true);
        vide = Vues.texte(c, 15, Jetons.ENCRE2);
        Vues.interligne(vide, 6);
        vide.setPadding(Jetons.dp(c, 24), Jetons.dp(c, 24), Jetons.dp(c, 24), Jetons.dp(c, 24));
        vide.setText("Aucune photo du PC pour l'instant.\n\nTouche « Rafraîchir » : Faucon envoie « faucon json » dans ta"
                + " conversation, et le répondeur du PC renvoie ses données, en général en moins d'une minute."
                + " Cet échange technique ne paraît pas dans le fil.");
        defile.addView(vide);
        TirerPourRafraichir tirage = new TirerPourRafraichir(c, defile, this::demanderDepuisGeste);
        vue.addView(tirage, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        direct.surChangement = this::majDirect;
        majDirect();
        direct.charger(() -> {
            majDirect();
            sonderBientot(0);
        });
        tic();
    }

    /** Après une déconnexion : plus de photo, plus de demande. */
    void vider() {
        generation++;
        releveDirect = statutDirect = null;
        genere = -1;
        tsDonnees = -1;
        demande = 0;
        envoi = false;
        enCours = null;
        precedentPc = null;
        minuterie.removeCallbacks(maj);
        defile.removeAllViews();
        defile.addView(vide);
        oeil.setVisibility(View.GONE);
        info.setVisibility(View.GONE);
        tic();
        Apercu.effacerPc(c);
    }

    /** Ouverture instantanée : restaure le dernier relevé du PC gardé localement. */
    void restaurerApercu() {
        if (tsDonnees >= 0) return;
        final int gen = generation;
        Apercu.lirePc(c, etat -> {
            if (gen != generation || tsDonnees >= 0 || etat == null) return;
            long ts = etat.optLong("ts", -1);
            JSONObject doc = etat.optJSONObject("doc");
            if (ts >= 0 && doc != null) afficher(doc, ts, true);
        });
    }

    /** Au démarrage : la dernière photo du PC déjà reçue (le document est gardé, media() le rend sans réseau). */
    void chercher(List<Agents.Msg> fil) {
        for (int i = fil.size() - 1; i >= 0; i--) {
            if (Agents.donneesPc(fil.get(i).j)) {
                donnees(fil.get(i).j);
                return;
            }
        }
    }

    /** Un document faucon-donnees-*.json plus récent que la photo affichée : téléchargé, lu, affiché. */
    void donnees(JSONObject j) {
        lienRecu(j);
        if (j == null || !Agents.donneesPc(j)) return;
        String id = j.optString("id", "");
        long ts = j.optLong("ts", 0);
        if (id.isEmpty() || ts <= tsDonnees || id.equals(enCours)) return;
        enCours = id;
        final int gen = generation;
        lien.action(() -> lireDonnees(id), doc -> {
            if (id.equals(enCours)) enCours = null;
            if (gen == generation && ts > tsDonnees) afficher(doc, ts);
        });
    }

    /** Sur l'exécuteur : media(id), puis le contenu du fichier (8 Mo au plus). */
    private static String lireDonnees(String id) throws IOException {
        String r = Coeur.media(id);
        String chemin;
        try {
            chemin = new JSONObject(r).optString("chemin", "");
        } catch (org.json.JSONException e) {
            return r;
        }
        if (chemin.isEmpty()) return r;
        try (InputStream in = new FileInputStream(new File(chemin))) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[32 * 1024];
            int n;
            while ((n = in.read(b)) > 0) {
                out.write(b, 0, n);
                if (out.size() > MAX_DONNEES) throw new IOException("données du PC trop lourdes");
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private void afficher(JSONObject doc, long ts) {
        afficher(doc, ts, false);
    }

    private void afficher(JSONObject doc, long ts, boolean apercu) {
        JSONObject pc = doc.optJSONObject("pc");
        if (doc.has("erreur") || doc.optInt("faucon", 0) != 1 || pc == null) {
            if (!apercu) {
                String e = doc.has("erreur") ? Lien.quelleErreur(doc) : "format inconnu";
                montrerInfo("Les données du PC n'ont pas pu être lues : " + e + ".", Jetons.CRITIQUE);
            }
            return;
        }
        if (!apercu && direct.repond() && releveDirect != null) {   // le direct est plus frais
            if (demande > 0 && ts >= demande - 5_000) {
                demande = 0;
                info.setVisibility(View.GONE);
                majEtatLiaison();
            }
            return;
        }
        long g = doc.optLong("genere", 0);
        View corps;
        try {
            corps = VuePc.construire(c, pc, g, precedentPc, !apercu);
        } catch (RuntimeException e) {
            if (!apercu) {
                montrerInfo("Les données du PC sont arrivées, mais leur affichage a échoué.", Jetons.CRITIQUE);
            }
            return;
        }
        boolean nouvelles = !apercu && ts > tsDonnees;
        if (!apercu || precedentPc == null) precedentPc = pc;
        tsDonnees = ts;
        genere = g;
        defile.removeAllViews();
        defile.addView(corps);
        defile.scrollTo(0, 0);
        if (!apercu) Vues.entree(corps);
        oeil(pc);
        if (!apercu && demande > 0 && ts >= demande - 5_000) {   // la réponse attendue est là
            demande = 0;
            info.setVisibility(View.GONE);
            majEtatLiaison();
            vue.performHapticFeedback(Build.VERSION.SDK_INT >= 30
                    ? HapticFeedbackConstants.CONFIRM
                    : HapticFeedbackConstants.VIRTUAL_KEY);
        }
        tic();
        if (nouvelles) Apercu.ecrirePc(c, ts, doc);
    }

    private void oeil(JSONObject pc) {
        JSONObject etat = pc.optJSONObject("etat");
        String niveau = etat != null ? etat.optString("niveau", "ok") : "ok";
        LayerDrawable fond = (LayerDrawable) oeil.getBackground().mutate();
        ((GradientDrawable) fond.findDrawableByLayerId(R.id.pupille)).setColor(Jetons.niveau(niveau));
        oeil.setVisibility(View.VISIBLE);
    }

    /** Tirer vers le bas : même effet que le bouton « Rafraîchir », sans doublonner une demande en cours. */
    private void demanderDepuisGeste() {
        if (direct.repond()) {
            sonderBientot(0);
            return;
        }
        if (rafraichir.isEnabled()) {
            demander();
            return;
        }
        if (demande > 0) {
            montrerInfo("Demande envoyée à " + Vues.heure(demande)
                    + ", le PC répond en général en moins d'une minute.", Jetons.ENCRE2);
        } else if (envoi) {
            montrerInfo("Demande en cours d'envoi au PC...", Jetons.ENCRE2);
        }
        majEtatLiaison();
    }

    /** « Rafraîchir » : le seul envoi du mot faucon, depuis le téléphone, jamais depuis le poste. */
    private void demander() {
        if (direct.repond()) {   // en direct, Rafraîchir relit le PC tout de suite
            sonderBientot(0);
            return;
        }
        envoi = true;
        Vues.activer(rafraichir, false);
        majEtatLiaison();
        final int gen = generation;
        lien.action(() -> Coeur.envoyer("faucon json", ""), r -> {
            if (gen != generation) return;
            envoi = false;
            JSONObject m = r.optJSONObject("m");
            if (m == null) {
                Vues.activer(rafraichir, true);
                majEtatLiaison();
                montrerInfo("La demande n'est pas partie : " + Lien.quelleErreur(r) + ".", Jetons.CRITIQUE);
                return;
            }
            conversation.ajouter(m, false);   // masqué du fil, gardé pour le classement
            demande = System.currentTimeMillis();
            montrerInfo("Demande envoyée à " + Vues.heure(demande)
                    + ", le PC répond en général en moins d'une minute.", Jetons.ENCRE2);
            majEtatLiaison();
            minuterie.removeCallbacks(maj);
            minuterie.postDelayed(maj, BOUTON);
            minuterie.postDelayed(maj, SILENCE);
        });
    }

    private void montrerInfo(String texte, int couleur) {
        info.setText(texte);
        info.setTextColor(couleur);
        info.setVisibility(View.VISIBLE);
    }

    boolean enRafraichissement() {
        return envoi || (demande > 0 && System.currentTimeMillis() - demande < SILENCE);
    }

    /** Logo : direct si le PC répond par Tailscale, WhatsApp seulement si seul WhatsApp est relié, sinon hors ligne. */
    LogoFaucon.Etat etatLiaison() {
        boolean enDirect = direct != null && direct.repond();
        if (!enDirect && !lien.connecte() && !lien.rejeu()) return LogoFaucon.Etat.HORS_LIGNE;
        if (enRafraichissement()) return LogoFaucon.Etat.RAFRAICHISSEMENT;
        return enDirect ? LogoFaucon.Etat.DIRECT : LogoFaucon.Etat.ACTIF;
    }

    void majEtatLiaison() {
        boolean raf = enRafraichissement();
        faucon.definirEtat(etatLiaison());
        if (raf != dernierRafraichissement) {
            dernierRafraichissement = raf;
            if (surChangementRafraichissement != null) surChangementRafraichissement.run();
        }
    }

    /** Toutes les 30 secondes, et aux échéances d'une demande : âge de la photo, bouton, silence du PC. */
    void tic() {
        if (genere > 0 && releveDirect != null && direct.repond()) {
            photo.setText("En direct, relevé à " + Vues.heure(genere * 1000));
            age.setText("Mis à jour toutes les 5 secondes tant que cet onglet est ouvert");
            age.setTextColor(Jetons.ENCRE2);
            age.setVisibility(View.VISIBLE);
        } else if (genere > 0) {
            long ms = genere * 1000;
            photo.setText("Photo du PC à " + Vues.heure(ms));
            age.setText(Vues.date(ms) + ", " + Vues.depuis(ms));
            age.setTextColor(System.currentTimeMillis() - ms > 3_600_000L ? Jetons.OCRE : Jetons.ENCRE2);
            age.setVisibility(View.VISIBLE);
        } else {
            photo.setText("Aucune photo du PC");
            age.setVisibility(View.GONE);
        }
        long ecoule = System.currentTimeMillis() - demande;
        Vues.activer(rafraichir, !envoi && (demande == 0 || ecoule >= BOUTON));
        if (demande > 0 && ecoule >= SILENCE) {
            montrerInfo("Pas de réponse du PC : le répondeur est peut-être arrêté.", Jetons.OCRE);
        }
        majEtatLiaison();
    }

    // ---------------------------------------------------------------- liaison directe : sondage

    /** L'onglet PC est à l'écran (page PC et activité démarrée) : le sondage ne tourne que dans ce cas. */
    void visible(boolean oui) {
        if (oui == visibleOnglet) return;
        visibleOnglet = oui;
        minuterie.removeCallbacks(sonde);
        if (oui) minuterie.post(sonde);
    }

    /** Activité à l'écran : hors de l'onglet PC, /etat toutes les 30 s garde le logo juste (direct ou non). */
    void premierPlan(boolean oui) {
        premierPlan = oui;
        minuterie.removeCallbacks(pouls);
        if (oui) minuterie.post(pouls);
    }

    private void pouls() {
        minuterie.removeCallbacks(pouls);
        if (!premierPlan || !direct.appaire()) return;
        if (!visibleOnglet && !sondage) direct.appeler("GET", "/etat", null, null);   // la réponse met le logo à jour
        minuterie.postDelayed(pouls, POULS);
    }

    private void sonderBientot(long ms) {
        minuterie.removeCallbacks(sonde);
        if (visibleOnglet && direct.appaire()) minuterie.postDelayed(sonde, ms);
    }

    /** relevés directs sans réponse d'affilée : le rythme s'espace (5, 10, 20 puis 30 s) et revient à 5 s */
    private int echecsSuite;

    private long prochainReleve() {
        return Math.min(INTERVALLE << Math.min(echecsSuite, 3), 30_000L);
    }

    private void sonder() {
        minuterie.removeCallbacks(sonde);
        if (!visibleOnglet || !direct.appaire() || sondage) return;
        sondage = true;
        final int gen = generation;
        direct.appeler("GET", "/api/status", null, (code, r) -> {
            sondage = false;
            echecsSuite = code == 0 ? echecsSuite + 1 : 0;
            if (gen == generation) {
                if (code == 200 && !r.has("erreur")) {
                    afficherDirect(r);
                } else if (code == 401) {
                    montrerInfo("Le PC a oublié ce téléphone : refais la liaison directe pour le suivre en direct.",
                            Jetons.OCRE);
                } else if (code == 0) {
                    if (!direct.repond()) {
                        montrerInfo("Liaison directe sans réponse : " + Lien.quelleErreur(r)
                                + ". L'onglet garde la dernière photo ; « Rafraîchir » passe par WhatsApp.", Jetons.OCRE);
                    }
                } else {
                    montrerInfo("Le PC refuse le relevé direct (" + code + ") : " + Lien.quelleErreur(r) + ".", Jetons.OCRE);
                }
            }
            majDirect();
            tic();
            if (visibleOnglet && direct.appaire()) minuterie.postDelayed(sonde, prochainReleve());
        });
    }

    private void afficherDirect(JSONObject st) {
        long maintenant = System.currentTimeMillis();
        boolean premier = releveDirect == null;
        JSONObject p;
        View corps;
        try {
            p = StatutPc.releve(st, maintenant / 1000.0);
            long g = (long) p.optDouble("releve", maintenant / 1000.0);
            corps = VuePc.construire(c, p, g, premier ? precedentPc : releveDirect, premier, actions);
        } catch (JSONException | RuntimeException e) {
            montrerInfo("Le relevé direct est arrivé, mais son affichage a échoué.", Jetons.CRITIQUE);
            return;
        }
        releveDirect = p;
        statutDirect = st;
        genere = (long) p.optDouble("releve", maintenant / 1000.0);
        tsDonnees = maintenant;   // une photo WhatsApp plus ancienne ne remplace pas le direct
        final int y = defile.getScrollY();
        defile.removeAllViews();
        defile.addView(corps);
        if (premier) {
            defile.scrollTo(0, 0);
            Vues.entree(corps);
        } else {
            defile.post(() -> defile.scrollTo(0, y));   // la lecture continue là où elle était
        }
        oeil(p);
        if (demande == 0 && !envoi) info.setVisibility(View.GONE);
    }

    private Button lienPanneau(String libelle, Runnable ouvrir) {
        Button b = Vues.lien(c, libelle);
        b.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            ouvrir.run();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(Jetons.dp(c, 4));
        b.setLayoutParams(lp);
        return b;
    }

    private void majDirect() {
        rangPanneaux.setVisibility(direct.appaire() ? View.VISIBLE : View.GONE);
        if (direct.appaire()) {
            String detail = Direct.detail();
            etatDirect.setText(direct.repond()
                    ? "Liaison directe avec " + direct.nomPc() + " : en direct" + (detail.isEmpty() ? "" : " (" + detail + ")")
                    : "Liaison directe avec " + direct.nomPc() + " : pas de réponse pour l'instant"
                    + (echecsSuite > 1 ? ", nouvel essai dans " + prochainReleve() / 1000 + " s" : ""));
            boutonDirect.setText("Oublier ce PC");
        } else {
            etatDirect.setText("Pas de liaison directe : les données du PC passent par WhatsApp.");
            boutonDirect.setText("Liaison directe");
            if (releveDirect != null) {   // liaison effacée : retour à la dernière photo WhatsApp gardée
                releveDirect = statutDirect = null;
                genere = -1;
                tsDonnees = -1;
                defile.removeAllViews();
                defile.addView(vide);
                oeil.setVisibility(View.GONE);
                restaurerApercu();
            }
        }
        majEtatLiaison();
        if (surChangementRafraichissement != null) surChangementRafraichissement.run();
    }

    // ---------------------------------------------------------------- liaison directe : appairage

    /** Écran « Liaison directe » : envoie « faucon lien », attend la réponse du PC, appaire. */
    private void ouvrirLiaison() {
        if (lien.rejeu()) {
            Vues.dire(c, "Mode essai : la liaison directe n'est pas disponible.");
            return;
        }
        AlertDialog d = new AlertDialog.Builder(c).setTitle("Liaison directe")
                .setMessage("L'onglet PC suit alors le PC en direct, par Tailscale, et peut agir dessus.\n\n"
                        + "Faucon envoie « faucon lien » dans ta conversation ; le PC répond par un code à usage unique,"
                        + " valable 10 minutes, que ce téléphone utilise aussitôt. Tailscale doit être actif sur le"
                        + " téléphone et sur le PC.")
                .setPositiveButton("Lier", null)
                .setNegativeButton("Fermer", null)
                .create();
        d.setOnShowListener(x -> d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> demanderLien()));
        d.setOnDismissListener(x -> {
            if (dialogueLien == d) dialogueLien = null;
        });
        dialogueLien = d;
        d.show();
    }

    /** Une étape de l'appairage, dans l'écran s'il est ouvert, en message bref sinon ; fini rend le bouton. */
    private void etapeLien(String texte, boolean fini, boolean reussi) {
        if (dialogueLien == null) {
            if (fini) Vues.dire(c, texte);
            return;
        }
        dialogueLien.setMessage(texte);
        Button b = dialogueLien.getButton(AlertDialog.BUTTON_POSITIVE);
        if (b != null) {
            b.setEnabled(fini && !reussi);
            b.setVisibility(reussi ? View.GONE : View.VISIBLE);
            if (fini) b.setText("Réessayer");
        }
    }

    private void demanderLien() {
        etapeLien("Envoi de « faucon lien »...", false, false);
        final int gen = generation;
        lien.action(() -> Coeur.envoyer("faucon lien", ""), r -> {
            if (gen != generation) return;
            JSONObject m = r.optJSONObject("m");
            if (m == null) {
                etapeLien("La demande n'est pas partie : " + Lien.quelleErreur(r) + ".", true, false);
                return;
            }
            conversation.ajouter(m, false);   // masqué du fil
            attenteLien = System.currentTimeMillis();
            etapeLien("Demande envoyée à " + Vues.heure(attenteLien)
                    + ". Le PC répond en général en moins d'une minute...", false, false);
            minuterie.removeCallbacks(finAttenteLien);
            minuterie.postDelayed(finAttenteLien, ATTENTE_LIEN);
        });
    }

    private void finAttenteLien() {
        if (attenteLien == 0) return;
        attenteLien = 0;
        etapeLien("Pas de réponse du PC en trois minutes : le répondeur est peut-être arrêté.", true, false);
    }

    /** Pendant l'attente seulement : la réponse « Faucon lien » du PC, ou son refus (Tailscale, passerelle). */
    private void lienRecu(JSONObject j) {
        if (attenteLien == 0 || j == null || j.optLong("ts", 0) < attenteLien - 5_000) return;
        String t = j.optString("texte", "").trim();
        String[] l = Direct.lireLien(t);
        if (l == null) {
            java.util.regex.Matcher etiquette = Direct.TECHLEAD.matcher(t);
            if (etiquette.lookingAt() && (t.contains("Tailscale") || t.contains("passerelle"))) {
                attenteLien = 0;
                minuterie.removeCallbacks(finAttenteLien);
                etapeLien("Le PC répond : " + StatutPc.txt(t.substring(etiquette.end()), 300), true, false);
            }
            return;
        }
        attenteLien = 0;
        minuterie.removeCallbacks(finAttenteLien);
        etapeLien("Code reçu. Liaison avec " + l[0] + "...", false, false);
        direct.appairer(l, (code, r) -> {
            if (code == 200) {
                etapeLien("Liaison faite avec " + direct.nomPc() + ". L'onglet PC le suit maintenant en direct.", true, true);
                majDirect();
                sonderBientot(0);
                premierPlan(premierPlan);
            } else if (code == 0) {
                etapeLien("Le PC n'a pas pu être joint : " + Lien.quelleErreur(r) + ".", true, false);
            } else {
                etapeLien("Le PC refuse la liaison (" + code + ") : " + Lien.quelleErreur(r) + ".", true, false);
            }
        });
    }

    /** « Oublier ce PC » : efface la liaison ici et envoie « faucon oublier », qui la révoque sur le PC. */
    private void confirmerOubli() {
        final String pc = direct.nomPc();
        confirmer("Oublier " + pc + " ?", "Ce téléphone perd sa liaison directe avec " + pc + ". Faucon envoie aussi"
                + " « faucon oublier » : le PC oublie alors tous les appareils liés, ce téléphone compris.", "Oublier", () -> {
            direct.oublier();
            lien.action(() -> Coeur.envoyer("faucon oublier", ""), r -> {
                JSONObject m = r.optJSONObject("m");
                if (m != null) {
                    conversation.ajouter(m, false);
                    Vues.dire(c, pc + " est oublié sur ce téléphone ; « faucon oublier » est parti vers le PC.");
                } else {
                    Vues.dire(c, pc + " est oublié sur ce téléphone, mais « faucon oublier » n'est pas parti ("
                            + Lien.quelleErreur(r) + ") : le PC garde ce téléphone jusqu'à son envoi.");
                }
            });
        });
    }

    private void confirmer(String titre, String texte, String oui, Runnable geste) {
        new AlertDialog.Builder(c).setTitle(titre).setMessage(texte)
                .setPositiveButton(oui, (d, k) -> geste.run())
                .setNegativeButton("Annuler", null)
                .show();
    }

    // ---------------------------------------------------------------- liaison directe : actions

    private final VuePc.Actions actions = new VuePc.Actions() {
        @Override
        public void groupe(JSONObject g, String quoi) {
            agirGroupe(g, quoi);
        }

        @Override
        public void piste(JSONObject a) {
            agirPiste(a);
        }

        @Override
        public void onglet(JSONObject t, String action) {
            agirOnglet(t, action);
        }

        @Override
        public void ongletsInactifs() {
            JSONObject e = releveDirect != null ? releveDirect.optJSONObject("edge") : null;
            JSONArray liste = e != null ? e.optJSONArray("onglets") : null;
            long limite = System.currentTimeMillis() - 30 * 60_000L;
            int vises = 0;   // le critère de l'extension : ni affiché, ni épinglé, ni sonore, ni déchargé, vu il y a 30 min
            for (int i = 0; liste != null && i < liste.length(); i++) {
                JSONObject t = liste.optJSONObject(i);
                if (t == null || t.optBoolean("active") || t.optBoolean("pinned") || t.optBoolean("audible")
                        || t.optBoolean("discarded") || "unloaded".equals(t.optString("status"))) continue;
                double vu = t.optDouble("lastAccessed", Double.NaN);
                if (!Double.isNaN(vu) && vu <= limite) vises++;
            }
            boolean partiel = liste != null && e.optInt("nb_onglets", 0) > liste.length();
            // estimation : l'extension écarte aussi les onglets non déchargeables, qu'elle ne transmet pas
            String combien = "environ " + vises + (vises > 1 ? " onglets visés" : " onglet visé")
                    + (partiel ? " parmi les " + liste.length() + " lus" : "");
            confirmer("Mettre en veille les onglets inactifs ?", "Edge décharge sur le PC les onglets ni affichés, ni"
                    + " épinglés, ni en train de jouer du son, que personne n'a ouverts depuis 30 minutes (" + combien
                    + " en ce moment). Ils se rechargent quand on les affiche.", "Mettre en veille",
                    () -> commande(corps("action", "discard_inactive", "minutes", 30)));
        }
    };

    private static JSONObject corps(Object... cv) {
        JSONObject o = new JSONObject();
        try {
            for (int i = 0; i + 1 < cv.length; i += 2) o.put((String) cv[i], cv[i + 1]);
        } catch (JSONException e) {
            // clés non nulles : n'arrive pas
        }
        return o;
    }

    private static String nomDe(JSONObject g) {
        String n = g.optString("nom", "").trim();
        return n.isEmpty() ? "ce programme" : n;
    }

    /** « Edge (12 processus, 2,1 Go) » */
    private static String qui(JSONObject g) {
        int n = g.optInt("processus", 0);
        double privee = g.optDouble("privee", Double.NaN);
        String detail = (n > 1 ? n + " processus" : "") + (!Double.isNaN(privee) ? (n > 1 ? ", " : "") + PcTexte.go(privee) : "");
        return nomDe(g) + (detail.isEmpty() ? "" : " (" + detail + ")");
    }

    private void agirGroupe(JSONObject g, String quoi) {
        final String nom = nomDe(g), cle = g.optString("cle", "");
        if (cle.isEmpty()) return;
        switch (quoi) {
            case "detail":
                detail(cle, nom);
                break;
            case "stop":
                confirmer("Arrêter " + nom + " ?", qui(g) + "\n\nLe programme se ferme sur le PC. Ce qui n'est pas"
                        + " enregistré peut être perdu.", "Arrêter", () -> agir(corps("kind", "stop", "key", cle), nom));
                break;
            case "restart":
                confirmer("Relancer " + nom + " ?", qui(g) + "\n\nFaucon l'arrête sur le PC puis le relance avec la même"
                        + " commande. Ce qui n'est pas enregistré peut être perdu.", "Relancer",
                        () -> agir(corps("kind", "restart", "key", cle), nom));
                break;
            default:
                break;
        }
    }

    private void agirPiste(JSONObject a) {
        String kind = a.optString("kind", "");
        switch (kind) {
            case "details":
            case "stop":
            case "restart": {
                JSONObject g = null;
                try {
                    g = statutDirect != null ? StatutPc.groupe(statutDirect, a.optString("key", "")) : null;
                } catch (JSONException e) {
                    g = null;
                }
                if (g == null) {
                    Vues.dire(c, "Cette application ne tourne plus.");
                } else if (!"details".equals(kind) && !g.optBoolean("arretable", false)) {
                    Vues.dire(c, "Faucon n'arrête pas " + nomDe(g) + " depuis le téléphone.");
                } else {
                    agirGroupe(g, "details".equals(kind) ? "detail" : kind);
                }
                break;
            }
            case "empty_temp":
                confirmer("Vider les fichiers temporaires du PC ?", "Faucon supprime les fichiers temporaires de plus de"
                        + " 24 h. Ceux qu'une application utilise encore sont laissés.", "Vider",
                        () -> agir(corps("kind", "empty_temp"), null));
                break;
            case "empty_bin": {
                JSONObject cb = releveDirect != null && releveDirect.optJSONObject("disques") != null
                        ? releveDirect.optJSONObject("disques").optJSONObject("corbeille") : null;
                int n = cb != null ? cb.optInt("elements", 0) : 0;
                double taille = cb != null ? cb.optDouble("taille", Double.NaN) : Double.NaN;
                confirmer("Vider la corbeille du PC ?", (n > 0 ? n + (n > 1 ? " éléments" : " élément")
                        + (!Double.isNaN(taille) ? " (" + PcTexte.go(taille) + ")" : "") + " seront supprimés"
                        + " définitivement." : "Tout le contenu de la corbeille sera supprimé définitivement.")
                        + " Impossible d'annuler.", "Vider la corbeille",
                        () -> agir(corps("kind", "empty_bin"), null));
                break;
            }
            case "run":
                if ("wsl_shutdown".equals(a.optString("cmd"))) {
                    confirmer("Éteindre WSL sur le PC ?", "Toutes les distributions Linux et Docker s'arrêtent. Elles"
                            + " redémarreront à la prochaine utilisation.", "Éteindre",
                            () -> agir(corps("kind", "run", "cmd", "wsl_shutdown"), null));
                }
                break;
            case "rescan":
                agir(corps("kind", "rescan"), null);   // relance l'analyse du disque : rien n'est arrêté ni supprimé
                break;
            default:
                break;
        }
    }

    private void agirOnglet(JSONObject t, String action) {
        double id = t.optDouble("id", Double.NaN);
        if (Double.isNaN(id)) return;
        String titre = t.optString("titre", "").trim();
        if (titre.isEmpty()) titre = t.optString("origin", "").trim();
        if (titre.isEmpty()) titre = "Onglet sans titre";
        final JSONObject corps = corps("action", action, "tabId", (long) id);
        switch (action) {
            case "focus":
                commande(corps);
                break;
            case "discard":
                confirmer("Mettre cet onglet en veille ?", "« " + titre + " » se décharge de la mémoire du PC ; il se"
                        + " recharge quand on l'affiche.", "Mettre en veille", () -> commande(corps));
                break;
            case "close":
                confirmer("Fermer cet onglet ?", "« " + titre + " » se ferme dans Edge, sur le PC.", "Fermer",
                        () -> commande(corps));
                break;
            default:
                break;
        }
    }

    /** POST /api/action ; si le programme ne se ferme pas seul, Faucon propose de forcer : nouvelle confirmation. */
    private void agir(JSONObject corps, String nom) {
        direct.appeler("POST", "/api/action", corps, (code, r) -> {
            if (code == 200 && r.optBoolean("needs_force", false)) {
                confirmer("Forcer l'arrêt" + (nom != null ? " de " + nom : "") + " ?", StatutPc.txt(r.opt("message"), 300)
                        + "\n\nForcer ferme le programme sans lui laisser le temps d'enregistrer.", "Forcer l'arrêt", () -> {
                    try {
                        corps.put("force", true);
                    } catch (JSONException e) {
                        return;
                    }
                    agir(corps, nom);
                });
                return;
            }
            resultat(code, r, "Fait.");
        });
    }

    private void commande(JSONObject corps) {
        direct.appeler("POST", "/api/chrome/commande", corps, (code, r) -> resultat(code, r, "Demande transmise à Edge."));
    }

    /** Le message rendu par le PC, sinon ce que dit le code de retour ; puis relevé rapproché. */
    private void resultat(int code, JSONObject r, String siRien) {
        String m = StatutPc.txt(r.opt("message"), 300);
        if (m.isEmpty()) {
            if (code == 200) m = r.optBoolean("ok", false) ? siRien : "Le PC n'a rien fait.";
            else if (code == 0) m = "Le PC ne répond pas : " + Lien.quelleErreur(r) + ".";
            else m = "Le PC refuse (" + code + ") : " + Lien.quelleErreur(r) + ".";
        }
        Vues.dire(c, m);
        sonderBientot(1_500);
    }

    /** Détail d'un groupe : ses processus, leur mémoire et leur processeur (sans ligne de commande). */
    private void detail(String cle, String nom) {
        String q;
        try {
            q = URLEncoder.encode(cle, "UTF-8").replace("+", "%20").replace("*", "%2A");
        } catch (UnsupportedEncodingException e) {
            return;
        }
        direct.appeler("GET", "/api/group?key=" + q, null, (code, r) -> {
            if (code != 200 || r.has("erreur") || r.has("error")) {
                Vues.dire(c, code == 404 ? nom + " ne tourne plus." : "Détail indisponible : " + Lien.quelleErreur(r) + ".");
                return;
            }
            StringBuilder s = new StringBuilder();
            List<JSONObject> procs = StatutPc.objets(r.optJSONArray("processes"));
            for (int i = 0; i < procs.size() && i < 40; i++) {
                JSONObject p = procs.get(i);
                if (s.length() > 0) s.append("\n\n");
                s.append(StatutPc.txt(p.opt("name"), 80)).append(", processus ").append(p.optLong("pid"));
                Double privee = StatutPc.num(p, "private"), cpu = StatutPc.num(p, "cpu");
                if (privee != null) s.append("\n").append(PcTexte.go(privee));
                if (cpu != null && cpu >= 1) s.append(", ").append(PcTexte.nombre(cpu, 1)).append(" % du processeur");
            }
            if (procs.size() > 40) s.append("\n\n").append(procs.size() - 40).append(" autres processus");
            new AlertDialog.Builder(c).setTitle(nom).setMessage(s.length() > 0 ? s : "Aucun processus.")
                    .setPositiveButton("Fermer", null).show();
        });
    }
}
