package pc.faucon.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.text.style.TypefaceSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.webkit.MimeTypeMap;
import android.widget.AbsListView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import pc.faucon.coeur.Coeur;

/**
 * L'onglet « Conversation » : en-tête d'équipage, filtres par agent ou sujet, le fil, et la zone d'écriture
 * (destinataire, brouillon persisté, aperçu d'envoi, réponse citée, photo, vidéo ou document joint).
 * Gestes par appui long : répondre, réagir, texte complet, copier, épingler, transférer, infos, ouvrir.
 */
final class Conversation {
    static final int CHOIX_PIECE = 41;
    private static final long MAX_PIECE = 64L << 20;
    private static final int PREMIER_FIL = 300, PAGE = 100, PAGE_SAUT = 500, MAX_PAGES_SAUT = 20;
    private static final int MAX_COCHES = 300, MAX_ECHECS = 20, MAX_ECHECS_OCTETS = 256 * 1024;
    private static final String PREFS_CONV = "faucon_conv", CLE_DEST = "dest", PREFIXE_BROUILLON = "brouillon_",
            CLE_COCHES = "coches", CLE_ECHECS = "echecs";
    private static final String PREFS_PINS = "faucon_pins", CLE_EPINGLES = "epingles";
    private static final String[] GROUPES = {"tout", "techlead", "agy", "sessions", "kevin"};
    private static final String[] NOMS = {"Tout", "techlead", "agy", "sessions", "notes"};
    private static final String[] REACTIONS = {"\uD83D\uDC4D", "\u2764\uFE0F", "\uD83D\uDE02", "\uD83D\uDE2E",
            "\uD83D\uDE22", "\uD83D\uDE4F"};
    private static final String PLUS_ANCIENS = "Charger les messages plus anciens";
    private static final String PLUS_ANCIENS_TEL = "Demander des messages plus anciens au téléphone";
    private static final ThreadLocal<SimpleDateFormat> FORMAT_INFO_DATE =
            ThreadLocal.withInitial(() -> new SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.FRANCE));

    private final Activity a;
    private final Lien lien;
    private final SharedPreferences convPrefs, pinsPrefs;
    private final Equipage equipage;
    /** posé par Principal : reçoit les données du PC trouvées dans le fil */
    OngletPc pc;
    final LinearLayout vue;
    final HorizontalScrollView defileFiltres;
    private final LinearLayout rangFiltres, actionsEntete, barreEpingles, zoneEpingle;
    private final ImageView avatarEntete;
    private final TextView pastilleKevinEntete, titreEntete, sousTitreEntete, badgeEquipage, epingleTexte, bandeauLien, basDuFil;
    private final Button boutonToutVoir, piluleSpeciale;
    private final ImageButton boutonRecherche, boutonActualiser;
    private final ListeMessages liste;
    private final Fil fil;
    private final Button plusAnciens;
    private final TextView videFil, erreur, reponseTexte, pieceTexte, apercuEnvoi;
    private final LinearLayout barreReponse, barrePiece;
    private final Map<String, Button> filtres = new HashMap<>(), pour = new HashMap<>();
    private final EditText saisie;
    private final ImageButton envoyer;
    private final Drawable envoiActif, envoiEteint;
    private final Handler minuterie = new Handler(Looper.getMainLooper());
    private final Runnable silenceTelephone = () -> finAnciens("Ton téléphone n'a pas répondu : il doit être allumé"
            + " et connecté pour envoyer les messages plus anciens.");
    private final Runnable tacheSauvegarde = this::ecrireApercu;
    private final List<Runnable> suitesChargement = new ArrayList<>();

    /** les messages bruts (JSON du cœur), en ordre chronologique, et leur classement */
    private final List<JSONObject> bruts = new ArrayList<>();
    private final Map<String, EnvoiEnCours> envois = new HashMap<>();
    private final LinkedHashSet<String> epingles = new LinkedHashSet<>();
    private List<Agents.Msg> tous = new ArrayList<>();
    /** membres déjà vus (liste du PC ou fil chargé), gardés ici : l'équipage reste complet sans le PC */
    private static final String CLE_CONNUS = "equipage_connus";
    private long equipageDemande;
    private Map<String, Agents.EtatAgent> etatsParId = Collections.emptyMap();
    private Agents.Classeur classeur = new Agents.Classeur();
    private String filtre = "tout", filtreSujet, destinataire = "techlead", avatarEnteteCle, sautCible, detailConnexion;
    private Agents.Msg reponseA;
    private Uri piece;
    private String pieceNom, pieceMime;
    /** charge : lecture demandée ; lu : premier fil reçu ; depuisApercu : fil restauré du cache local */
    private boolean charge, lu, anciens, depuisApercu, sauvegardeEnAttente, silenceSaisie,
            localEpuise, paginationLocaleEnCours, actualisationEnCours, horsLigne, enBasCourant = true, basDuFilVisible;
    private int generation, seqEnvoi, indexEpingle, nouveauxMessages, basDuFilBadge = -1, genFiltre;
    /** le plus ancien instant rendu par fil() : la page suivante part de là, jamais d'un message arrivé en direct */
    private long curseur = Long.MAX_VALUE;
    private final Recherche.Hote hoteRecherche = new Recherche.Hote() {
        @Override
        public List<Agents.Msg> messages() {
            return tous;
        }

        @Override
        public boolean localEpuise() {
            return localEpuise;
        }

        @Override
        public void chargerToutLocal(Runnable quandFini) {
            Conversation.this.chargerToutLocal(quandFini);
        }

        @Override
        public void allerA(String id) {
            Conversation.this.allerA(id);
        }
    };
    private final Galerie.Hote hoteGalerie = new Galerie.Hote() {
        @Override
        public List<Agents.Msg> messages() {
            return tous;
        }

        @Override
        public boolean localEpuise() {
            return localEpuise;
        }

        @Override
        public void chargerToutLocal(Runnable quandFini) {
            Conversation.this.chargerToutLocal(quandFini);
        }

        @Override
        public void ouvrir(Agents.Msg m) {
            Conversation.this.ouvrir(m);
        }

        @Override
        public void allerA(String id) {
            Conversation.this.allerA(id);
        }
    };

    Conversation(Activity a, Lien lien) {
        this.a = a;
        this.lien = lien;
        this.convPrefs = a.getSharedPreferences(PREFS_CONV, Context.MODE_PRIVATE);
        this.pinsPrefs = a.getSharedPreferences(PREFS_PINS, Context.MODE_PRIVATE);
        this.equipage = new Equipage(a);
        chargerConnus();
        vue = new LinearLayout(a);
        vue.setOrientation(LinearLayout.VERTICAL);

        // en-tête compact au-dessus des filtres (laisse de la place dans actionsEntete pour les lots suivants)
        LinearLayout rangEntete = new LinearLayout(a);
        rangEntete.setOrientation(LinearLayout.HORIZONTAL);
        rangEntete.setGravity(Gravity.CENTER_VERTICAL);
        rangEntete.setBackgroundColor(Jetons.PAGE);
        rangEntete.setPadding(dp(12), dp(6), dp(8), dp(6));

        int tailleAvatar = dp(32);
        FrameLayout avatarBoite = new FrameLayout(a);
        avatarEntete = new ImageView(a);
        avatarEntete.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        avatarBoite.addView(avatarEntete, new FrameLayout.LayoutParams(tailleAvatar, tailleAvatar));
        pastilleKevinEntete = Equipage.pastilleKevin(a, tailleAvatar);
        pastilleKevinEntete.setVisibility(View.GONE);
        avatarBoite.addView(pastilleKevinEntete, new FrameLayout.LayoutParams(tailleAvatar, tailleAvatar));
        LinearLayout.LayoutParams lpa = new LinearLayout.LayoutParams(tailleAvatar, tailleAvatar);
        lpa.setMarginEnd(dp(10));
        rangEntete.addView(avatarBoite, lpa);

        LinearLayout blocTitre = new LinearLayout(a);
        blocTitre.setOrientation(LinearLayout.VERTICAL);
        titreEntete = Vues.titre(a, 15, Jetons.ENCRE);
        titreEntete.setMaxLines(1);
        titreEntete.setEllipsize(TextUtils.TruncateAt.END);
        blocTitre.addView(titreEntete);
        sousTitreEntete = Vues.texte(a, 12, Jetons.DISCRET);
        sousTitreEntete.setMaxLines(1);
        sousTitreEntete.setEllipsize(TextUtils.TruncateAt.END);
        blocTitre.addView(sousTitreEntete);
        LinearLayout.LayoutParams lpt = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lpt.setMarginEnd(dp(8));
        rangEntete.addView(blocTitre, lpt);

        actionsEntete = new LinearLayout(a);
        actionsEntete.setOrientation(LinearLayout.HORIZONTAL);
        actionsEntete.setGravity(Gravity.CENTER_VERTICAL);

        boutonToutVoir = new Button(a);
        boutonToutVoir.setText("Tout voir");
        boutonToutVoir.setAllCaps(false);
        boutonToutVoir.setTypeface(Vues.MOYEN);
        boutonToutVoir.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        boutonToutVoir.setTextColor(Jetons.VERT);
        boutonToutVoir.setStateListAnimator(null);
        boutonToutVoir.setMinWidth(0);
        boutonToutVoir.setMinimumWidth(0);
        boutonToutVoir.setMinHeight(dp(40));
        boutonToutVoir.setMinimumHeight(dp(40));
        boutonToutVoir.setPadding(dp(8), 0, dp(8), 0);
        boutonToutVoir.setBackground(Vues.touchable(a, 0, 8, 0));
        boutonToutVoir.setOnClickListener(v -> choisirFiltre("tout", null));
        boutonToutVoir.setVisibility(View.GONE);
        actionsEntete.addView(boutonToutVoir);

        boutonRecherche = Vues.icone(a, R.drawable.ic_recherche, "Rechercher dans la conversation", Jetons.ENCRE2);
        boutonRecherche.setOnClickListener(v -> Recherche.afficher(a, hoteRecherche));
        actionsEntete.addView(boutonRecherche, new LinearLayout.LayoutParams(dp(40), dp(40)));

        ImageButton boutonGalerie = Vues.icone(a, R.drawable.ic_galerie, "Galerie des médias", Jetons.ENCRE2);
        boutonGalerie.setOnClickListener(v -> Galerie.afficher(a, hoteGalerie));
        actionsEntete.addView(boutonGalerie, new LinearLayout.LayoutParams(dp(40), dp(40)));

        boutonActualiser = Vues.icone(a, R.drawable.ic_actualiser, "Actualiser la conversation", Jetons.ENCRE2);
        boutonActualiser.setOnClickListener(v -> actualiser());
        actionsEntete.addView(boutonActualiser, new LinearLayout.LayoutParams(dp(40), dp(40)));

        LinearLayout boutonEquipage = new LinearLayout(a);
        boutonEquipage.setOrientation(LinearLayout.HORIZONTAL);
        boutonEquipage.setGravity(Gravity.CENTER_VERTICAL);
        boutonEquipage.setMinimumHeight(dp(40));
        boutonEquipage.setPadding(dp(12), dp(6), dp(12), dp(6));
        boutonEquipage.setBackground(Vues.touchable(a, Jetons.SURFACE, 18, Jetons.FILET));
        boutonEquipage.setContentDescription("Ouvrir l'équipage");
        boutonEquipage.setOnClickListener(v -> ouvrirEquipage());
        TextView libelleEquipage = Vues.titre(a, 13, Jetons.ENCRE);
        libelleEquipage.setText("Équipage");
        boutonEquipage.addView(libelleEquipage);
        badgeEquipage = Vues.titre(a, 11, Jetons.PAGE);
        badgeEquipage.setGravity(Gravity.CENTER);
        badgeEquipage.setBackground(Vues.forme(a, Jetons.VERT, 10, 0));
        badgeEquipage.setPadding(dp(6), dp(1), dp(6), dp(1));
        LinearLayout.LayoutParams lpb = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lpb.setMarginStart(dp(6));
        boutonEquipage.addView(badgeEquipage, lpb);
        badgeEquipage.setVisibility(View.GONE);
        LinearLayout.LayoutParams lpe = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lpe.setMarginStart(dp(4));
        actionsEntete.addView(boutonEquipage, lpe);

        rangEntete.addView(actionsEntete);
        vue.addView(rangEntete);
        vue.addView(filet(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));

        // filtres : Tout, techlead, agy, sessions, notes + pilule active si agent ou sujet précis
        defileFiltres = new HorizontalScrollView(a);
        defileFiltres.setHorizontalScrollBarEnabled(false);
        rangFiltres = new LinearLayout(a);
        rangFiltres.setOrientation(LinearLayout.HORIZONTAL);
        rangFiltres.setPadding(dp(12), 0, dp(12), 0);
        for (int i = 0; i < GROUPES.length; i++) {
            String g = GROUPES[i];
            Button b = Vues.pastille(a, NOMS[i]);
            b.setOnClickListener(v -> choisirFiltre(g, null));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(dp(8));
            rangFiltres.addView(b, lp);
            filtres.put(g, b);
        }
        piluleSpeciale = Vues.pastille(a, "");
        piluleSpeciale.setVisibility(View.GONE);
        piluleSpeciale.setOnClickListener(v -> {
            if (estGroupe(filtre) && filtreSujet != null) choisirFiltre(filtre, null);
            else choisirFiltre("tout", null);
        });
        LinearLayout.LayoutParams lps = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lps.setMarginEnd(dp(8));
        rangFiltres.addView(piluleSpeciale, lps);

        Vues.choisir(filtres.get("tout"), true);
        defileFiltres.addView(rangFiltres);
        vue.addView(defileFiltres);
        vue.addView(filet(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));

        // barre des messages épinglés (sous les filtres)
        barreEpingles = new LinearLayout(a);
        barreEpingles.setOrientation(LinearLayout.VERTICAL);
        barreEpingles.setBackgroundColor(Jetons.SURFACE);
        barreEpingles.setVisibility(View.GONE);
        LinearLayout rangEpingle = new LinearLayout(a);
        rangEpingle.setOrientation(LinearLayout.HORIZONTAL);
        rangEpingle.setGravity(Gravity.CENTER_VERTICAL);
        zoneEpingle = new LinearLayout(a);
        zoneEpingle.setOrientation(LinearLayout.HORIZONTAL);
        zoneEpingle.setGravity(Gravity.CENTER_VERTICAL);
        zoneEpingle.setMinimumHeight(dp(40));
        zoneEpingle.setPadding(dp(12), dp(6), dp(8), dp(6));
        zoneEpingle.setBackground(Vues.touchable(a, Jetons.SURFACE, 0, 0));
        zoneEpingle.setOnClickListener(v -> sauterEpingleSuivant());
        zoneEpingle.setOnLongClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            menuEpingles();
            return true;
        });
        View traitEpingle = new View(a);
        traitEpingle.setBackgroundColor(Jetons.VERT);
        LinearLayout.LayoutParams lptEpingle = new LinearLayout.LayoutParams(Math.max(2, dp(2)), dp(18));
        lptEpingle.setMarginEnd(dp(8));
        zoneEpingle.addView(traitEpingle, lptEpingle);
        epingleTexte = Vues.texte(a, 13, Jetons.ENCRE);
        epingleTexte.setMaxLines(1);
        epingleTexte.setEllipsize(TextUtils.TruncateAt.END);
        zoneEpingle.addView(epingleTexte, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        rangEpingle.addView(zoneEpingle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageButton fermerEpingle = Vues.icone(a, R.drawable.ic_fermer, "Options des messages épinglés", Jetons.ENCRE2);
        fermerEpingle.setOnClickListener(v -> menuEpingles());
        rangEpingle.addView(fermerEpingle, new LinearLayout.LayoutParams(dp(44), dp(40)));
        barreEpingles.addView(rangEpingle, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        barreEpingles.addView(filet(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                Math.max(1, dp(1))));
        vue.addView(barreEpingles);

        bandeauLien = Vues.texte(a, 12, Jetons.CRITIQUE);
        Vues.interligne(bandeauLien, 2);
        bandeauLien.setBackgroundColor(Jetons.SURFACE);
        bandeauLien.setPadding(dp(16), dp(6), dp(16), dp(6));
        bandeauLien.setVisibility(View.GONE);
        vue.addView(bandeauLien, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        // le fil, du plus ancien en haut au plus récent en bas
        fil = new Fil(a, new Fil.Ecouteur() {
            @Override
            public void retirerReaction(Agents.Msg m) {
                envoyerReaction(m, "");
            }

            @Override
            public void ouvrirCitation(String citeId) {
                allerA(citeId);
            }

            @Override
            public void appuiLong(View ligne, Agents.Msg m) {
                gestes(ligne, m);
            }
        });
        liste = new ListeMessages(a, m -> !estProvisoire(m), this::citerParGlissement);
        liste.setDivider(null);
        liste.setDividerHeight(0);
        liste.setStackFromBottom(true);
        liste.setSelector(new ColorDrawable(Jetons.FILET));
        liste.setClipToPadding(false);
        liste.setPadding(0, dp(4), 0, dp(8));
        LinearLayout entete = new LinearLayout(a);
        entete.setOrientation(LinearLayout.VERTICAL);
        entete.setGravity(Gravity.CENTER_HORIZONTAL);
        entete.setPadding(dp(16), dp(4), dp(16), dp(4));
        videFil = Vues.texte(a, 13, Jetons.DISCRET);
        Vues.interligne(videFil, 4);
        videFil.setGravity(Gravity.CENTER);
        videFil.setPadding(0, dp(16), 0, dp(8));
        entete.addView(videFil, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        plusAnciens = Vues.lien(a, PLUS_ANCIENS);
        plusAnciens.setOnClickListener(v -> chargerAnciens());
        entete.addView(plusAnciens);
        liste.addHeaderView(entete, null, false);
        liste.setAdapter(fil);
        liste.setOnItemClickListener((p, v, pos, id) -> {
            Object o = p.getItemAtPosition(pos);
            if (!(o instanceof Agents.Msg)) return;
            Agents.Msg m = (Agents.Msg) o;
            if (estEchec(m)) dialogueEchec(m);
            else if ("accuse".equals(m.genre) && !m.j.optBoolean("supprime", false)) fil.basculerAccuse(m.id);
            else if (!estProvisoire(m) && ouvrable(m)) ouvrir(m);
        });
        liste.setOnItemLongClickListener((p, v, pos, id) -> {
            Object o = p.getItemAtPosition(pos);
            if (!(o instanceof Agents.Msg)) return false;
            Agents.Msg m = (Agents.Msg) o;
            if (m.j.optBoolean("supprime", false) || (estProvisoire(m) && !estEchec(m))) return false;
            gestes(v, m);
            return true;
        });
        liste.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(AbsListView view, int scrollState) {
            }

            @Override
            public void onScroll(AbsListView view, int firstVisibleItem, int visibleItemCount, int totalItemCount) {
                boolean enBas = fil.getCount() == 0 || view.getChildCount() == 0
                        || view.getLastVisiblePosition() >= totalItemCount - 1;
                if (enBas) {
                    if (!enBasCourant || nouveauxMessages > 0) {
                        enBasCourant = true;
                        nouveauxMessages = 0;
                        if (filtreSujet == null) equipage.marquerVu(filtre, tous);
                        majEntete();
                        majBasDuFil();
                    }
                } else if (enBasCourant) {
                    enBasCourant = false;
                    majBasDuFil();
                }
                if (firstVisibleItem <= 2 && totalItemCount > 0 && !anciens && !localEpuise && lu) {
                    chargerSuiteLocale();
                }
            }
        });

        FrameLayout cadreListe = new FrameLayout(a);
        cadreListe.addView(liste, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        basDuFil = Vues.titre(a, 14, Jetons.ENCRE);
        basDuFil.setGravity(Gravity.CENTER);
        basDuFil.setMinWidth(dp(44));
        basDuFil.setMinHeight(dp(44));
        basDuFil.setPadding(dp(12), dp(8), dp(12), dp(8));
        basDuFil.setElevation(dp(4));
        basDuFil.setBackground(Vues.touchable(a, Jetons.SURFACE, 24, Jetons.FILET));
        basDuFil.setContentDescription("Aller en bas du fil");
        basDuFil.setVisibility(View.GONE);
        basDuFil.setOnClickListener(v -> {
            nouveauxMessages = 0;
            if (filtreSujet == null) equipage.marquerVu(filtre, tous);
            majEntete();
            allerEnBas();
        });
        FrameLayout.LayoutParams lpBas = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.END);
        lpBas.setMargins(dp(16), dp(16), dp(16), dp(16));
        cadreListe.addView(basDuFil, lpBas);

        vue.addView(cadreListe, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        // la zone d'écriture
        LinearLayout compo = new LinearLayout(a);
        compo.setOrientation(LinearLayout.VERTICAL);
        compo.setBackgroundColor(Jetons.PAGE);
        compo.addView(filet(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));

        erreur = Vues.texte(a, 13, Jetons.CRITIQUE);
        Vues.interligne(erreur, 4);
        erreur.setPadding(dp(16), dp(8), dp(16), 0);
        erreur.setVisibility(View.GONE);
        compo.addView(erreur);

        barreReponse = barre();
        reponseTexte = (TextView) barreReponse.getChildAt(0);
        barreReponse.getChildAt(1).setContentDescription("Annuler la réponse");
        barreReponse.getChildAt(1).setOnClickListener(v -> annulerReponse());
        compo.addView(barreReponse, margeHaute(8));

        barrePiece = barre();
        pieceTexte = (TextView) barrePiece.getChildAt(0);
        barrePiece.getChildAt(1).setContentDescription("Retirer la pièce jointe");
        barrePiece.getChildAt(1).setOnClickListener(v -> retirerPiece());
        compo.addView(barrePiece, margeHaute(8));

        LinearLayout rangPour = new LinearLayout(a);
        rangPour.setOrientation(LinearLayout.HORIZONTAL);
        rangPour.setGravity(Gravity.CENTER_VERTICAL);
        rangPour.setPadding(dp(16), dp(4), dp(12), 0);
        TextView libellePour = Vues.texte(a, 13, Jetons.ENCRE2);
        libellePour.setText("Pour");
        LinearLayout.LayoutParams lpp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lpp.setMarginEnd(dp(8));
        rangPour.addView(libellePour, lpp);
        for (String d : new String[]{"techlead", "agy", "note"}) {
            Button b = Vues.pastille(a, d);
            b.setOnClickListener(v -> choisirDestinataire(d));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(dp(8));
            rangPour.addView(b, lp);
            pour.put(d, b);
        }
        compo.addView(rangPour);

        apercuEnvoi = Vues.texte(a, 12, Jetons.DISCRET);
        apercuEnvoi.setMaxLines(1);
        apercuEnvoi.setEllipsize(TextUtils.TruncateAt.END);
        apercuEnvoi.setPadding(dp(16), dp(4), dp(16), dp(2));
        apercuEnvoi.setVisibility(View.GONE);
        compo.addView(apercuEnvoi);

        LinearLayout rangSaisie = new LinearLayout(a);
        rangSaisie.setOrientation(LinearLayout.HORIZONTAL);
        rangSaisie.setGravity(Gravity.BOTTOM);
        rangSaisie.setPadding(dp(4), dp(4), dp(8), dp(8));
        ImageButton joindre = Vues.icone(a, R.drawable.ic_joindre, "Joindre un fichier", Jetons.ENCRE2);
        joindre.setOnClickListener(v -> choisirPiece());
        rangSaisie.addView(joindre, new LinearLayout.LayoutParams(dp(48), dp(48)));
        saisie = new EditText(a);
        saisie.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        saisie.setTextColor(Jetons.ENCRE);
        saisie.setHintTextColor(Jetons.DISCRET);
        saisie.setTypeface(Vues.NORMAL);
        saisie.setBackground(Vues.forme(a, Jetons.SURFACE, 24, 0));
        saisie.setPadding(dp(16), dp(12), dp(16), dp(12));
        saisie.setMinHeight(dp(48));
        saisie.setMaxLines(6);
        saisie.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        saisie.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int debut, int avant, int apres) {
            }

            @Override
            public void onTextChanged(CharSequence s, int debut, int avant, int apres) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (!silenceSaisie) sauvegarderBrouillon();
                majEnvoyer();
            }
        });
        LinearLayout.LayoutParams ls = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        ls.setMarginStart(dp(4));
        ls.setMarginEnd(dp(8));
        rangSaisie.addView(saisie, ls);
        envoiActif = new RippleDrawable(ColorStateList.valueOf(0x33ffffff), rond(Jetons.VERT), rond(Jetons.VERT));
        envoiEteint = rond(Jetons.SURFACE);
        envoyer = Vues.icone(a, R.drawable.ic_envoyer, "Envoyer", Jetons.PAGE);
        envoyer.setOnClickListener(v -> envoyer());
        rangSaisie.addView(envoyer, new LinearLayout.LayoutParams(dp(48), dp(48)));
        compo.addView(rangSaisie);
        vue.addView(compo);

        restaurerSaisie();
        restaurerCoches();
        restaurerEchecs();
        restaurerEpingles();
        majEnvoyer();
        montrer();
    }

    private int dp(float v) {
        return Jetons.dp(a, v);
    }

    private View filet() {
        View f = new View(a);
        f.setBackgroundColor(Jetons.FILET);
        return f;
    }

    private GradientDrawable rond(int couleur) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(couleur);
        return g;
    }

    private LinearLayout.LayoutParams margeHaute(int haut) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(haut);
        p.setMarginStart(dp(12));
        p.setMarginEnd(dp(12));
        return p;
    }

    /** Barre de rappel au-dessus de la saisie (réponse citée, pièce jointe) : texte, trait vert, croix de 48 dp. */
    private LinearLayout barre() {
        LinearLayout b = new LinearLayout(a);
        b.setOrientation(LinearLayout.HORIZONTAL);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setBackground(Vues.forme(a, Jetons.SURFACE, 8, 0));
        b.setPadding(dp(12), 0, 0, 0);
        TextView t = Vues.texte(a, 13, Jetons.ENCRE2);
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        b.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        b.addView(Vues.icone(a, R.drawable.ic_fermer, "", Jetons.ENCRE2), new LinearLayout.LayoutParams(dp(48), dp(48)));
        b.setVisibility(View.GONE);
        return b;
    }

    // ---------------------------------------------------------------- le fil

    /** Ouverture instantanée : restaure le dernier fil gardé localement sans marquer la lecture du cœur faite. */
    void restaurerApercu() {
        if (aMessagesDurables() || lu) return;
        final int gen = generation;
        Apercu.lireFil(a, liste -> {
            if (gen != generation || aMessagesDurables() || lu || liste == null || liste.length() == 0) return;
            boolean ajoute = false;
            for (int i = 0; i < liste.length(); i++) {
                JSONObject j = liste.optJSONObject(i);
                if (j == null) continue;
                curseur = Math.min(curseur, j.optLong("ts", Long.MAX_VALUE));
                if (indexDe(j.optString("id", "")) < 0) {
                    bruts.add(j);
                    ajoute = true;
                }
            }
            if (!ajoute) return;
            trier();
            reclasser();
            allerEnBas();
            depuisApercu = true;
        });
    }

    private boolean aMessagesDurables() {
        for (JSONObject j : bruts) {
            if (!j.optString("id", "").startsWith("local-")) return true;
        }
        return false;
    }

    /** Premier affichage : les 300 messages les plus récents gardés par le cœur, puis la dernière photo du PC. */
    void charger() {
        charger(null);
    }

    /** Retourne vrai si une lecture du cœur est en cours ou vient d'être lancée. */
    boolean charger(Runnable apres) {
        if (charge) {
            if (lu) {
                if (apres != null) apres.run();
                return false;
            }
            if (apres != null) suitesChargement.add(apres);
            return true;
        }
        charge = true;
        if (apres != null) suitesChargement.add(apres);
        majBandeauLien();
        montrer();
        final int gen = generation;
        lien.action(() -> Coeur.fil(0, PREMIER_FIL), r -> {
            try {
                if (gen != generation) {
                    charge = false;
                    majBandeauLien();
                    return;
                }
                JSONArray l = r.optJSONArray("liste");
                if (l == null) {
                    charge = false;   // la prochaine ouverture de l'écran réessaie
                    majBandeauLien();
                    videFil.setText("La conversation n'a pas pu être lue : " + Lien.quelleErreur(r) + ".");
                    return;
                }
                lu = true;
                if (l.length() < PREMIER_FIL) marquerLocalEpuise(true);
                fusionner(l, !depuisApercu);
                depuisApercu = false;
                ecrireApercu();
                if (pc != null) pc.chercher(tous);
            } finally {
                List<Runnable> fins = new ArrayList<>(suitesChargement);
                suitesChargement.clear();
                for (Runnable f : fins) f.run();
            }
        });
        return true;
    }

    /** Recharge la tranche affichée depuis le cœur et rafraîchit les états d'agents. */
    void actualiser() {
        actualiser(true);
    }

    private void actualiser(boolean manuel) {
        if (actualisationEnCours) return;
        if (!charge) {
            charger(() -> {
                if (manuel && lu) Vues.dire(a, "Fil actualisé.");
            });
            return;
        }
        actualisationEnCours = true;
        Vues.activer(boutonActualiser, false);
        int limite = Math.max(PREMIER_FIL, bruts.size() + 100);
        final int gen = generation;
        lien.action(() -> Coeur.fil(0, limite), r -> {
            actualisationEnCours = false;
            Vues.activer(boutonActualiser, true);
            if (gen != generation) return;
            JSONArray l = r.optJSONArray("liste");
            if (l == null) {
                if (manuel) Vues.dire(a, "L'actualisation a échoué : " + Lien.quelleErreur(r) + ".");
                return;
            }
            lu = true;
            if (l.length() < limite) marquerLocalEpuise(true);
            fusionner(l, false);
            planifierSauvegardeApercu();
            if (pc != null) pc.chercher(tous);
            if (manuel) Vues.dire(a, "Fil actualisé.");
        });
    }

    /** Affiche ou masque le bandeau hors-ligne selon l'état de connexion reçu de Principal. */
    void definirConnexion(boolean connecte, String detail) {
        horsLigne = !connecte;
        detailConnexion = detail;
        majBandeauLien();
    }

    private void majBandeauLien() {
        if (bandeauLien == null) return;
        if (horsLigne && charge && !lien.rejeu()) {
            String texte = detailConnexion != null && !detailConnexion.trim().isEmpty()
                    ? detailConnexion.trim()
                    : "Hors ligne : les nouveaux messages arriveront dès la reconnexion.";
            bandeauLien.setText(texte);
            bandeauLien.setVisibility(View.VISIBLE);
        } else {
            bandeauLien.setVisibility(View.GONE);
        }
    }

    /** Déconnexion : tout s'efface, la conversation se relira après le prochain appairage. */
    void vider() {
        generation++;
        genFiltre++;
        sauvegardeEnAttente = false;
        minuterie.removeCallbacks(tacheSauvegarde);
        depuisApercu = false;
        for (EnvoiEnCours ev : envois.values()) ev.nettoyer();
        envois.clear();
        nettoyerDossierEnvoi();
        convPrefs.edit().remove(CLE_COCHES).remove(CLE_ECHECS).apply();
        epingles.clear();
        indexEpingle = 0;
        sautCible = null;
        pinsPrefs.edit().remove(CLE_EPINGLES).apply();
        equipage.vider();
        fil.vider();
        bruts.clear();
        classeur = new Agents.Classeur();
        tous = new ArrayList<>();
        etatsParId = Collections.emptyMap();
        filtre = "tout";
        filtreSujet = null;
        charge = lu = false;
        paginationLocaleEnCours = false;
        actualisationEnCours = false;
        Vues.activer(boutonActualiser, true);
        horsLigne = false;
        detailConnexion = null;
        nouveauxMessages = 0;
        enBasCourant = true;
        marquerLocalEpuise(false);
        curseur = Long.MAX_VALUE;
        annulerReponse();
        retirerPiece();
        finAnciens(null);
        majBandeauLien();
        montrer();
        Apercu.effacerFil(a);
    }

    /** Écrit immédiatement l'aperçu s'il reste une sauvegarde différée avant la mise en retrait de l'écran. */
    void flusherApercu() {
        if (sauvegardeEnAttente) ecrireApercu();
    }

    private void planifierSauvegardeApercu() {
        sauvegardeEnAttente = true;
        minuterie.removeCallbacks(tacheSauvegarde);
        minuterie.postDelayed(tacheSauvegarde, 300L);
    }

    private void ecrireApercu() {
        sauvegardeEnAttente = false;
        minuterie.removeCallbacks(tacheSauvegarde);
        List<JSONObject> durables = new ArrayList<>(bruts.size());
        for (JSONObject j : bruts) {
            if (!j.optString("id", "").startsWith("local-")) durables.add(j);
        }
        if (durables.isEmpty()) {
            Apercu.effacerFil(a);
            return;
        }
        int debut = Math.max(0, durables.size() - PREMIER_FIL);
        JSONArray copie = new JSONArray();
        for (int i = debut; i < durables.size(); i++) copie.put(durables.get(i));
        Apercu.ecrireFil(a, copie);
    }

    /** Un message reçu en direct, envoyé d'ici, ou changé (réaction, modification, suppression). */
    void ajouter(JSONObject j, boolean nouveau) {
        if (j == null) return;
        Position p = position();
        boolean enBasAvant = p.bas;
        String id = j.optString("id", "");
        int k = indexDe(id);
        long ts = j.optLong("ts", 0);
        Agents.Msg ajoute = null;
        if (k >= 0) {
            bruts.set(k, j);
            reclasser();
        } else if (bruts.isEmpty() || ts >= bruts.get(bruts.size() - 1).optLong("ts", 0)) {
            bruts.add(j);
            ajoute = classeur.classer(j);   // le fil reste chronologique : le classement continue
            tous.add(ajoute);
            if (nouveau) fil.animer(ajoute.id);
            montrer();
        } else {
            bruts.add(j);
            trier();
            reclasser();
            for (int i = tous.size() - 1; i >= 0; i--) {
                if (id.equals(tous.get(i).id)) {
                    ajoute = tous.get(i);
                    break;
                }
            }
        }
        if (nouveau && ajoute != null && !ajoute.technique && Agents.passeFiltre(ajoute, filtre, filtreSujet)) {
            if (enBasAvant) {
                if (filtreSujet == null) {
                    equipage.marquerVu(filtre, tous);
                    majEntete();
                }
            } else {
                nouveauxMessages++;
                enBasCourant = false;
                majBasDuFil();
            }
        }
        retablir(p, false);
        planifierSauvegardeApercu();
    }

    /** Un message déjà chargé a changé (réaction, modification, suppression) ; un message hors du fil chargé attend sa page. */
    void maj(JSONObject j) {
        if (j != null && indexDe(j.optString("id", "")) >= 0) ajouter(j, false);
    }

    /** Le cœur a rangé N messages plus anciens (réponse du téléphone) : relire le fil. */
    void historique(int nombre) {
        int limite = Math.max(PREMIER_FIL, bruts.size() + Math.max(nombre, 0) + 50);
        final int gen = generation;
        lien.action(() -> Coeur.fil(0, limite), r -> {
            if (gen != generation) return;
            if (nombre > 0) marquerLocalEpuise(false);
            JSONArray l = r.optJSONArray("liste");
            if (l != null) {
                fusionner(l, false);
                planifierSauvegardeApercu();
            }
            // le message ne vaut que pour une demande faite d'ici, pas pour l'historique envoyé à l'appairage
            finAnciens(anciens && nombre <= 0 ? "Ton téléphone n'a pas d'autres messages de cette conversation à envoyer." : null);
        });
    }

    private void chargerAnciens() {
        if (anciens) return;
        anciens = true;
        plusAnciens.setText("Chargement des messages plus anciens…");
        plusAnciens.setEnabled(false);
        plusAnciens.setTextColor(Jetons.ENCRE2);   // l'attente se lit, elle n'est pas grisée
        long avant = curseur == Long.MAX_VALUE ? 0 : curseur;
        final int gen = generation;
        lien.action(() -> Coeur.fil(avant, PAGE), r -> {
            if (gen != generation) return;
            JSONArray l = r.optJSONArray("liste");
            if (l == null) {
                finAnciens("Le chargement a échoué : " + Lien.quelleErreur(r) + ".");
            } else if (l.length() > 0) {
                if (l.length() < PAGE) localEpuise = true;
                fusionner(l, false);
                finAnciens(null);
            } else {
                localEpuise = true;
                // tout ce qui est gardé ici est affiché : le téléphone de Kevin envoie les plus anciens
                lien.action(() -> Coeur.historique(PAGE), h -> {
                    if (gen != generation) return;
                    if (h.has("erreur")) {
                        finAnciens("Ton téléphone n'a pas pu être sollicité : " + Lien.quelleErreur(h) + ".");
                        return;
                    }
                    plusAnciens.setText("Demande envoyée à ton téléphone, les messages plus anciens arrivent.");
                    minuterie.removeCallbacks(silenceTelephone);
                    minuterie.postDelayed(silenceTelephone, 90_000);
                });
            }
        });
    }

    private void finAnciens(String message) {
        anciens = false;
        minuterie.removeCallbacks(silenceTelephone);
        plusAnciens.setText(localEpuise ? PLUS_ANCIENS_TEL : PLUS_ANCIENS);
        plusAnciens.setEnabled(true);
        plusAnciens.setTextColor(Jetons.VERT);
        if (message != null) Vues.dire(a, message);
    }

    private void marquerLocalEpuise(boolean epuise) {
        localEpuise = epuise;
        if (!anciens && plusAnciens != null) {
            plusAnciens.setText(localEpuise ? PLUS_ANCIENS_TEL : PLUS_ANCIENS);
        }
    }

    /** Pagination proactive silencieuse dans la base locale lorsqu'on approche du haut. */
    private void chargerSuiteLocale() {
        if (paginationLocaleEnCours || anciens || localEpuise || !lu) return;
        paginationLocaleEnCours = true;
        long avant = curseur == Long.MAX_VALUE ? 0 : curseur;
        final int gen = generation;
        lien.action(() -> Coeur.fil(avant, PAGE), r -> {
            paginationLocaleEnCours = false;
            if (gen != generation) return;
            JSONArray l = r.optJSONArray("liste");
            if (l == null) return;
            if (l.length() < PAGE) marquerLocalEpuise(true);
            if (l.length() > 0) {
                fusionner(l, false);
                planifierSauvegardeApercu();
            }
        });
    }

    /** Charge tout l'historique local restant par tranches de 2000 messages pour la recherche. */
    void chargerToutLocal(Runnable quandFini) {
        if (localEpuise) {
            if (quandFini != null) quandFini.run();
            return;
        }
        if (!lu) {
            if (!charger(() -> chargerToutLocal(quandFini)) && quandFini != null) quandFini.run();
            return;
        }
        chargerTrancheLocale(generation, 100, quandFini);
    }

    private void chargerTrancheLocale(int gen, int garde, Runnable quandFini) {
        if (gen != generation || localEpuise || garde <= 0) {
            if (quandFini != null) quandFini.run();
            return;
        }
        long avant = curseur == Long.MAX_VALUE ? 0 : curseur;
        long curseurAvant = curseur;
        lien.action(() -> Coeur.fil(avant, 2000), r -> {
            if (gen != generation) {
                if (quandFini != null) quandFini.run();
                return;
            }
            JSONArray l = r.optJSONArray("liste");
            if (l == null) {
                Vues.dire(a, "Le chargement a échoué : " + Lien.quelleErreur(r) + ".");
                if (quandFini != null) quandFini.run();
                return;
            }
            if (l.length() < 2000) marquerLocalEpuise(true);
            if (l.length() > 0) {
                fusionner(l, false);
                planifierSauvegardeApercu();
            }
            if (localEpuise || (avant != 0 && curseur >= curseurAvant)) {
                marquerLocalEpuise(true);
                if (quandFini != null) quandFini.run();
                return;
            }
            chargerTrancheLocale(gen, garde - 1, quandFini);
        });
    }

    private void fusionner(JSONArray l, boolean enBas) {
        Position p = position();
        for (int i = 0; i < l.length(); i++) {
            JSONObject j = l.optJSONObject(i);
            if (j == null) continue;
            curseur = Math.min(curseur, j.optLong("ts", Long.MAX_VALUE));
            int k = indexDe(j.optString("id", ""));
            if (k >= 0) bruts.set(k, j);
            else bruts.add(j);
        }
        trier();
        reclasser();
        retablir(p, enBas);
    }

    private int indexDe(String id) {
        if (id.isEmpty()) return -1;
        for (int i = bruts.size() - 1; i >= 0; i--) if (id.equals(bruts.get(i).optString("id", ""))) return i;
        return -1;
    }

    private void trier() {
        Collections.sort(bruts, (x, y) -> Long.compare(x.optLong("ts", 0), y.optLong("ts", 0)));   // stable
    }

    private void reclasser() {
        classeur = new Agents.Classeur();
        List<Agents.Msg> l = new ArrayList<>(bruts.size());
        for (JSONObject j : bruts) l.add(classeur.classer(j));
        tous = l;
        if (reponseA != null) {   // la réponse en cours suit son message reclassé
            for (Agents.Msg m : tous) if (m.id.equals(reponseA.id)) reponseA = m;
        }
        montrer();
    }

    private void majEtatsAgents() {
        List<Agents.EtatAgent> listeEtats = Agents.etatAgents(tous, System.currentTimeMillis());
        Map<String, Agents.EtatAgent> parId = new HashMap<>(listeEtats.size());
        Map<String, Agents.Connu> connus = null;
        for (Agents.EtatAgent e : listeEtats) {
            parId.put(e.id, e);
            if (e.dernierMsg != null && !Agents.connus.containsKey(e.id)) {   // vu dans le fil : gardé pour la suite
                if (connus == null) connus = new HashMap<>(Agents.connus);
                connus.put(e.id, new Agents.Connu(e.nom, e.famille, e.indicatif, e.nb, e.dernier));
            }
        }
        etatsParId = parId;
        if (connus != null) {
            Agents.connus = Collections.unmodifiableMap(connus);
            enregistrerConnus(connus);
        }
        demanderEquipage();
    }

    private void chargerConnus() {
        Map<String, Agents.Connu> m = new HashMap<>();
        try {
            JSONArray arr = new JSONArray(convPrefs.getString(CLE_CONNUS, "[]"));
            for (int i = 0; i < arr.length(); i++) ajouterConnu(m, arr.optJSONObject(i));
        } catch (JSONException ignore) {
            // mémoire illisible : la liste du PC la refait
        }
        Agents.connus = Collections.unmodifiableMap(m);
    }

    private static void ajouterConnu(Map<String, Agents.Connu> m, JSONObject o) {
        if (o == null) return;
        String id = o.optString("id", ""), nom = o.optString("nom", ""), fam = o.optString("famille", "");
        if (id.isEmpty() || id.length() > 80 || nom.isEmpty() || fam.isEmpty()) return;
        if (nom.length() > 60) nom = nom.substring(0, 60);
        String ind = o.isNull("indicatif") ? null : o.optString("indicatif", "");
        m.put(id, new Agents.Connu(nom, fam, ind, Math.max(0, o.optInt("nb", 0)),
                Math.max(0L, o.optLong("dernier_ms", 0L))));
    }

    private void enregistrerConnus(Map<String, Agents.Connu> m) {
        JSONArray arr = new JSONArray();
        try {
            for (Map.Entry<String, Agents.Connu> e : m.entrySet()) {
                Agents.Connu k = e.getValue();
                arr.put(new JSONObject().put("id", e.getKey()).put("nom", k.nom).put("famille", k.famille)
                        .put("indicatif", k.indicatif != null ? k.indicatif : JSONObject.NULL)
                        .put("nb", k.nb).put("dernier_ms", k.dernier));
            }
        } catch (JSONException e) {
            return;
        }
        convPrefs.edit().putString(CLE_CONNUS, arr.toString()).apply();
    }

    /** Les membres de TOUT l'historique, lus par le PC (passerelle, /equipage) ; au plus une demande par minute. */
    private void demanderEquipage() {
        LiaisonDirecte d = LiaisonDirecte.de(a);
        long t = System.currentTimeMillis();
        if (!d.appaire() || t - equipageDemande < 60_000L) return;
        equipageDemande = t;
        d.appeler("GET", "/equipage", null, (code, r) -> {
            JSONArray arr = code == 200 && r != null ? r.optJSONArray("membres") : null;
            if (arr == null) return;   // PC muet ou passerelle d'avant la 2.4.1 : la mémoire suffit
            Map<String, Agents.Connu> avant = Agents.connus;
            Map<String, Agents.Connu> m = new HashMap<>(avant);
            for (int i = 0; i < arr.length() && i < 500; i++) ajouterConnu(m, arr.optJSONObject(i));
            Agents.connus = Collections.unmodifiableMap(m);
            enregistrerConnus(m);
            if (!m.keySet().equals(avant.keySet())) {
                montrer();
                if (equipage.ouvert()) ouvrirEquipage();
            }
        });
    }

    private void montrer() {
        majEtatsAgents();
        equipage.synchroniser(tous);
        fil.montrer(tous, filtre, filtreSujet, etatsParId);
        fil.definirEpingles(epingles);
        majBarreEpingles();
        int[] n = new int[GROUPES.length];
        for (Agents.Msg m : tous) {
            if (m.technique) continue;
            n[0]++;
            for (int i = 1; i < GROUPES.length; i++) if (GROUPES[i].equals(m.groupe)) n[i]++;
        }
        for (int i = 0; i < GROUPES.length; i++) {
            Button b = filtres.get(GROUPES[i]);
            b.setText(NOMS[i] + "  " + n[i]);
            b.setContentDescription(NOMS[i] + ", " + n[i] + (n[i] > 1 ? " messages chargés" : " message chargé"));
        }
        majPilules();
        majEntete();
        if (fil.getCount() > 0 || !charge) {
            videFil.setVisibility(View.GONE);
        } else {
            videFil.setVisibility(View.VISIBLE);
            videFil.setText(!lu ? "Lecture de la conversation…" : bruts.isEmpty()
                    ? "Aucun message pour l'instant. Après l'appairage, WhatsApp envoie ici les messages récents de"
                    + " ta conversation ; touche « " + PLUS_ANCIENS + " » pour en demander d'autres."
                    : "Aucun message de ce fil parmi ceux chargés.");
        }
        majBasDuFil();
    }

    private static boolean estGroupe(String id) {
        for (String g : GROUPES) if (g.equals(id)) return true;
        return false;
    }

    private String nomFiltre(String id) {
        if ("tout".equals(id)) return "Tous les messages";
        if ("sessions".equals(id)) return "Sessions";
        if ("kevin".equals(id)) return "Notes";
        Agents.EtatAgent ea = etatsParId.get(id);
        return ea != null ? ea.nom : id;
    }

    private void majPilules() {
        boolean special = !estGroupe(filtre) || filtreSujet != null;
        for (String g : GROUPES) Vues.choisir(filtres.get(g), !special && g.equals(filtre));
        if (!special) {
            piluleSpeciale.setVisibility(View.GONE);
            return;
        }
        String nom = "tout".equals(filtre) ? "" : "kevin".equals(filtre) ? "notes" : nomFiltre(filtre);
        String libelle = filtreSujet != null
                ? (nom.isEmpty() ? filtreSujet : nom + " · " + filtreSujet) + " ×"
                : nom + " ×";
        piluleSpeciale.setText(libelle);
        piluleSpeciale.setContentDescription("Retirer le filtre " + libelle.replace(" ×", ""));
        Vues.choisir(piluleSpeciale, true);
        piluleSpeciale.setVisibility(View.VISIBLE);
        defileFiltres.post(() -> defileFiltres.smoothScrollTo(piluleSpeciale.getLeft(), 0));
    }

    private void majEntete() {
        long maintenant = System.currentTimeMillis();
        int nb = fil.getCount();
        Agents.EtatAgent ea = ("tout".equals(filtre) || "sessions".equals(filtre)) ? null : etatsParId.get(filtre);

        if ("kevin".equals(filtre)) {
            Drawable d = avatarEntete.getDrawable();
            if (d instanceof Animatable) ((Animatable) d).stop();
            avatarEntete.setImageDrawable(null);
            avatarEntete.setVisibility(View.GONE);
            pastilleKevinEntete.setVisibility(View.VISIBLE);
            avatarEnteteCle = "kevin";
        } else if ("tout".equals(filtre)) {
            pastilleKevinEntete.setVisibility(View.GONE);
            avatarEntete.setVisibility(View.VISIBLE);
            if (!"tout".equals(avatarEnteteCle)) {
                Drawable d = avatarEntete.getDrawable();
                if (d instanceof Animatable) ((Animatable) d).stop();
                avatarEntete.setImageResource(R.drawable.logo);
                avatarEnteteCle = "tout";
            }
        } else {
            pastilleKevinEntete.setVisibility(View.GONE);
            avatarEntete.setVisibility(View.VISIBLE);
            String bot = "agy".equals(filtre) ? "agy"
                    : "sessions".equals(filtre) ? "session"
                    : "techlead".equals(filtre) ? "techlead"
                    : ea != null ? ea.bot()
                    : "garde".equals(filtre) ? "garde"
                    : (filtre.startsWith("session") || "prime".equals(filtre)) ? "session" : "techlead";
            boolean actif = ea != null && ea.actif();
            String cle = bot + ":" + actif;
            if (!cle.equals(avatarEnteteCle)) {
                Drawable ancien = avatarEntete.getDrawable();
                if (ancien instanceof Animatable) ((Animatable) ancien).stop();
                Drawable d = a.getDrawable(Fil.dessin(bot, actif));
                avatarEntete.setImageDrawable(d);
                if (actif && d instanceof Animatable && Vues.mouvement()) ((Animatable) d).start();
                avatarEnteteCle = cle;
            }
        }

        titreEntete.setText(nomFiltre(filtre));
        String compte = nb + (nb > 1 ? " messages" : " message");
        if (filtreSujet != null) {
            sousTitreEntete.setText("Sujet : " + filtreSujet + " · " + compte);
            sousTitreEntete.setTextColor(Jetons.VERT);
        } else if (ea != null && !"humain".equals(ea.famille)) {
            sousTitreEntete.setText(Agents.libelleEtat(ea, maintenant) + " · " + compte);
            sousTitreEntete.setTextColor(ea.actif() ? Jetons.VERT : Jetons.DISCRET);
        } else {
            sousTitreEntete.setText(compte);
            sousTitreEntete.setTextColor(Jetons.DISCRET);
        }

        boolean filtreActif = !"tout".equals(filtre) || filtreSujet != null;
        boutonToutVoir.setVisibility(filtreActif ? View.VISIBLE : View.GONE);

        int nonLus = equipage.totalNonLus(tous);
        if (nonLus > 0) {
            badgeEquipage.setText(nonLus > 99 ? "99+" : String.valueOf(nonLus));
            badgeEquipage.setVisibility(View.VISIBLE);
        } else {
            badgeEquipage.setVisibility(View.GONE);
        }
    }

    private void ouvrirEquipage() {
        equipage.afficher(a, tous, filtre, filtreSujet, new Equipage.Actions() {
            @Override
            public void filtrer(String filtreId, String sujet) {
                choisirFiltre(filtreId, sujet);
            }

            @Override
            public void ecrire(Agents.EtatAgent agent) {
                ecrirePourAgent(agent);
            }
        });
    }

    private void ecrirePourAgent(Agents.EtatAgent agent) {
        if (agent == null) return;
        if ("techlead".equals(agent.id) || "agy".equals(agent.id)) {
            choisirDestinataire(agent.id);
            ouvrirClavier();
        } else if ("kevin".equals(agent.id)) {
            choisirDestinataire("note");
            ouvrirClavier();
        } else {
            choisirFiltre(agent.id, null);
            if (agent.dernierMsg != null) repondre(agent.dernierMsg);
            else ouvrirClavier();
        }
    }

    private static final class Position {
        String id;
        int haut;
        boolean bas;
    }

    /** Où en est la lecture : en bas du fil, ou sur tel message à telle hauteur. */
    private Position position() {
        Position p = new Position();
        int n = liste.getCount();
        p.bas = liste.getChildCount() == 0 || liste.getLastVisiblePosition() >= n - 1;
        int premier = liste.getFirstVisiblePosition();
        for (int i = 0; i < liste.getChildCount(); i++) {
            Object o = liste.getItemAtPosition(premier + i);
            if (o instanceof Agents.Msg) {
                p.id = ((Agents.Msg) o).id;
                p.haut = liste.getChildAt(i).getTop();
                break;
            }
        }
        return p;
    }

    /** Défilement en bas si on y était (ou à l'ouverture), sinon la lecture reste sur le même message. */
    private void retablir(Position p, boolean enBas) {
        if (enBas || p.bas || p.id == null) {
            allerEnBas();
            return;
        }
        int k = fil.position(p.id);
        if (k >= 0) liste.setSelectionFromTop(k + liste.getHeaderViewsCount(), p.haut);
    }

    void allerEnBas() {
        nouveauxMessages = 0;
        enBasCourant = true;
        liste.setSelection(liste.getCount() - 1);
        majBasDuFil();
    }

    private void majBasDuFil() {
        if (basDuFil == null) return;
        boolean visible = !enBasCourant && fil.getCount() > 0;
        if (nouveauxMessages != basDuFilBadge) {
            basDuFilBadge = nouveauxMessages;
            if (nouveauxMessages > 0) {
                basDuFil.setText("\u2193 " + nouveauxMessages);
                basDuFil.setTextColor(Jetons.PAGE);
                basDuFil.setBackground(Vues.touchable(a, Jetons.VERT, 24, 0));
                basDuFil.setContentDescription(nouveauxMessages + (nouveauxMessages > 1
                        ? " nouveaux messages, aller en bas du fil"
                        : " nouveau message, aller en bas du fil"));
            } else {
                basDuFil.setText("\u2193");
                basDuFil.setTextColor(Jetons.ENCRE);
                basDuFil.setBackground(Vues.touchable(a, Jetons.SURFACE, 24, Jetons.FILET));
                basDuFil.setContentDescription("Aller en bas du fil");
            }
        }
        if (visible == basDuFilVisible) return;
        basDuFilVisible = visible;
        basDuFil.animate().cancel();
        if (!Vues.mouvement()) {
            basDuFil.setAlpha(visible ? 1f : 0f);
            basDuFil.setTranslationY(0f);
            basDuFil.setVisibility(visible ? View.VISIBLE : View.GONE);
            return;
        }
        if (visible) {
            basDuFil.setVisibility(View.VISIBLE);
            basDuFil.setAlpha(0f);
            basDuFil.setTranslationY(dp(12));
            basDuFil.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(180L)
                    .withEndAction(null)
                    .start();
        } else {
            basDuFil.animate()
                    .alpha(0f)
                    .translationY(dp(12))
                    .setDuration(180L)
                    .withEndAction(() -> {
                        if (!basDuFilVisible) basDuFil.setVisibility(View.GONE);
                    })
                    .start();
        }
    }

    /** Saute vers un message du fil, en retirant le filtre ou en chargeant depuis le cœur local si besoin. */
    void allerA(String id) {
        if (id == null || id.isEmpty()) return;
        sautCible = id;
        Agents.Msg m = trouverMsg(id);
        if (m != null) {
            sauterVers(m);
            return;
        }
        allerACharger(id, generation, MAX_PAGES_SAUT);
    }

    private void allerACharger(String id, int gen, int pagesRestantes) {
        if (pagesRestantes <= 0) {
            Vues.dire(a, "Message d'origine introuvable localement.");
            return;
        }
        long avant = curseur == Long.MAX_VALUE ? 0 : curseur;
        lien.action(() -> Coeur.fil(avant, PAGE_SAUT), r -> {
            if (gen != generation || !id.equals(sautCible)) return;
            JSONArray l = r.optJSONArray("liste");
            if (l == null || l.length() == 0) {
                if (l != null) marquerLocalEpuise(true);
                Vues.dire(a, "Message d'origine introuvable localement.");
                return;
            }
            if (l.length() < PAGE_SAUT) marquerLocalEpuise(true);
            long curseurAvant = curseur;
            fusionner(l, false);
            Agents.Msg m = trouverMsg(id);
            if (m != null) {
                sauterVers(m);
                return;
            }
            if (avant != 0 && curseur >= curseurAvant) {
                Vues.dire(a, "Message d'origine introuvable localement.");
                return;
            }
            allerACharger(id, gen, pagesRestantes - 1);
        });
    }

    private void sauterVers(Agents.Msg m) {
        if (m == null) return;
        if (fil.position(m.id) < 0) {
            choisirFiltre("tout", null);
            Vues.dire(a, "Filtre retiré pour afficher le message.");
        }
        if ("accuse".equals(m.genre)) fil.deplierAccuse(m.id);
        int pos = fil.position(m.id);
        if (pos < 0) return;
        int decalage = Math.max(dp(24), liste.getHeight() / 3);
        liste.setSelectionFromTop(pos + liste.getHeaderViewsCount(), decalage);
        fil.surbriller(m.id);
    }

    private Agents.Msg trouverMsg(String id) {
        if (id == null || id.isEmpty()) return null;
        for (int i = tous.size() - 1; i >= 0; i--) {
            Agents.Msg m = tous.get(i);
            if (id.equals(m.id)) return m;
        }
        return null;
    }

    // ---------------------------------------------------------------- épingles

    private void restaurerEpingles() {
        epingles.clear();
        String s = pinsPrefs.getString(CLE_EPINGLES, null);
        if (s != null && !s.isEmpty()) {
            try {
                JSONArray arr = new JSONArray(s);
                for (int i = 0; i < arr.length(); i++) {
                    String id = arr.optString(i, "");
                    if (!id.isEmpty()) epingles.add(id);
                }
            } catch (JSONException ignored) {
            }
        }
        indexEpingle = 0;
    }

    private void sauvegarderEpingles() {
        if (epingles.isEmpty()) {
            pinsPrefs.edit().remove(CLE_EPINGLES).apply();
            return;
        }
        JSONArray arr = new JSONArray();
        for (String id : epingles) arr.put(id);
        pinsPrefs.edit().putString(CLE_EPINGLES, arr.toString()).apply();
    }

    private void ajouterEpingle(String id) {
        if (id == null || id.isEmpty()) return;
        epingles.add(id);
        indexEpingle = epingles.size() - 1;
        sauvegarderEpingles();
        fil.definirEpingles(epingles);
        majBarreEpingles();
        Vues.dire(a, "Message épinglé.");
    }

    private void retirerEpingle(String id) {
        if (id == null || !epingles.remove(id)) return;
        if (indexEpingle >= epingles.size()) indexEpingle = 0;
        sauvegarderEpingles();
        fil.definirEpingles(epingles);
        majBarreEpingles();
    }

    private void toutDesepingler() {
        epingles.clear();
        indexEpingle = 0;
        sauvegarderEpingles();
        fil.definirEpingles(epingles);
        majBarreEpingles();
    }

    private String cibleEpingle(String id) {
        Agents.Msg m = trouverMsg(id);
        if (m != null) {
            String extrait = Agents.extrait(Agents.resume(m), 60);
            if (!extrait.isEmpty()) return extrait;
        }
        return "ce message épinglé";
    }

    private void confirmerDesepingler(String id) {
        new AlertDialog.Builder(a)
                .setTitle("Désépingler")
                .setMessage("Désépingler « " + cibleEpingle(id) + " » ?")
                .setPositiveButton("Désépingler", (d, k) -> retirerEpingle(id))
                .setNegativeButton("Annuler", null)
                .show();
    }

    private void confirmerToutDesepingler() {
        int n = epingles.size();
        if (n == 0) return;
        new AlertDialog.Builder(a)
                .setTitle("Tout désépingler")
                .setMessage("Désépingler les " + n + (n > 1 ? " messages épinglés" : " message épinglé") + " ?")
                .setPositiveButton("Désépingler", (d, k) -> toutDesepingler())
                .setNegativeButton("Annuler", null)
                .show();
    }

    private void majBarreEpingles() {
        if (epingles.isEmpty()) {
            barreEpingles.setVisibility(View.GONE);
            return;
        }
        List<String> ids = new ArrayList<>(epingles);
        if (indexEpingle < 0 || indexEpingle >= ids.size()) indexEpingle = 0;
        String id = ids.get(indexEpingle);
        Agents.Msg m = trouverMsg(id);
        String entete = "Épinglé (" + (indexEpingle + 1) + "/" + ids.size() + ")";
        String suite;
        if (m != null) {
            String qui = m.humain() ? "Moi" : m.nom;
            suite = qui + " : " + Agents.extrait(Agents.resume(m), 60);
        } else {
            suite = "Message plus ancien (touche pour afficher)";
        }
        SpannableStringBuilder sb = new SpannableStringBuilder(entete);
        sb.setSpan(new ForegroundColorSpan(Jetons.VERT), 0, entete.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new TypefaceSpan("sans-serif-medium"), 0, entete.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.append(" · ").append(suite);
        epingleTexte.setText(sb);
        zoneEpingle.setContentDescription(entete + ", " + suite);
        barreEpingles.setVisibility(View.VISIBLE);
    }

    private void sauterEpingleSuivant() {
        if (epingles.isEmpty()) return;
        List<String> ids = new ArrayList<>(epingles);
        if (indexEpingle < 0 || indexEpingle >= ids.size()) indexEpingle = 0;
        String id = ids.get(indexEpingle);
        indexEpingle = (indexEpingle + 1) % ids.size();
        majBarreEpingles();
        allerA(id);
    }

    private void menuEpingles() {
        if (epingles.isEmpty()) return;
        List<String> ids = new ArrayList<>(epingles);
        if (indexEpingle < 0 || indexEpingle >= ids.size()) indexEpingle = 0;
        String idCourant = ids.get(indexEpingle);
        String[] choix = {"Désépingler ce message", "Liste des épinglés (" + ids.size() + ")"};
        new AlertDialog.Builder(a)
                .setTitle("Messages épinglés")
                .setItems(choix, (d, k) -> {
                    if (k == 0) confirmerDesepingler(idCourant);
                    else dialogueListeEpingles();
                })
                .setNegativeButton("Fermer", null)
                .show();
    }

    private void dialogueListeEpingles() {
        if (epingles.isEmpty()) return;
        List<String> ids = new ArrayList<>(epingles);
        String[] libelles = new String[ids.size()];
        for (int i = 0; i < ids.size(); i++) {
            String id = ids.get(i);
            Agents.Msg m = trouverMsg(id);
            if (m != null) {
                String qui = m.humain() ? "Moi" : m.nom;
                libelles[i] = qui + " · " + Vues.jour(m.ts) + "\n" + Agents.extrait(Agents.resume(m), 80);
            } else {
                libelles[i] = "Message plus ancien\n" + Agents.extrait(id, 28);
            }
        }
        AlertDialog.Builder b = new AlertDialog.Builder(a)
                .setTitle("Messages épinglés (" + ids.size() + ")")
                .setItems(libelles, (d, k) -> allerA(ids.get(k)))
                .setNegativeButton("Fermer", null);
        if (ids.size() > 1) b.setNeutralButton("Tout désépingler", (d, k) -> confirmerToutDesepingler());
        b.show();
    }

    private void choisirFiltre(String id, String sujet) {
        filtre = (id == null || id.isEmpty()) ? "tout" : id;
        filtreSujet = (sujet == null || sujet.trim().isEmpty()) ? null : sujet;
        nouveauxMessages = 0;
        if (filtreSujet == null) equipage.marquerVu(filtre, tous);
        montrer();
        allerEnBas();
        remplirFiltre(10);
    }

    /** Étoffe une vue filtrée en chargeant des tranches locales tant que peu de messages sont affichés. */
    private void remplirFiltre(int restants) {
        remplirFiltre(restants, generation, ++genFiltre);
    }

    private void remplirFiltre(int restants, int gen, int gf) {
        if (!lu || localEpuise || anciens || restants <= 0 || fil.getCount() >= 25) return;
        if ("tout".equals(filtre) && filtreSujet == null) return;
        long avant = curseur == Long.MAX_VALUE ? 0 : curseur;
        lien.action(() -> Coeur.fil(avant, 300), r -> {
            if (gen != generation || gf != genFiltre) return;
            JSONArray l = r.optJSONArray("liste");
            if (l == null) return;
            if (l.length() < 300) marquerLocalEpuise(true);
            if (l.length() > 0) {
                fusionner(l, false);
                planifierSauvegardeApercu();
            }
            if (!localEpuise && fil.getCount() < 25 && restants > 1) {
                remplirFiltre(restants - 1, gen, gf);
            }
        });
    }

    /** Rotation ou taille d'écran changée : les bulles reprennent la largeur disponible. */
    void redessiner() {
        fil.recalculerDimensions();
        fil.notifyDataSetChanged();
    }

    /** Toutes les 30 secondes : met à jour les états d'agents dans le fil et l'en-tête. */
    void tic() {
        majEtatsAgents();
        fil.majEtats(etatsParId);
        majEntete();
    }

    // ---------------------------------------------------------------- écrire

    private void restaurerSaisie() {
        String d = convPrefs.getString(CLE_DEST, "techlead");
        if (!"techlead".equals(d) && !"agy".equals(d) && !"note".equals(d)) d = "techlead";
        destinataire = d;
        appliquerDestinataire(d);
    }

    private void choisirDestinataire(String d) {
        if (!d.equals(destinataire)) {
            sauvegarderBrouillon();
            destinataire = d;
            convPrefs.edit().putString(CLE_DEST, d).apply();
        }
        appliquerDestinataire(d);
        majEnvoyer();
    }

    private void appliquerDestinataire(String d) {
        for (Map.Entry<String, Button> e : pour.entrySet()) Vues.choisir(e.getValue(), e.getKey().equals(d));
        saisie.setHint("techlead".equals(d) ? "Message pour techlead" : "agy".equals(d) ? "Message pour agy" : "Note pour toi");
        String brouillon = convPrefs.getString(PREFIXE_BROUILLON + d, "");
        if (!brouillon.equals(saisie.getText().toString())) {
            silenceSaisie = true;
            saisie.setText(brouillon);
            saisie.setSelection(saisie.getText().length());
            silenceSaisie = false;
        }
    }

    private void sauvegarderBrouillon() {
        String t = saisie.getText().toString();
        SharedPreferences.Editor ed = convPrefs.edit();
        if (t.trim().isEmpty()) ed.remove(PREFIXE_BROUILLON + destinataire);
        else ed.putString(PREFIXE_BROUILLON + destinataire, t);
        ed.apply();
    }

    private void ouvrirClavier() {
        saisie.requestFocus();
        InputMethodManager clavier = a.getSystemService(InputMethodManager.class);
        if (clavier != null) clavier.showSoftInput(saisie, 0);
    }

    private void majEnvoyer() {
        boolean ok = piece != null || saisie.getText().toString().trim().length() > 0;
        envoyer.setEnabled(ok);
        envoyer.setBackground(ok ? envoiActif : envoiEteint);
        envoyer.setImageTintList(ColorStateList.valueOf(ok ? Jetons.PAGE : Jetons.DISCRET));
        majApercuEnvoi();
    }

    private void majApercuEnvoi() {
        String t = saisie.getText().toString().trim();
        if (t.isEmpty() && reponseA == null) {
            apercuEnvoi.setVisibility(View.GONE);
            return;
        }
        String prefixe = "techlead".equals(destinataire) ? "techlead " : "agy".equals(destinataire) ? "agy " : "";
        String texte;
        if (!t.isEmpty()) {
            String corps = Agents.extrait(prefixe + t, 140);
            if (reponseA != null) {
                String qui = reponseA.humain() ? "Toi" : reponseA.nom;
                texte = "Part ainsi : [cite " + qui + "] " + corps;
            } else {
                texte = "Part ainsi : " + corps;
            }
        } else {
            String qui = reponseA.humain() ? "Toi" : reponseA.nom;
            String p = prefixe.trim();
            texte = p.isEmpty() ? "Part ainsi : [en réponse à " + qui + "]"
                    : "Part ainsi : " + p + " [en réponse à " + qui + "]";
        }
        apercuEnvoi.setText(texte);
        apercuEnvoi.setVisibility(View.VISIBLE);
    }

    /** Le message part préfixé « techlead » ou « agy », sans préfixe pour une note, cité s'il répond. */
    private void envoyer() {
        String t = saisie.getText().toString().trim();
        if (t.isEmpty() && piece == null) return;
        envoyer.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        String prefixe = "techlead".equals(destinataire) ? "techlead " : "agy".equals(destinataire) ? "agy " : "";
        String cite = reponseA != null ? reponseA.id : "";
        String idTemp = "local-" + (++seqEnvoi) + "-" + System.currentTimeMillis();
        boolean estFichier = piece != null;
        String texte = estFichier ? (t.isEmpty() ? prefixe.trim() : prefixe + t) : prefixe + t;
        String type = !estFichier ? "texte"
                : pieceMime != null && pieceMime.startsWith("video/") ? "video"
                : pieceMime != null && pieceMime.startsWith("image/") ? "image" : "document";

        JSONObject local = new JSONObject();
        try {
            local.put("id", idTemp);
            local.put("ts", System.currentTimeMillis());
            local.put("local", true);
            local.put("appareil", 1);
            local.put("texte", texte);
            local.put("type", type);
            if (estFichier) {
                local.put("nom", pieceNom != null ? pieceNom : "");
                local.put("mime", pieceMime != null ? pieceMime : "");
            }
            if (reponseA != null) {
                JSONObject c = new JSONObject();
                c.put("id", reponseA.id);
                c.put("texte", Agents.extrait(Agents.resume(reponseA), 140));
                local.put("cite", c);
            }
            local.put("_etatEnvoi", "en_cours");
        } catch (JSONException ignored) {
            // clés et valeurs valides
        }

        EnvoiEnCours ev = estFichier
                ? new EnvoiEnCours(idTemp, local, true, a.getContentResolver(), piece,
                Apercu.dossierEnvoi(a), pieceNom, pieceMime, texte, cite)
                : new EnvoiEnCours(idTemp, local, false, null, null, null, null, null, texte, cite);
        envois.put(idTemp, ev);

        silenceSaisie = true;
        saisie.setText("");
        silenceSaisie = false;
        convPrefs.edit().remove(PREFIXE_BROUILLON + destinataire).apply();
        retirerPiece();
        annulerReponse();
        erreur.setVisibility(View.GONE);
        majEnvoyer();
        ajouter(local, true);
        allerEnBas();
        lancerEnvoi(ev);
    }

    private void lancerEnvoi(EnvoiEnCours ev) {
        final int gen = generation;
        lien.action(ev::executer, r -> envoye(ev.idTemp, r, gen));
    }

    private void envoye(String idTemp, JSONObject r, int gen) {
        EnvoiEnCours ev = envois.get(idTemp);
        if (gen != generation) {
            envois.remove(idTemp);
            if (ev != null) ev.nettoyer();
            return;
        }
        JSONObject m = r.optJSONObject("m");
        if (m != null) {
            envois.remove(idTemp);
            if (ev != null) ev.nettoyer();
            String realId = m.optString("id", "");
            if (!realId.isEmpty()) {
                fil.marquerEnvoye(realId);
                sauvegarderCoches();
            }
            try {
                m.put("_etatEnvoi", "envoye");
            } catch (JSONException ignored) {
            }
            Position p = position();
            if (idTemp.equals(p.id) && !realId.isEmpty()) p.id = realId;
            int kTemp = indexDe(idTemp);
            int kReal = indexDe(realId);
            if (kReal >= 0) {
                bruts.set(kReal, m);
                if (kTemp >= 0) bruts.remove(kTemp);
            } else if (kTemp >= 0) {
                bruts.set(kTemp, m);
            } else {
                bruts.add(m);
            }
            sauvegarderEchecs();
            trier();
            reclasser();
            retablir(p, false);
            planifierSauvegardeApercu();
            envoyer.performHapticFeedback(Build.VERSION.SDK_INT >= 30
                    ? HapticFeedbackConstants.CONFIRM
                    : HapticFeedbackConstants.VIRTUAL_KEY);
            return;
        }

        String detail = Lien.quelleErreur(r);
        if (ev != null) {
            ev.erreur = detail;
            try {
                ev.brut.put("_etatEnvoi", "echec");
                ev.brut.put("_erreurEnvoi", detail);
            } catch (JSONException ignored) {
            }
            sauvegarderEchecs();
            Position p = position();
            reclasser();
            retablir(p, false);
        }
        envoyer.performHapticFeedback(Build.VERSION.SDK_INT >= 30
                ? HapticFeedbackConstants.REJECT
                : HapticFeedbackConstants.VIRTUAL_KEY);
    }

    private void reessayerEnvoi(String idTemp) {
        EnvoiEnCours ev = envois.get(idTemp);
        if (ev == null) return;
        ev.erreur = "";
        try {
            ev.brut.put("_etatEnvoi", "en_cours");
            ev.brut.remove("_erreurEnvoi");
        } catch (JSONException ignored) {
        }
        sauvegarderEchecs();
        envoyer.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        Position p = position();
        reclasser();
        retablir(p, false);
        lancerEnvoi(ev);
    }

    private void supprimerEnvoi(Agents.Msg m) {
        if (m == null) return;
        String nomPiece = m.j.optString("nom", "").trim();
        String resume = Agents.extrait(Agents.resume(m), 60);
        String cible = !nomPiece.isEmpty() ? nomPiece : (!resume.isEmpty() ? resume : "ce message");
        new AlertDialog.Builder(a)
                .setTitle("Supprimer ce message")
                .setMessage("Supprimer « " + cible + " » de la file d'envoi ?")
                .setPositiveButton("Supprimer", (d, k) -> effectuerSuppressionEnvoi(m.id))
                .setNegativeButton("Annuler", null)
                .show();
    }

    private void effectuerSuppressionEnvoi(String idTemp) {
        EnvoiEnCours ev = envois.remove(idTemp);
        if (ev != null) ev.nettoyer();
        int k = indexDe(idTemp);
        if (k >= 0) {
            Position p = position();
            bruts.remove(k);
            sauvegarderEchecs();
            reclasser();
            retablir(p, false);
        } else {
            sauvegarderEchecs();
        }
    }

    private void dialogueEchec(Agents.Msg m) {
        String detail = m.j.optString("_erreurEnvoi", "").trim();
        String msg = detail.isEmpty() ? "Envoi échoué." : "Envoi échoué : " + detail;
        new AlertDialog.Builder(a)
                .setTitle("Message non envoyé")
                .setMessage(msg)
                .setPositiveButton("Réessayer", (d, k) -> reessayerEnvoi(m.id))
                .setNeutralButton("Supprimer", (d, k) -> supprimerEnvoi(m))
                .setNegativeButton("Fermer", null)
                .show();
    }

    private void sauvegarderCoches() {
        Set<String> snap = fil.cochesSnapshot();
        if (snap.isEmpty()) {
            convPrefs.edit().remove(CLE_COCHES).apply();
            return;
        }
        List<String> listeIds = new ArrayList<>(snap);
        int debut = Math.max(0, listeIds.size() - MAX_COCHES);
        JSONArray arr = new JSONArray();
        for (int i = debut; i < listeIds.size(); i++) arr.put(listeIds.get(i));
        convPrefs.edit().putString(CLE_COCHES, arr.toString()).apply();
    }

    private void restaurerCoches() {
        String s = convPrefs.getString(CLE_COCHES, null);
        if (s == null || s.isEmpty()) return;
        try {
            JSONArray arr = new JSONArray(s);
            Set<String> ids = new LinkedHashSet<>();
            for (int i = 0; i < arr.length(); i++) {
                String id = arr.optString(i, "");
                if (!id.isEmpty()) ids.add(id);
            }
            if (!ids.isEmpty()) fil.chargerCoches(ids);
        } catch (JSONException ignored) {
        }
    }

    private void sauvegarderEchecs() {
        List<JSONObject> listeEchecs = new ArrayList<>();
        for (JSONObject j : bruts) {
            String id = j.optString("id", "");
            if (!id.startsWith("local-") || !"echec".equals(j.optString("_etatEnvoi", ""))) continue;
            EnvoiEnCours ev = envois.get(id);
            if (ev == null) continue;
            try {
                JSONObject copie = new JSONObject(j.toString());
                copie.remove("vignette");
                copie.put("_texteEnvoi", ev.texte != null ? ev.texte : "");
                copie.put("_citeEnvoi", ev.cite != null ? ev.cite : "");
                File f = ev.fichier;
                if (f != null && f.isFile()) copie.put("_cheminEnvoi", f.getPath());
                if (ev.uri != null) copie.put("_uriEnvoi", ev.uri.toString());
                listeEchecs.add(copie);
            } catch (JSONException ignored) {
            }
        }
        if (listeEchecs.isEmpty()) {
            convPrefs.edit().remove(CLE_ECHECS).apply();
            return;
        }
        int debut = Math.max(0, listeEchecs.size() - MAX_ECHECS);
        JSONArray arr = new JSONArray();
        for (int i = debut; i < listeEchecs.size(); i++) arr.put(listeEchecs.get(i));
        String json = arr.toString();
        while (json.length() > MAX_ECHECS_OCTETS && arr.length() > 1) {
            arr.remove(0);
            json = arr.toString();
        }
        if (json.length() <= MAX_ECHECS_OCTETS) {
            convPrefs.edit().putString(CLE_ECHECS, json).apply();
        }
    }

    private void restaurerEchecs() {
        String s = convPrefs.getString(CLE_ECHECS, null);
        if (s == null || s.isEmpty()) return;
        try {
            JSONArray arr = new JSONArray(s);
            boolean modifie = false;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj == null) continue;
                String idTemp = obj.optString("id", "");
                if (!idTemp.startsWith("local-") || indexDe(idTemp) >= 0) continue;
                String texte = obj.optString("_texteEnvoi", obj.optString("texte", ""));
                String cite = obj.optString("_citeEnvoi", "");
                if (cite.isEmpty()) {
                    JSONObject cj = obj.optJSONObject("cite");
                    if (cj != null) cite = cj.optString("id", "");
                }
                String chemin = obj.optString("_cheminEnvoi", "");
                String uriStr = obj.optString("_uriEnvoi", "");
                obj.remove("_texteEnvoi");
                obj.remove("_citeEnvoi");
                obj.remove("_cheminEnvoi");
                obj.remove("_uriEnvoi");
                obj.put("_etatEnvoi", "echec");

                boolean estFichier = !"texte".equals(obj.optString("type", "texte"));
                Uri uri = uriStr.isEmpty() ? null : Uri.parse(uriStr);
                EnvoiEnCours ev = new EnvoiEnCours(idTemp, obj, estFichier,
                        estFichier ? a.getContentResolver() : null, uri,
                        estFichier ? Apercu.dossierEnvoi(a) : null,
                        obj.optString("nom", ""), obj.optString("mime", ""), texte, cite);
                if (!chemin.isEmpty()) {
                    File f = new File(chemin);
                    if (f.isFile()) ev.fichier = f;
                }
                ev.erreur = obj.optString("_erreurEnvoi", "");
                envois.put(idTemp, ev);
                bruts.add(obj);
                modifie = true;
            }
            if (modifie) trier();
        } catch (JSONException ignored) {
        }
    }

    private void nettoyerDossierEnvoi() {
        Apercu.nettoyerDossierEnvoi(a);
        File dossier = new File(a.getCacheDir(), "envoi");
        File[] fichiers = dossier.listFiles();
        if (fichiers == null) return;
        for (File f : fichiers) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    private void montrerErreur(String texte) {
        erreur.setText(texte);
        erreur.setVisibility(View.VISIBLE);
    }

    static boolean estProvisoire(Agents.Msg m) {
        return m != null && m.id.startsWith("local-");
    }

    private boolean estEchec(Agents.Msg m) {
        return estProvisoire(m) && "echec".equals(m.j.optString("_etatEnvoi", "")) && envois.containsKey(m.id);
    }

    /** Envoi en attente ou en échec : garde le fichier copié jusqu'au succès ou la suppression. */
    private static final class EnvoiEnCours {
        final String idTemp;
        final JSONObject brut;
        final boolean estFichier;
        final ContentResolver cr;
        final Uri uri;
        final File dossier;
        final String nom, mime, texte, cite;
        volatile File fichier;
        String erreur = "";

        EnvoiEnCours(String idTemp, JSONObject brut, boolean estFichier, ContentResolver cr, Uri uri,
                     File dossier, String nom, String mime, String texte, String cite) {
            this.idTemp = idTemp;
            this.brut = brut;
            this.estFichier = estFichier;
            this.cr = cr;
            this.uri = uri;
            this.dossier = dossier;
            this.nom = nom;
            this.mime = mime;
            this.texte = texte;
            this.cite = cite;
        }

        String executer() throws IOException {
            if (!estFichier) return Coeur.envoyer(texte, cite);
            File f = fichier;
            if (f == null || !f.isFile()) {
                if (cr == null || uri == null) {
                    throw new IOException("la pièce n'est plus disponible");
                }
                if (!dossier.isDirectory() && !dossier.mkdirs()) {
                    throw new IOException("le dossier d'envoi est indisponible");
                }
                File cible = new File(dossier, idTemp + "-" + nomSur(nom != null ? nom : "piece"));
                boolean ok = false;
                try (InputStream in = cr.openInputStream(uri); OutputStream out = new FileOutputStream(cible)) {
                    if (in == null) throw new IOException("la pièce est illisible");
                    byte[] b = new byte[64 * 1024];
                    long total = 0;
                    int n;
                    while ((n = in.read(b)) > 0) {
                        total += n;
                        if (total > MAX_PIECE) {
                            throw new IOException("la pièce dépasse 64 Mo, la limite d'envoi de Faucon");
                        }
                        out.write(b, 0, n);
                    }
                    ok = true;
                } finally {
                    if (!ok) {
                        //noinspection ResultOfMethodCallIgnored
                        cible.delete();
                    }
                }
                fichier = cible;
                f = cible;
            }
            return Coeur.envoyerFichier(f.getPath(), mime, texte, cite);
        }

        void nettoyer() {
            File f = fichier;
            fichier = null;
            if (f != null) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
    }

    private static String nomSur(String nom) {
        String s = nom.replaceAll("[^A-Za-z0-9._-]", "_");
        if (s.isEmpty() || s.startsWith(".")) s = "piece" + s;
        return s.length() > 80 ? s.substring(s.length() - 80) : s;   // l'extension reste
    }

    /** Propose de joindre une photo/vidéo ou tout document jusqu'à 64 Mo. */
    private void choisirPiece() {
        String[] choix = {"Photo ou vidéo", "Document"};
        new AlertDialog.Builder(a)
                .setTitle("Joindre")
                .setItems(choix, (d, k) -> {
                    if (k == 0) choisirMedia();
                    else choisirDocument();
                })
                .show();
    }

    private void choisirMedia() {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                a.startActivityForResult(new Intent(MediaStore.ACTION_PICK_IMAGES), CHOIX_PIECE);
                return;
            } catch (ActivityNotFoundException e) {
                // sélecteur de photos absent de ce téléphone : celui des documents
            }
        }
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "video/*"});
        try {
            a.startActivityForResult(i, CHOIX_PIECE);
        } catch (ActivityNotFoundException e) {
            montrerErreur("Ce téléphone n'a pas de sélecteur de photos.");
        }
    }

    private void choisirDocument() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*");
        try {
            a.startActivityForResult(i, CHOIX_PIECE);
        } catch (ActivityNotFoundException e) {
            montrerErreur("Ce téléphone n'a pas de sélecteur de documents.");
        }
    }

    void pieceChoisie(Uri u) {
        ContentResolver cr = a.getContentResolver();
        String mime = cr.getType(u);
        String nom = null;
        long taille = -1;
        try (Cursor k = cr.query(u, new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}, null, null, null)) {
            if (k != null && k.moveToFirst()) {
                int cn = k.getColumnIndex(OpenableColumns.DISPLAY_NAME), ct = k.getColumnIndex(OpenableColumns.SIZE);
                if (cn >= 0 && !k.isNull(cn)) nom = k.getString(cn);
                if (ct >= 0 && !k.isNull(ct)) taille = k.getLong(ct);
            }
        } catch (RuntimeException e) {
            // ni nom ni taille : la pièce part quand même, la limite se vérifie à la copie
        }
        if ((mime == null || mime.trim().isEmpty()) && nom != null) {
            int p = nom.lastIndexOf('.');
            if (p >= 0 && p < nom.length() - 1) {
                String ext = nom.substring(p + 1).toLowerCase(Locale.ROOT);
                mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
            }
        }
        if (mime == null || mime.trim().isEmpty()) mime = "application/octet-stream";

        boolean video = mime.startsWith("video/");
        boolean image = mime.startsWith("image/");
        if (taille > MAX_PIECE) {
            String quoi = video ? "Cette vidéo" : image ? "Cette photo" : "Ce document";
            montrerErreur(quoi + " pèse " + Vues.taille(taille)
                    + " : Faucon n'envoie pas plus de 64 Mo.");
            return;
        }
        piece = u;
        pieceMime = mime;
        pieceNom = nom != null && !nom.trim().isEmpty() ? nom.trim() : video ? "video" : image ? "photo" : "document";
        String prefixe = video ? "Vidéo : " : image ? "Photo : " : "Document : ";
        pieceTexte.setText(prefixe + pieceNom + (taille > 0 ? ", " + Vues.taille(taille) : ""));
        barrePiece.setVisibility(View.VISIBLE);
        erreur.setVisibility(View.GONE);
        majEnvoyer();
    }

    private void retirerPiece() {
        piece = null;
        pieceNom = pieceMime = null;
        barrePiece.setVisibility(View.GONE);
        majEnvoyer();
    }

    // ---------------------------------------------------------------- gestes

    private void gestes(View v, Agents.Msg m) {
        if (m.j.optBoolean("supprime", false)) return;
        if (estProvisoire(m)) {
            if (!estEchec(m)) return;
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            String[] noms = {"Réessayer", "Supprimer"};
            new AlertDialog.Builder(a).setItems(noms, (d, k) -> {
                if (k == 0) reessayerEnvoi(m.id);
                else supprimerEnvoi(m);
            }).show();
            return;
        }
        v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        List<String> noms = new ArrayList<>();
        List<Runnable> faits = new ArrayList<>();
        noms.add("Répondre");
        faits.add(() -> repondre(m));
        noms.add("Réagir");
        faits.add(() -> reagir(m));
        String complet = (m.sujet != null && !m.sujet.isEmpty())
                ? (m.corps.isEmpty() ? m.sujet : m.sujet + "\n\n" + m.corps)
                : m.corps;
        if (!Agents.strip(complet).isEmpty()) {
            noms.add("Texte complet");
            faits.add(() -> dialogueTexteComplet(complet));
        }
        String copie = Agents.strip((m.sujet != null ? m.sujet + " : " : "") + m.corps);
        if (!copie.isEmpty()) {
            noms.add("Copier");
            faits.add(() -> copier(copie));
        }
        if (epingles.contains(m.id)) {
            noms.add("Désépingler");
            faits.add(() -> confirmerDesepingler(m.id));
        } else {
            noms.add("Épingler");
            faits.add(() -> ajouterEpingle(m.id));
        }
        noms.add("Transférer");
        faits.add(() -> dialogueTransferer(m));
        noms.add("Infos");
        faits.add(() -> dialogueInfos(m));
        if (ouvrable(m)) {
            noms.add("Ouvrir");
            faits.add(() -> ouvrir(m));
        }
        new AlertDialog.Builder(a).setItems(noms.toArray(new String[0]), (d, k) -> faits.get(k).run()).show();
    }

    private void citerParGlissement(Agents.Msg m) {
        liste.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        repondre(m);
    }

    /** Répondre cite le message (vraie citation WhatsApp) ; répondre à un agent le choisit comme destinataire. */
    private void repondre(Agents.Msg m) {
        reponseA = m;
        reponseTexte.setText((m.humain() ? "Réponse à ton message : " : "Réponse à " + m.nom + " : ")
                + Agents.extrait(Agents.resume(m), 90));
        barreReponse.setVisibility(View.VISIBLE);
        if (!m.humain()) {
            if ("techlead".equals(m.groupe) || "agy".equals(m.groupe)) choisirDestinataire(m.groupe);
            else if ("sessions".equals(m.groupe)) choisirDestinataire("note");
        }
        majApercuEnvoi();
        ouvrirClavier();
    }

    private void annulerReponse() {
        reponseA = null;
        barreReponse.setVisibility(View.GONE);
        majApercuEnvoi();
    }

    private void reagir(Agents.Msg m) {
        String actuelle = m.j.optString("reaction", "");
        LinearLayout rang = new LinearLayout(a);
        rang.setOrientation(LinearLayout.HORIZONTAL);
        rang.setGravity(Gravity.CENTER);
        rang.setPadding(dp(16), dp(8), dp(16), dp(8));
        AlertDialog.Builder b = new AlertDialog.Builder(a).setTitle("Réagir").setView(rang).setNegativeButton("Fermer", null);
        if (!actuelle.isEmpty()) b.setNeutralButton("Retirer", (d, k) -> envoyerReaction(m, ""));
        AlertDialog dialogue = b.create();
        for (String e : REACTIONS) {
            TextView t = Vues.texte(a, 24, Jetons.ENCRE);
            t.setText(e);
            t.setGravity(Gravity.CENTER);
            t.setBackground(Vues.touchable(a, e.equals(actuelle) ? Jetons.VERT_DOUX : 0, 24, 0));
            t.setOnClickListener(v -> {
                dialogue.dismiss();
                envoyerReaction(m, e);
            });
            rang.addView(t, new LinearLayout.LayoutParams(dp(48), dp(48)));
        }
        dialogue.show();
    }

    private void envoyerReaction(Agents.Msg m, String emoji) {
        lien.action(() -> Coeur.reagir(m.id, emoji), r -> {
            JSONObject n = r.optJSONObject("m");
            if (n != null) maj(n);
            else Vues.dire(a, "La réaction n'est pas partie : " + Lien.quelleErreur(r) + ".");
        });
    }

    private void copier(String texte) {
        ClipboardManager presse = a.getSystemService(ClipboardManager.class);
        if (presse == null) return;
        presse.setPrimaryClip(ClipData.newPlainText("Message", texte));
        if (Build.VERSION.SDK_INT < 33) Vues.dire(a, "Message copié.");   // Android 13 et plus le disent eux-mêmes
    }

    private void transferer(Agents.Msg m, String prefixe) {
        // 3.0.9 : la consigne et la ligne d'émotion ne partent pas avec le transfert
        lien.action(() -> Coeur.transferer(m.id, prefixe, Emotion.retirer(m.j.optString("texte", ""))), r -> {
            JSONObject n = r.optJSONObject("m");
            if (n == null) {
                Vues.dire(a, "Le transfert n'est pas parti : " + Lien.quelleErreur(r) + ".");
                return;
            }
            ajouter(n, true);
            allerEnBas();
        });
    }

    private void dialogueTexteComplet(String complet) {
        ScrollView scroll = new ScrollView(a);
        scroll.setPadding(dp(20), dp(12), dp(20), dp(8));
        TextView tv = Vues.texte(a, 15, Jetons.ENCRE);
        Vues.interligne(tv, 5);
        tv.setText(complet);
        tv.setTextIsSelectable(true);
        scroll.addView(tv, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(a)
                .setTitle("Texte complet")
                .setView(scroll)
                .setPositiveButton("Copier", (d, k) -> copier(complet))
                .setNegativeButton("Fermer", null)
                .show();
    }

    private void dialogueTransferer(Agents.Msg m) {
        boolean sansPrefixe = "audio".equals(m.type) || "sticker".equals(m.type);
        ScrollView scroll = new ScrollView(a);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(12), dp(20), dp(4));

        TextView extraitVue = Vues.texte(a, 13, Jetons.ENCRE2);
        Vues.interligne(extraitVue, 4);
        extraitVue.setBackground(Vues.forme(a, Jetons.SURFACE, 8, Jetons.FILET));
        extraitVue.setPadding(dp(12), dp(8), dp(12), dp(8));
        extraitVue.setText((m.humain() ? "Moi" : m.nom) + " : " + Agents.extrait(Agents.resume(m), 120));
        box.addView(extraitVue, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout rangDest = new LinearLayout(a);
        rangDest.setOrientation(LinearLayout.HORIZONTAL);
        rangDest.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lpd = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lpd.topMargin = dp(12);
        String[] cles = {"techlead", "agy", ""};
        String[] libelles = {"techlead", "agy", "Moi"};
        final String[] destChoisi = {"note".equals(destinataire) ? "" : destinataire};
        final Button[] boutons = new Button[cles.length];

        EditText champCommentaire = new EditText(a);
        champCommentaire.setHint("Commentaire (facultatif)");
        champCommentaire.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        champCommentaire.setTextColor(Jetons.ENCRE);
        champCommentaire.setHintTextColor(Jetons.DISCRET);
        champCommentaire.setTypeface(Vues.NORMAL);
        champCommentaire.setBackground(Vues.forme(a, Jetons.SURFACE, 10, Jetons.FILET));
        champCommentaire.setPadding(dp(12), dp(10), dp(12), dp(10));
        champCommentaire.setMaxLines(3);
        champCommentaire.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);

        TextView apercu = Vues.texte(a, 12, Jetons.DISCRET);
        Vues.interligne(apercu, 4);
        apercu.setMaxLines(3);
        apercu.setEllipsize(TextUtils.TruncateAt.END);

        Runnable majApercu = () -> {
            if (sansPrefixe) {
                apercu.setText("Part ainsi : "
                        + ("audio".equals(m.type) ? "[Message vocal transféré]" : "[Autocollant transféré]"));
                return;
            }
            String base = m.j.optString("texte", "");
            if (base.trim().isEmpty()) base = Agents.resume(m);
            String prefixe = construirePrefixeTransfert(destChoisi[0], champCommentaire.getText().toString());
            apercu.setText("Part ainsi : " + Agents.extrait((prefixe + base).trim(), 140));
        };

        for (int i = 0; i < cles.length; i++) {
            final int idx = i;
            Button b = Vues.pastille(a, libelles[i]);
            Vues.choisir(b, cles[i].equals(destChoisi[0]));
            b.setOnClickListener(v -> {
                destChoisi[0] = cles[idx];
                for (int j = 0; j < boutons.length; j++) Vues.choisir(boutons[j], j == idx);
                majApercu.run();
            });
            boutons[i] = b;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(dp(8));
            rangDest.addView(b, lp);
        }
        box.addView(rangDest, lpd);

        LinearLayout.LayoutParams lpc = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lpc.topMargin = dp(8);
        box.addView(champCommentaire, lpc);

        if (sansPrefixe) {
            champCommentaire.setEnabled(false);
            champCommentaire.setAlpha(0.5f);
            TextView note = Vues.texte(a, 12, Jetons.OCRE);
            Vues.interligne(note, 4);
            note.setText("Le préfixe n'est pas ajouté aux vocaux et autocollants.");
            LinearLayout.LayoutParams lpn = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lpn.topMargin = dp(8);
            box.addView(note, lpn);
        } else {
            champCommentaire.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int debut, int avant, int apres) {
                }

                @Override
                public void onTextChanged(CharSequence s, int debut, int avant, int apres) {
                }

                @Override
                public void afterTextChanged(Editable s) {
                    majApercu.run();
                }
            });
        }

        LinearLayout.LayoutParams lpa = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lpa.topMargin = dp(8);
        box.addView(apercu, lpa);
        majApercu.run();

        scroll.addView(box, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(a)
                .setTitle("Transférer")
                .setView(scroll)
                .setPositiveButton("Transférer", (d, k) -> {
                    String prefixe = sansPrefixe ? ""
                            : construirePrefixeTransfert(destChoisi[0], champCommentaire.getText().toString());
                    transferer(m, prefixe);
                })
                .setNegativeButton("Annuler", null)
                .show();
    }

    private static String construirePrefixeTransfert(String dest, String commentaire) {
        String c = commentaire == null ? "" : commentaire.trim();
        String d = dest == null ? "" : dest.trim();
        if (d.isEmpty() && c.isEmpty()) return "";
        if (c.isEmpty()) return d + " ";
        if (d.isEmpty()) return c + "\n";
        return d + " " + c + "\n";
    }

    private void dialogueInfos(Agents.Msg m) {
        ScrollView scroll = new ScrollView(a);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(12), dp(20), dp(4));
        AlertDialog dlg = new AlertDialog.Builder(a)
                .setTitle("Informations du message")
                .setView(scroll)
                .setNegativeButton("Fermer", null)
                .create();

        ajouterLigneInfo(box, "Auteur", m.humain() ? "Kevin (Moi)" : m.nom, false, null);
        String destInfo = m.dest;
        if ((destInfo == null || destInfo.isEmpty()) && m.humain() && "sessions".equals(m.groupe) && m.cible != null) {
            destInfo = m.cible.nom;
        }
        if (destInfo != null && !destInfo.isEmpty()) ajouterLigneInfo(box, "Destinataire", destInfo, false, null);
        if (m.sujet != null && !m.sujet.isEmpty()) ajouterLigneInfo(box, "Sujet", m.sujet, false, null);

        String nature = m.genre.equals(m.type) ? m.type : m.genre + " / " + m.type;
        if (m.j.optBoolean("modifie", false)) nature += " · modifié";
        if (m.j.optBoolean("transfere", false)) nature += " · transféré";
        ajouterLigneInfo(box, "Nature", nature, false, null);

        SimpleDateFormat fmt = FORMAT_INFO_DATE.get();
        ajouterLigneInfo(box, "Horodatage", fmt != null ? fmt.format(new Date(m.ts)) : Vues.datePrecise(m.ts),
                false, null);

        JSONObject ci = m.j.optJSONObject("cite");
        if (ci != null) {
            String citeId = ci.optString("id", "");
            String citeTxt = m.cible != null
                    ? (m.cible.humain() ? "Moi" : m.cible.nom) + " : " + Agents.extrait(Agents.resume(m.cible), 80)
                    : Agents.extrait(ci.optString("texte", "Message cité"), 80);
            if (citeTxt.trim().isEmpty()) citeTxt = "Message cité";
            Runnable surClic = citeId.isEmpty() ? null : () -> {
                dlg.dismiss();
                allerA(citeId);
            };
            ajouterLigneInfo(box, "Citation", citeTxt, false, surClic);
        }

        String pjNom = m.j.optString("nom", "").trim();
        String pjMime = m.j.optString("mime", "").trim();
        long pjTaille = m.j.optLong("taille", 0);
        long pjDuree = m.j.optLong("duree", 0);
        if (!"texte".equals(m.type) || !pjNom.isEmpty() || !pjMime.isEmpty() || pjTaille > 0) {
            List<String> pj = new ArrayList<>();
            if (!pjNom.isEmpty()) pj.add(pjNom);
            if (!pjMime.isEmpty()) pj.add(pjMime);
            if (pjTaille > 0) pj.add(Vues.taille(pjTaille));
            if (pjDuree > 0) pj.add(Vues.duree(pjDuree));
            ajouterLigneInfo(box, "Pièce jointe", pj.isEmpty() ? m.type : TextUtils.join(" · ", pj), false, null);
        }

        String reac = m.j.optString("reaction", "");
        ajouterLigneInfo(box, "Réaction", reac.isEmpty() ? "Aucune" : reac, false, null);
        ajouterLigneInfo(box, "Épinglé", epingles.contains(m.id) ? "Oui" : "Non", false, null);
        ajouterLigneInfo(box, "ID WhatsApp", m.id, true, null);

        scroll.addView(box, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        dlg.show();
    }

    private void ajouterLigneInfo(LinearLayout conteneur, String libelle, String valeur, boolean selectionnable,
                                  Runnable surClic) {
        LinearLayout bloc = new LinearLayout(a);
        bloc.setOrientation(LinearLayout.VERTICAL);
        TextView titre = Vues.titre(a, 12, Jetons.DISCRET);
        titre.setText(libelle);
        bloc.addView(titre);
        TextView val = Vues.texte(a, 14, surClic != null ? Jetons.VERT : Jetons.ENCRE);
        Vues.interligne(val, 4);
        val.setText(valeur);
        if (selectionnable) val.setTextIsSelectable(true);
        if (surClic != null) {
            bloc.setBackground(Vues.touchable(a, Jetons.SURFACE, 8, Jetons.FILET));
            bloc.setPadding(dp(10), dp(8), dp(10), dp(8));
            bloc.setOnClickListener(v -> surClic.run());
        }
        bloc.addView(val);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        conteneur.addView(bloc, lp);
    }

    private static boolean ouvrable(Agents.Msg m) {
        if (m.j.optBoolean("supprime", false)) return false;
        switch (m.type) {
            case "image":
            case "video":
            case "sticker":
            case "document":
            case "audio":
                return true;
            default:
                return false;
        }
    }

    private static final String[] EXTENSIONS_VISIONNEUSE = {
            ".pdf", ".html", ".htm", ".txt", ".md", ".log", ".csv",
            ".json", ".xml", ".py", ".java", ".js", ".css", ".sh"
    };

    private static boolean estMediaVisuel(Agents.Msg m) {
        return "image".equals(m.type) || "video".equals(m.type) || "sticker".equals(m.type);
    }

    private static boolean estLisibleEnVisionneuse(Agents.Msg m) {
        if ("audio".equals(m.type)) return true;
        if (!"document".equals(m.type)) return false;
        String mime = m.j.optString("mime", "").toLowerCase(Locale.ROOT).trim();
        if (mime.startsWith("audio/") || mime.startsWith("text/")
                || mime.contains("pdf") || mime.contains("html")
                || mime.contains("json") || mime.contains("xml")) {
            return true;
        }
        String nom = m.j.optString("nom", "").toLowerCase(Locale.ROOT).trim();
        for (String ext : EXTENSIONS_VISIONNEUSE) {
            if (nom.endsWith(ext)) return true;
        }
        return false;
    }

    private Intent intentionVisionneuse(Agents.Msg m) {
        return new Intent(a, Visionneuse.class)
                .putExtra(Visionneuse.ID, m.id)
                .putExtra(Visionneuse.TYPE, m.type)
                .putExtra(Visionneuse.NOM, m.j.optString("nom", ""))
                .putExtra(Visionneuse.MIME, m.j.optString("mime", ""));
    }

    /** Ouvre les médias visuels, l'audio et les documents lisibles dans la visionneuse interne ; les autres fichiers dans une autre application. */
    private void ouvrir(Agents.Msg m) {
        if (m == null || m.j == null) return;
        if (estMediaVisuel(m)) {
            List<String> ids = new ArrayList<>();
            List<String> types = new ArrayList<>();
            List<String> noms = new ArrayList<>();
            int index = -1;
            for (Agents.Msg item : tous) {
                if (item == null || item.j == null || item.j.optBoolean("supprime", false) || estProvisoire(item)) {
                    continue;
                }
                if (!estMediaVisuel(item) || item.id == null || item.id.isEmpty()) continue;
                if (item.id.equals(m.id)) index = ids.size();
                ids.add(item.id);
                types.add(item.type);
                noms.add(item.j.optString("nom", ""));
            }
            if (index < 0 && m.id != null && !m.id.isEmpty()) {
                index = ids.size();
                ids.add(m.id);
                types.add(m.type);
                noms.add(m.j.optString("nom", ""));
            }
            a.startActivity(intentionVisionneuse(m)
                    .putExtra(Visionneuse.LISTE_IDS, ids.toArray(new String[0]))
                    .putExtra(Visionneuse.LISTE_TYPES, types.toArray(new String[0]))
                    .putExtra(Visionneuse.LISTE_NOMS, noms.toArray(new String[0]))
                    .putExtra(Visionneuse.INDEX, Math.max(0, index)));
            return;
        }
        if (estLisibleEnVisionneuse(m)) {
            a.startActivity(intentionVisionneuse(m));
            return;
        }
        String nom = m.j.optString("nom", "");
        Vues.dire(a, nom.isEmpty() ? "Ouverture du fichier…" : "Ouverture de « " + nom + " »…");
        lien.action(() -> Coeur.media(m.id), r -> {
            String chemin = r.optString("chemin", "");
            if (chemin.isEmpty()) {
                Vues.dire(a, "Ce fichier ne s'ouvre pas : " + Lien.quelleErreur(r) + ".");
                return;
            }
            String mime = Intent.normalizeMimeType(r.optString("mime", m.j.optString("mime", "")));
            if (mime == null || mime.isEmpty()) mime = "application/octet-stream";
            Uri u;
            try {
                u = Fichiers.uri(a, chemin, r.optString("nom", nom), mime);
            } catch (IOException e) {
                Vues.dire(a, "Ce fichier n'est pas dans le dossier des médias de Faucon : il ne peut pas être prêté.");
                return;
            }
            Intent voir = new Intent(Intent.ACTION_VIEW).setDataAndType(u, mime)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try {
                a.startActivity(Intent.createChooser(voir, "Ouvrir avec"));   // la permission de lecture suit le choix
            } catch (ActivityNotFoundException e) {
                Vues.dire(a, "Aucune application de ce téléphone n'ouvre ce fichier.");
            }
        });
    }
}
