package pc.faucon.mobile;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Insets;
import android.graphics.Matrix;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.pdf.PdfRenderer;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.WindowInsets;
import android.webkit.MimeTypeMap;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.MediaController;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.VideoView;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import pc.faucon.coeur.Coeur;

/**
 * Visionneuse interne de Faucon Mobile : affiche les images avec zoom, vidéos, audio, pages HTML confinées,
 * documents PDF, fichiers texte et documents binaires, avec navigation entre médias et actions de partage,
 * d'enregistrement et d'ouverture externe.
 */
public final class Visionneuse extends Activity {
    static final String ID = "id", TYPE = "type", NOM = "nom";
    static final String MIME = "mime", LISTE_IDS = "liste_ids", LISTE_TYPES = "liste_types",
            LISTE_NOMS = "liste_noms", INDEX = "index";

    private static final int REQ_ENREGISTRER = 401;
    private static final int MAX_HTML_OCTETS = 2 * 1024 * 1024;
    private static final int MAX_TEXTE_OCTETS = 256 * 1024;
    private static final int FOND_BARRE = 0xCC17191c;
    private static final int FOND_PILULE = 0x9917191c;
    private static final int BORD_PILULE = 0x33ffffff;
    private static final int ONDE_CLAIRE = 0x33ffffff;

    private final Handler horloge = new Handler(Looper.getMainLooper());
    private final ExecutorService fondExec = Executors.newSingleThreadExecutor();
    private final Object pdfVerrou = new Object();

    private final List<String> listeIds = new ArrayList<>();
    private final List<String> listeTypes = new ArrayList<>();
    private final List<String> listeNoms = new ArrayList<>();

    private Lien lien;
    private FrameLayout scene;
    private FrameLayout contenu;
    private LinearLayout barre;
    private TextView titreVue;
    private Button btnPartager, btnEnregistrer, btnOuvrir;
    private TextView btnPrec, btnSuiv;
    private ProgressBar attente;
    private LinearLayout zoneErreur;
    private TextView message;
    private Button btnErreurOuvrir;

    private int indexCourant;
    private int generation;
    private int margeBarreHaut;
    private boolean contenuPleinEcran = true;

    private String cheminActuel = "";
    private String mimeActuel = "";
    private String nomActuel = "";
    private String typeActuel = "";
    private String cheminAEnregistrer = "";
    private boolean partageable;

    // État des lecteurs actifs (nettoyés à chaque changement d'élément et dans onDestroy)
    private VideoView video;
    private MediaController commandesVideo;
    private MediaPlayer audio;
    private Button boutonAudio;
    private Runnable majAudio;
    private WebView web;
    private ImageView imageVue;
    private Bitmap bitmapImage;
    private ListView listePdf;
    private LruCache<Integer, Bitmap> cachePdf;
    private ParcelFileDescriptor pdfPfd;
    private PdfRenderer pdfRenderer;
    private ExecutorService pdfExec;
    private volatile boolean pdfFerme;

    @Override
    protected void onCreate(Bundle etat) {
        super.onCreate(etat);
        lien = Lien.de(this);
        lien.demarrer();

        lireExtras(getIntent());
        if (listeIds.isEmpty()) {
            finish();
            return;
        }

        construireInterface();
        chargerElement();
    }

    @Override
    protected void onStart() {
        super.onStart();
        lien.visible(true);
    }

    @Override
    protected void onStop() {
        lien.visible(false);
        super.onStop();
    }

    @Override
    protected void onPause() {
        if (video != null && video.isPlaying()) video.pause();
        if (audio != null) {
            try {
                if (audio.isPlaying()) audio.pause();
            } catch (IllegalStateException ignored) {
            }
        }
        if (boutonAudio != null) boutonAudio.setText("Lire");
        arreterMajAudio();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        generation++;
        libererContenu();
        fondExec.shutdownNow();
        super.onDestroy();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_ENREGISTRER || resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        final Uri dest = data.getData();
        final String source = !cheminAEnregistrer.isEmpty() ? cheminAEnregistrer : cheminActuel;
        if (source.isEmpty()) {
            Vues.dire(this, "Fichier introuvable.");
            return;
        }
        fondExec.execute(() -> {
            boolean ok = copierVersUri(source, dest);
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    Vues.dire(this, ok ? "Fichier enregistré." : "Impossible d'enregistrer ce fichier.");
                }
            });
        });
    }

    // ---------------------------------------------------------------- interface

    private void construireInterface() {
        int dp48 = Jetons.dp(this, 48), dp16 = Jetons.dp(this, 16), dp8 = Jetons.dp(this, 8);
        FrameLayout racine = new FrameLayout(this);
        racine.setBackgroundColor(Jetons.ENCRE);

        scene = new FrameLayout(this);
        contenu = new FrameLayout(this);
        scene.addView(contenu, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        attente = new ProgressBar(this);
        attente.setIndeterminateTintList(ColorStateList.valueOf(Jetons.PAGE));
        attente.setContentDescription("Téléchargement en cours");
        scene.addView(attente, new FrameLayout.LayoutParams(dp48, dp48, Gravity.CENTER));

        zoneErreur = new LinearLayout(this);
        zoneErreur.setOrientation(LinearLayout.VERTICAL);
        zoneErreur.setGravity(Gravity.CENTER);
        zoneErreur.setPadding(Jetons.dp(this, 24), dp16, Jetons.dp(this, 24), dp16);
        zoneErreur.setVisibility(View.GONE);

        message = Vues.texte(this, 15, Jetons.PAGE);
        Vues.interligne(message, 6);
        message.setGravity(Gravity.CENTER);
        zoneErreur.addView(message);

        btnErreurOuvrir = Vues.bouton(this, "Ouvrir ailleurs", true);
        btnErreurOuvrir.setVisibility(View.GONE);
        btnErreurOuvrir.setOnClickListener(v -> ouvrirExterne());
        LinearLayout.LayoutParams lpErr = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpErr.topMargin = dp16;
        zoneErreur.addView(btnErreurOuvrir, lpErr);
        scene.addView(zoneErreur, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        racine.addView(scene, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        barre = construireBarre();
        barre.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int h = b - t;
            if (h > 0 && h != margeBarreHaut) {
                margeBarreHaut = h;
                appliquerMargeContenu();
            }
        });
        racine.addView(barre, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        btnPrec = boutonNav("‹", "Élément précédent", -1);
        FrameLayout.LayoutParams lpPrec = new FrameLayout.LayoutParams(dp48, dp48, Gravity.CENTER_VERTICAL | Gravity.START);
        lpPrec.setMargins(dp8, 0, dp8, 0);
        racine.addView(btnPrec, lpPrec);

        btnSuiv = boutonNav("›", "Élément suivant", 1);
        FrameLayout.LayoutParams lpSuiv = new FrameLayout.LayoutParams(dp48, dp48, Gravity.CENTER_VERTICAL | Gravity.END);
        lpSuiv.setMargins(dp8, 0, dp8, 0);
        racine.addView(btnSuiv, lpSuiv);

        setContentView(racine);

        if (Build.VERSION.SDK_INT >= 35) {
            racine.setOnApplyWindowInsetsListener((v, ins) -> {
                Insets b = ins.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                v.setPadding(b.left, b.top, b.right, b.bottom);
                return WindowInsets.CONSUMED;
            });
        }
    }

    private LinearLayout construireBarre() {
        int dp4 = Jetons.dp(this, 4), dp8 = Jetons.dp(this, 8), dp48 = Jetons.dp(this, 48);
        boolean large = getResources().getConfiguration().screenWidthDp >= 520;

        LinearLayout conteneur = new LinearLayout(this);
        conteneur.setOrientation(LinearLayout.VERTICAL);
        conteneur.setBackgroundColor(FOND_BARRE);
        conteneur.setPadding(dp4, dp4, dp8, dp4);

        LinearLayout ligneHaut = new LinearLayout(this);
        ligneHaut.setOrientation(LinearLayout.HORIZONTAL);
        ligneHaut.setGravity(Gravity.CENTER_VERTICAL);

        ImageButton fermer = Vues.icone(this, R.drawable.ic_fermer, "Fermer", Jetons.PAGE);
        fermer.setOnClickListener(v -> finish());
        ligneHaut.addView(fermer, new LinearLayout.LayoutParams(dp48, dp48));

        titreVue = Vues.titre(this, 16, Jetons.PAGE);
        titreVue.setSingleLine(true);
        titreVue.setEllipsize(TextUtils.TruncateAt.END);
        titreVue.setPadding(dp4, 0, dp8, 0);
        ligneHaut.addView(titreVue, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        btnPartager = boutonBarre("Partager", v -> partager());
        btnEnregistrer = boutonBarre("Enregistrer", v -> enregistrer());
        btnOuvrir = boutonBarre("Ouvrir", v -> ouvrirExterne());

        if (large) {
            ligneHaut.addView(btnPartager);
            ligneHaut.addView(btnEnregistrer);
            ligneHaut.addView(btnOuvrir);
            conteneur.addView(ligneHaut);
        } else {
            conteneur.addView(ligneHaut);
            LinearLayout ligneActions = new LinearLayout(this);
            ligneActions.setOrientation(LinearLayout.HORIZONTAL);
            ligneActions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            ligneActions.addView(btnPartager);
            ligneActions.addView(btnEnregistrer);
            ligneActions.addView(btnOuvrir);
            conteneur.addView(ligneActions);
        }
        return conteneur;
    }

    private Button boutonBarre(String libelle, View.OnClickListener action) {
        Button b = new Button(this);
        b.setText(libelle);
        b.setAllCaps(false);
        b.setSingleLine(true);
        b.setTypeface(Vues.MOYEN);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setTextColor(Jetons.PAGE);
        b.setStateListAnimator(null);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(Jetons.dp(this, 48));
        b.setMinimumHeight(Jetons.dp(this, 48));
        int px = Jetons.dp(this, 10);
        b.setPadding(px, 0, px, 0);
        b.setGravity(Gravity.CENTER);
        b.setBackground(new android.graphics.drawable.RippleDrawable(
                ColorStateList.valueOf(ONDE_CLAIRE), null, null));
        b.setOnClickListener(action);
        return b;
    }

    private TextView boutonNav(String symbole, String description, int delta) {
        TextView b = Vues.titre(this, 24, Jetons.PAGE);
        b.setText(symbole);
        b.setGravity(Gravity.CENTER);
        b.setContentDescription(description);
        b.setBackground(Vues.forme(this, FOND_PILULE, 24, BORD_PILULE));
        b.setOnClickListener(v -> naviguer(delta));
        return b;
    }

    private void appliquerMargeContenu() {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) contenu.getLayoutParams();
        int cible = contenuPleinEcran ? 0 : margeBarreHaut;
        if (lp.topMargin != cible) {
            lp.topMargin = cible;
            contenu.setLayoutParams(lp);
        }
    }

    // ---------------------------------------------------------------- navigation et extras

    private void lireExtras(Intent it) {
        if (it == null) return;
        List<String> ids = lireListe(it, LISTE_IDS);
        List<String> types = lireListe(it, LISTE_TYPES);
        List<String> noms = lireListe(it, LISTE_NOMS);
        String idSimple = safe(it.getStringExtra(ID));
        String typeSimple = safe(it.getStringExtra(TYPE));
        String nomSimple = safe(it.getStringExtra(NOM));

        if (!ids.isEmpty()) {
            for (int i = 0; i < ids.size(); i++) {
                String id = safe(ids.get(i));
                if (id.isEmpty()) continue;
                listeIds.add(id);
                listeTypes.add(i < types.size() ? safe(types.get(i)) : "");
                listeNoms.add(i < noms.size() ? safe(noms.get(i)) : "");
            }
        }
        if (listeIds.isEmpty() && !idSimple.isEmpty()) {
            listeIds.add(idSimple);
            listeTypes.add(typeSimple);
            listeNoms.add(nomSimple);
        }
        if (listeIds.isEmpty()) return;

        int idx = it.getIntExtra(INDEX, -1);
        if (idx < 0 || idx >= listeIds.size()) {
            int trouve = !idSimple.isEmpty() ? listeIds.indexOf(idSimple) : -1;
            idx = trouve >= 0 ? trouve : 0;
        }
        indexCourant = idx;
    }

    private static List<String> lireListe(Intent it, String cle) {
        ArrayList<String> al = it.getStringArrayListExtra(cle);
        if (al != null) return al;
        String[] tab = it.getStringArrayExtra(cle);
        return tab != null ? Arrays.asList(tab) : new ArrayList<>();
    }

    private void naviguer(int delta) {
        int cible = indexCourant + delta;
        if (cible < 0 || cible >= listeIds.size()) return;
        indexCourant = cible;
        chargerElement();
    }

    private void chargerElement() {
        final int gen = ++generation;
        libererContenu();

        String id = listeIds.get(indexCourant);
        typeActuel = listeTypes.get(indexCourant);
        nomActuel = listeNoms.get(indexCourant);
        cheminActuel = "";
        mimeActuel = listeIds.size() == 1 ? safe(getIntent().getStringExtra(MIME)) : "";
        partageable = false;

        contenuPleinEcran = true;
        appliquerMargeContenu();

        attente.setVisibility(View.VISIBLE);
        zoneErreur.setVisibility(View.GONE);
        btnErreurOuvrir.setVisibility(View.GONE);

        mettreAJourBarre();
        mettreAJourNavigation();

        lien.action(() -> Coeur.media(id), r -> afficher(gen, r));
    }

    private void mettreAJourNavigation() {
        boolean multiple = listeIds.size() > 1;
        btnPrec.setVisibility(multiple ? View.VISIBLE : View.GONE);
        btnSuiv.setVisibility(multiple ? View.VISIBLE : View.GONE);
        if (multiple) {
            Vues.activer(btnPrec, indexCourant > 0);
            Vues.activer(btnSuiv, indexCourant < listeIds.size() - 1);
        }
    }

    private void mettreAJourBarre() {
        String base = nomActuel;
        if (base.isEmpty() && !cheminActuel.isEmpty()) base = new File(cheminActuel).getName();
        if (base.isEmpty()) base = typeLisibleSecours();
        String titre = listeIds.size() > 1
                ? base + " · " + (indexCourant + 1) + "/" + listeIds.size()
                : base;
        titreVue.setText(titre);

        boolean pret = !cheminActuel.isEmpty();
        btnEnregistrer.setVisibility(View.VISIBLE);
        Vues.activer(btnEnregistrer, pret);

        if (!pret) {
            btnPartager.setVisibility(View.VISIBLE);
            btnOuvrir.setVisibility(View.VISIBLE);
            Vues.activer(btnPartager, false);
            Vues.activer(btnOuvrir, false);
        } else if (partageable) {
            btnPartager.setVisibility(View.VISIBLE);
            btnOuvrir.setVisibility(View.VISIBLE);
            Vues.activer(btnPartager, true);
            Vues.activer(btnOuvrir, true);
        } else {
            btnPartager.setVisibility(View.GONE);
            btnOuvrir.setVisibility(View.GONE);
        }
    }

    private String typeLisibleSecours() {
        if ("image".equals(typeActuel) || "sticker".equals(typeActuel)) return "Image";
        if ("video".equals(typeActuel)) return "Vidéo";
        if ("audio".equals(typeActuel)) return "Audio";
        return "Document";
    }

    // ---------------------------------------------------------------- aiguillage média

    private void afficher(int gen, JSONObject r) {
        if (gen != generation || isFinishing() || isDestroyed()) return;
        attente.setVisibility(View.GONE);

        String chemin = r.optString("chemin", "");
        if (chemin.isEmpty()) {
            montrerErreur("Ce média ne s'ouvre pas : " + Lien.quelleErreur(r) + ".", false);
            return;
        }
        File fichier = new File(chemin);
        if (!fichier.isFile()) {
            montrerErreur("Ce fichier est introuvable sur ce téléphone.", false);
            return;
        }

        cheminActuel = chemin;
        String nomReponse = safe(r.optString("nom", ""));
        if (nomActuel.isEmpty() && !nomReponse.isEmpty()) nomActuel = nomReponse;
        String nomEffectif = !nomActuel.isEmpty() ? nomActuel : fichier.getName();

        mimeActuel = resoudreMime(chemin, nomEffectif, safe(r.optString("mime", "")));
        partageable = verifierPartageable();
        mettreAJourBarre();

        String m = mimeActuel;
        String nb = nomEffectif.toLowerCase(Locale.ROOT);
        if (estImage(m, typeActuel, nb)) {
            preparerImage(gen, chemin, nomEffectif);
        } else if (estVideo(m, typeActuel)) {
            afficherVideo(chemin);
        } else if (estAudio(m, typeActuel)) {
            afficherAudio(chemin, nomEffectif, m);
        } else if (estHtml(m, nb)) {
            preparerHtml(gen, chemin);
        } else if (estPdf(m, nb)) {
            afficherPdf(chemin);
        } else if (estTexte(m, nb)) {
            preparerTexte(gen, chemin, nomEffectif, m, nb);
        } else {
            afficherBinaire(fichier, nomEffectif, m);
        }
    }

    private boolean verifierPartageable() {
        try {
            Fichiers.uri(this, cheminActuel, nomActuel, mimeActuel);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private String resoudreMime(String chemin, String nom, String mimeCoeur) {
        String brut = !mimeCoeur.isEmpty() ? mimeCoeur : mimeActuel;
        String norm = Intent.normalizeMimeType(brut);
        if (norm != null && !norm.isEmpty() && !"application/octet-stream".equals(norm)) {
            return norm;
        }
        String ext = extension(nom);
        if (ext.isEmpty()) ext = extension(chemin);
        String connu = mimeParExtension(ext);
        if (!connu.isEmpty()) return connu;
        if (!ext.isEmpty()) {
            String sys = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
            if (sys != null && !sys.isEmpty()) return sys;
        }
        return norm != null && !norm.isEmpty() ? norm : "application/octet-stream";
    }

    private static String mimeParExtension(String ext) {
        switch (ext) {
            case "html":
            case "htm":
                return "text/html";
            case "pdf":
                return "application/pdf";
            case "txt":
            case "log":
            case "md":
            case "py":
            case "java":
            case "sh":
                return "text/plain";
            case "csv":
                return "text/csv";
            case "json":
                return "application/json";
            case "xml":
                return "application/xml";
            case "js":
                return "application/javascript";
            case "css":
                return "text/css";
            default:
                return "";
        }
    }

    private static boolean estImage(String mime, String type, String nomBas) {
        if (mime.startsWith("image/")) return true;
        boolean generique = mime.isEmpty() || "application/octet-stream".equals(mime);
        if (generique && ("image".equals(type) || "sticker".equals(type))) return true;
        return aSuffixe(nomBas, ".jpg", ".jpeg", ".png", ".webp", ".gif", ".bmp");
    }

    private static boolean estVideo(String mime, String type) {
        if (mime.startsWith("video/")) return true;
        boolean generique = mime.isEmpty() || "application/octet-stream".equals(mime);
        return generique && "video".equals(type);
    }

    private static boolean estAudio(String mime, String type) {
        if (mime.startsWith("audio/")) return true;
        boolean generique = mime.isEmpty() || "application/octet-stream".equals(mime);
        return generique && "audio".equals(type);
    }

    private static boolean estHtml(String mime, String nomBas) {
        return "text/html".equals(mime) || "application/xhtml+xml".equals(mime)
                || aSuffixe(nomBas, ".html", ".htm");
    }

    private static boolean estPdf(String mime, String nomBas) {
        return "application/pdf".equals(mime) || nomBas.endsWith(".pdf");
    }

    private static boolean estTexte(String mime, String nomBas) {
        if (mime.startsWith("text/") || "application/json".equals(mime)
                || "application/javascript".equals(mime) || "application/xml".equals(mime)) {
            return true;
        }
        return aSuffixe(nomBas, ".txt", ".md", ".log", ".csv", ".json", ".xml",
                ".py", ".java", ".js", ".css", ".sh");
    }

    // ---------------------------------------------------------------- lecteur image avec zoom

    private void preparerImage(int gen, String chemin, String nom) {
        attente.setVisibility(View.VISIBLE);
        DisplayMetrics ecran = getResources().getDisplayMetrics();
        final int largeur = ecran.widthPixels, hauteur = ecran.heightPixels;
        fondExec.execute(() -> {
            Bitmap b = decoderImageEchantillonnee(chemin, largeur, hauteur);
            runOnUiThread(() -> {
                if (gen != generation || isFinishing() || isDestroyed()) {
                    if (b != null) b.recycle();
                    return;
                }
                attente.setVisibility(View.GONE);
                if (b == null) {
                    montrerErreur("Cette image est illisible sur ce téléphone.", partageable);
                    return;
                }
                afficherImage(b, nom);
            });
        });
    }

    /** Décodage échantillonné à la taille de l'écran pour préserver la mémoire. */
    private static Bitmap decoderImageEchantillonnee(String chemin, int largeurMax, int hauteurMax) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(chemin, o);
        if (o.outWidth <= 0 || o.outHeight <= 0) return null;
        int n = 1;
        while (o.outWidth / (n * 2) >= largeurMax || o.outHeight / (n * 2) >= hauteurMax) n *= 2;
        BitmapFactory.Options d = new BitmapFactory.Options();
        d.inSampleSize = n;
        try {
            return BitmapFactory.decodeFile(chemin, d);
        } catch (OutOfMemoryError e) {
            return null;
        }
    }

    private void afficherImage(Bitmap b, String nom) {
        bitmapImage = b;
        ImageZoom iv = new ImageZoom(this);
        iv.setImageBitmap(b);
        iv.setContentDescription(!nom.isEmpty() ? nom : "Photo de la conversation");
        imageVue = iv;
        monterContenu(iv, true);
    }

    // ---------------------------------------------------------------- lecteur vidéo

    private void afficherVideo(String chemin) {
        video = new VideoView(this);
        commandesVideo = new MediaController(this);
        commandesVideo.setAnchorView(video);
        video.setMediaController(commandesVideo);
        video.setOnPreparedListener(mp -> {
            if (video != null) video.start();
        });
        video.setOnErrorListener((mp, quoi, detail) -> {
            montrerErreur("Cette vidéo ne se lit pas sur ce téléphone.", partageable);
            return true;
        });
        video.setVideoPath(chemin);
        FrameLayout conteneur = new FrameLayout(this);
        conteneur.addView(video, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        monterContenu(conteneur, true);
    }

    // ---------------------------------------------------------------- lecteur audio

    private void afficherAudio(String chemin, String nom, String mime) {
        int dp12 = Jetons.dp(this, 12), dp16 = Jetons.dp(this, 16), dp24 = Jetons.dp(this, 24);
        FrameLayout enveloppe = new FrameLayout(this);
        enveloppe.setPadding(dp24, dp24, dp24, dp24);

        LinearLayout carte = new LinearLayout(this);
        carte.setOrientation(LinearLayout.VERTICAL);
        carte.setPadding(dp24, dp24, dp24, dp24);
        carte.setBackground(Vues.forme(this, Jetons.PAGE, 16, Jetons.FILET));

        TextView titre = Vues.titre(this, 16, Jetons.ENCRE);
        titre.setText(nom);
        titre.setMaxLines(2);
        titre.setEllipsize(TextUtils.TruncateAt.END);
        titre.setGravity(Gravity.CENTER_HORIZONTAL);
        carte.addView(titre);

        TextView sousTitre = Vues.texte(this, 13, Jetons.DISCRET);
        sousTitre.setText(Fil.typeLisible(mime, nom) + " · " + Vues.taille(new File(chemin).length()));
        sousTitre.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams lpSous = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpSous.topMargin = Jetons.dp(this, 4);
        carte.addView(sousTitre, lpSous);

        SeekBar barreTemps = new SeekBar(this);
        barreTemps.setProgressTintList(ColorStateList.valueOf(Jetons.VERT));
        barreTemps.setThumbTintList(ColorStateList.valueOf(Jetons.VERT));
        barreTemps.setEnabled(false);
        LinearLayout.LayoutParams lpSeek = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpSeek.topMargin = dp24;
        carte.addView(barreTemps, lpSeek);

        TextView duree = Vues.texte(this, 13, Jetons.ENCRE2);
        duree.setText("0:00 / 0:00");
        duree.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams lpDuree = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpDuree.topMargin = dp12;
        carte.addView(duree, lpDuree);

        Button boutonLecture = Vues.bouton(this, "Lire", true);
        Vues.activer(boutonLecture, false);
        boutonAudio = boutonLecture;
        LinearLayout.LayoutParams lpBtn = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpBtn.gravity = Gravity.CENTER_HORIZONTAL;
        lpBtn.topMargin = dp16;
        carte.addView(boutonLecture, lpBtn);

        enveloppe.addView(carte, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        monterContenu(enveloppe, false);

        configurerMediaPlayer(chemin, barreTemps, duree, boutonLecture);
    }

    private void configurerMediaPlayer(String chemin, SeekBar barreTemps, TextView duree, Button bouton) {
        final int gen = generation;
        final boolean[] enGlisse = {false};
        final int[] totalMs = {0};

        MediaPlayer mp = new MediaPlayer();
        audio = mp;
        majAudio = new Runnable() {
            @Override
            public void run() {
                if (gen != generation || audio != mp) return;
                try {
                    if (!enGlisse[0]) {
                        int pos = mp.getCurrentPosition();
                        barreTemps.setProgress(pos);
                        duree.setText(Vues.duree(pos / 1000L) + " / " + Vues.duree(totalMs[0] / 1000L));
                    }
                    if (mp.isPlaying()) horloge.postDelayed(this, 250);
                } catch (IllegalStateException ignored) {
                }
            }
        };

        mp.setOnPreparedListener(player -> {
            if (gen != generation || audio != mp) return;
            totalMs[0] = Math.max(0, player.getDuration());
            barreTemps.setMax(totalMs[0]);
            barreTemps.setEnabled(true);
            Vues.activer(bouton, true);
            duree.setText("0:00 / " + Vues.duree(totalMs[0] / 1000L));
            player.start();
            bouton.setText("Pause");
            horloge.post(majAudio);
        });
        mp.setOnCompletionListener(player -> {
            if (gen != generation || audio != mp) return;
            arreterMajAudio();
            barreTemps.setProgress(0);
            try {
                player.seekTo(0);
            } catch (IllegalStateException ignored) {
            }
            duree.setText("0:00 / " + Vues.duree(totalMs[0] / 1000L));
            bouton.setText("Lire");
        });
        mp.setOnErrorListener((player, what, extra) -> {
            if (gen != generation) return true;
            montrerErreur("Ce fichier audio ne se lit pas sur ce téléphone.", partageable);
            return true;
        });

        bouton.setOnClickListener(v -> {
            if (audio != mp) return;
            try {
                if (mp.isPlaying()) {
                    mp.pause();
                    arreterMajAudio();
                    bouton.setText("Lire");
                } else {
                    mp.start();
                    bouton.setText("Pause");
                    horloge.post(majAudio);
                }
            } catch (IllegalStateException ignored) {
            }
        });

        barreTemps.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    duree.setText(Vues.duree(progress / 1000L) + " / " + Vues.duree(totalMs[0] / 1000L));
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                enGlisse[0] = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                enGlisse[0] = false;
                if (audio == mp) {
                    try {
                        mp.seekTo(seekBar.getProgress());
                    } catch (IllegalStateException ignored) {
                    }
                }
            }
        });

        try {
            mp.setDataSource(chemin);
            mp.prepareAsync();
        } catch (IOException | IllegalArgumentException | SecurityException e) {
            montrerErreur("Ce fichier audio ne se lit pas sur ce téléphone.", partageable);
        }
    }

    private void arreterMajAudio() {
        if (majAudio != null) horloge.removeCallbacks(majAudio);
    }

    // ---------------------------------------------------------------- lecteur HTML confiné

    private void preparerHtml(int gen, String chemin) {
        attente.setVisibility(View.VISIBLE);
        fondExec.execute(() -> {
            LectureOctets lec = lireOctets(chemin, MAX_HTML_OCTETS);
            runOnUiThread(() -> {
                if (gen != generation || isFinishing() || isDestroyed()) return;
                attente.setVisibility(View.GONE);
                if (lec == null) {
                    montrerErreur("Impossible de lire cette page HTML.", partageable);
                    return;
                }
                afficherHtml(new String(lec.donnees, StandardCharsets.UTF_8));
            });
        });
    }

    private void afficherHtml(String html) {
        WebView w = new WebView(this);
        w.setBackgroundColor(Jetons.PAGE);
        WebSettings ws = w.getSettings();
        ws.setAllowFileAccess(false);
        ws.setAllowContentAccess(false);
        ws.setAllowFileAccessFromFileURLs(false);
        ws.setAllowUniversalAccessFromFileURLs(false);
        ws.setBlockNetworkLoads(true);
        ws.setBlockNetworkImage(true);
        ws.setCacheMode(WebSettings.LOAD_NO_CACHE);
        ws.setJavaScriptEnabled(true);
        ws.setBuiltInZoomControls(true);
        ws.setDisplayZoomControls(false);
        ws.setLoadWithOverviewMode(true);
        ws.setUseWideViewPort(true);

        w.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return new WebResourceResponse("text/plain", "UTF-8", new ByteArrayInputStream(new byte[0]));
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri u = request != null ? request.getUrl() : null;
                if (u == null) return true;
                String scheme = u.getScheme() != null ? u.getScheme().toLowerCase(Locale.ROOT) : "";
                boolean externe = "http".equals(scheme) || "https".equals(scheme);
                if (externe && !"faucon.local".equalsIgnoreCase(u.getHost()) && request.hasGesture()) {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, u));
                    } catch (ActivityNotFoundException e) {
                        Vues.dire(Visionneuse.this, "Aucune application n'ouvre ce lien.");
                    }
                }
                return true;
            }
        });

        // shouldInterceptRequest ne voit ni les WebSocket ni les envois de formulaire : la politique de contenu les
        // ferme aussi. Les scripts et styles écrits dans la page restent permis (graphiques des relevés).
        String csp = "<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; "
                + "script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data:; font-src data:; "
                + "media-src data:; connect-src 'none'; form-action 'none'; frame-src 'none'\">";
        w.loadDataWithBaseURL("https://faucon.local/", csp + html, "text/html", "UTF-8", null);
        web = w;
        monterContenu(w, false);
    }

    // ---------------------------------------------------------------- lecteur PDF

    private void afficherPdf(String chemin) {
        ParcelFileDescriptor pfd = null;
        PdfRenderer renderer = null;
        try {
            pfd = ParcelFileDescriptor.open(new File(chemin), ParcelFileDescriptor.MODE_READ_ONLY);
            renderer = new PdfRenderer(pfd);
            int total = renderer.getPageCount();
            if (total <= 0) {
                fermerPdfBrut(renderer, pfd);
                montrerErreur("Ce document PDF ne contient aucune page.", partageable);
                return;
            }
            pdfPfd = pfd;
            pdfRenderer = renderer;
            pdfFerme = false;
            pdfExec = Executors.newSingleThreadExecutor();
            cachePdf = new LruCache<Integer, Bitmap>(16 * 1024 * 1024) {
                @Override
                protected int sizeOf(Integer key, Bitmap value) {
                    return value.getAllocationByteCount();
                }
            };

            int dp12 = Jetons.dp(this, 12), dp16 = Jetons.dp(this, 16);
            FrameLayout conteneur = new FrameLayout(this);
            conteneur.setBackgroundColor(Jetons.SURFACE);

            ListView lv = new ListView(this);
            lv.setDivider(new ColorDrawable(0));
            lv.setDividerHeight(dp12);
            lv.setClipToPadding(false);
            lv.setPadding(dp12, dp12, dp12, Jetons.dp(this, 64));
            lv.setSelector(new ColorDrawable(0));

            TextView indicateur = Vues.titre(this, 13, Jetons.PAGE);
            indicateur.setText("Page 1 / " + total);
            indicateur.setBackground(Vues.forme(this, FOND_BARRE, 16, 0));
            indicateur.setPadding(dp12, Jetons.dp(this, 6), dp12, Jetons.dp(this, 6));

            int largeurPage = Math.max(320, getResources().getDisplayMetrics().widthPixels - dp12 * 2);
            lv.setAdapter(new AdaptateurPdf(total, largeurPage));
            lv.setOnScrollListener(new AbsListView.OnScrollListener() {
                @Override
                public void onScrollStateChanged(AbsListView view, int scrollState) {
                }

                @Override
                public void onScroll(AbsListView view, int firstVisibleItem, int visibleItemCount, int totalItemCount) {
                    if (totalItemCount <= 0) return;
                    int page = firstVisibleItem;
                    if (view.getChildCount() > 1 && firstVisibleItem + 1 < totalItemCount) {
                        View premier = view.getChildAt(0);
                        if (premier != null && premier.getBottom() < view.getHeight() / 3) {
                            page = firstVisibleItem + 1;
                        }
                    }
                    indicateur.setText("Page " + (page + 1) + " / " + totalItemCount);
                }
            });

            conteneur.addView(lv, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            FrameLayout.LayoutParams lpInd = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            lpInd.bottomMargin = dp16;
            conteneur.addView(indicateur, lpInd);

            listePdf = lv;
            monterContenu(conteneur, false);
        } catch (Exception e) {
            fermerPdfBrut(renderer, pfd);
            montrerErreur("Impossible d'afficher ce PDF dans Williams.", partageable);
        }
    }

    private static void fermerPdfBrut(PdfRenderer r, ParcelFileDescriptor pfd) {
        if (r != null) {
            try {
                r.close();
            } catch (Exception ignored) {
            }
        }
        if (pfd != null) {
            try {
                pfd.close();
            } catch (IOException ignored) {
            }
        }
    }

    private final class AdaptateurPdf extends BaseAdapter {
        private final int total;
        private final int largeurMax;
        private final float[] ratios;

        AdaptateurPdf(int total, int largeurMax) {
            this.total = total;
            this.largeurMax = Math.min(largeurMax, 1600);
            this.ratios = new float[total];
            Arrays.fill(this.ratios, 1.414f);
        }

        @Override
        public int getCount() {
            return total;
        }

        @Override
        public Object getItem(int position) {
            return position;
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            LinearLayout carte;
            ImageView iv;
            TextView pied;
            if (convertView instanceof LinearLayout) {
                carte = (LinearLayout) convertView;
                iv = (ImageView) carte.getChildAt(0);
                pied = (TextView) carte.getChildAt(1);
            } else {
                carte = new LinearLayout(Visionneuse.this);
                carte.setOrientation(LinearLayout.VERTICAL);
                carte.setBackground(Vues.forme(Visionneuse.this, Jetons.PAGE, 8, Jetons.FILET));
                int dp8 = Jetons.dp(Visionneuse.this, 8);

                iv = new ImageView(Visionneuse.this);
                iv.setAdjustViewBounds(true);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                carte.addView(iv, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                pied = Vues.texte(Visionneuse.this, 12, Jetons.DISCRET);
                pied.setGravity(Gravity.END);
                pied.setPadding(dp8, Jetons.dp(Visionneuse.this, 4), dp8, dp8);
                carte.addView(pied, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }

            iv.setTag(position);
            pied.setText("Page " + (position + 1) + " / " + total);
            Bitmap pret = cachePdf != null ? cachePdf.get(position) : null;
            if (pret != null && !pret.isRecycled()) {
                iv.setMinimumHeight(0);
                iv.setImageBitmap(pret);
            } else {
                iv.setImageDrawable(null);
                iv.setMinimumHeight(Math.round(largeurMax * ratios[position]));
                lancerRenduPage(position, iv);
            }
            return carte;
        }

        private void lancerRenduPage(int position, ImageView cible) {
            ExecutorService ex = pdfExec;
            if (ex == null || pdfFerme) return;
            ex.execute(() -> {
                Bitmap rendu = rendrePagePdf(position);
                if (rendu == null) return;
                runOnUiThread(() -> {
                    if (pdfFerme || cachePdf == null) {
                        rendu.recycle();
                        return;
                    }
                    cachePdf.put(position, rendu);
                    ratios[position] = (float) rendu.getHeight() / Math.max(1, rendu.getWidth());
                    if (Integer.valueOf(position).equals(cible.getTag())) {
                        cible.setMinimumHeight(0);
                        cible.setImageBitmap(rendu);
                    }
                });
            });
        }

        private Bitmap rendrePagePdf(int position) {
            synchronized (pdfVerrou) {
                if (pdfFerme || pdfRenderer == null) return null;
                PdfRenderer.Page page = null;
                try {
                    page = pdfRenderer.openPage(position);
                    int w = largeurMax;
                    int h = Math.max(1, Math.round(w * (float) page.getHeight() / Math.max(1, page.getWidth())));
                    Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                    new Canvas(b).drawColor(Jetons.PAGE);
                    page.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                    return b;
                } catch (Exception | OutOfMemoryError e) {
                    return null;
                } finally {
                    if (page != null) page.close();
                }
            }
        }
    }

    // ---------------------------------------------------------------- lecteur texte / code

    private void preparerTexte(int gen, String chemin, String nom, String mime, String nomBas) {
        attente.setVisibility(View.VISIBLE);
        fondExec.execute(() -> {
            LectureOctets lec = lireOctets(chemin, MAX_TEXTE_OCTETS);
            runOnUiThread(() -> {
                if (gen != generation || isFinishing() || isDestroyed()) return;
                attente.setVisibility(View.GONE);
                if (lec == null) {
                    montrerErreur("Impossible de lire ce document texte.", partageable);
                    return;
                }
                boolean code = aSuffixe(nomBas, ".log", ".csv", ".json", ".xml", ".py", ".java", ".js", ".css", ".sh")
                        || "application/json".equals(mime) || "application/xml".equals(mime)
                        || "application/javascript".equals(mime);
                String texte = new String(lec.donnees, StandardCharsets.UTF_8);
                afficherTexte(texte, lec.tronque, lec.tailleTotale, code);
            });
        });
    }

    private void afficherTexte(String texte, boolean tronque, long tailleTotale, boolean code) {
        int dp12 = Jetons.dp(this, 12), dp16 = Jetons.dp(this, 16);
        ScrollView defilement = new ScrollView(this);
        defilement.setBackgroundColor(Jetons.SURFACE);
        defilement.setFillViewport(true);

        LinearLayout enveloppe = new LinearLayout(this);
        enveloppe.setOrientation(LinearLayout.VERTICAL);
        enveloppe.setPadding(dp12, dp12, dp12, dp16);

        LinearLayout carte = new LinearLayout(this);
        carte.setOrientation(LinearLayout.VERTICAL);
        carte.setPadding(dp16, dp16, dp16, dp16);
        carte.setBackground(Vues.forme(this, Jetons.PAGE, 12, Jetons.FILET));

        if (tronque) {
            TextView avis = Vues.texte(this, 13, Jetons.OCRE);
            avis.setText("Aperçu limité aux 256 premiers ko (taille totale : " + Vues.taille(tailleTotale) + ").");
            avis.setPadding(0, 0, 0, dp12);
            carte.addView(avis);
        }

        TextView corps = Vues.texte(this, code ? 13 : 14, Jetons.ENCRE);
        if (code) corps.setTypeface(Typeface.MONOSPACE);
        Vues.interligne(corps, 5);
        corps.setTextIsSelectable(true);
        corps.setText(texte);
        carte.addView(corps);

        enveloppe.addView(carte, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        defilement.addView(enveloppe);
        monterContenu(defilement, false);
    }

    // ---------------------------------------------------------------- document binaire

    private void afficherBinaire(File fichier, String nom, String mime) {
        int dp16 = Jetons.dp(this, 16), dp24 = Jetons.dp(this, 24), dp48 = Jetons.dp(this, 48);
        FrameLayout enveloppe = new FrameLayout(this);
        enveloppe.setPadding(dp24, dp24, dp24, dp24);

        LinearLayout carte = new LinearLayout(this);
        carte.setOrientation(LinearLayout.VERTICAL);
        carte.setGravity(Gravity.CENTER_HORIZONTAL);
        carte.setPadding(dp24, dp24, dp24, dp24);
        carte.setBackground(Vues.forme(this, Jetons.PAGE, 16, Jetons.FILET));

        ImageView icone = new ImageView(this);
        icone.setImageResource(R.drawable.ic_document);
        icone.setImageTintList(ColorStateList.valueOf(Jetons.VERT));
        carte.addView(icone, new LinearLayout.LayoutParams(dp48, dp48));

        TextView titre = Vues.titre(this, 17, Jetons.ENCRE);
        titre.setText(nom);
        titre.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lpTitre = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpTitre.topMargin = dp16;
        carte.addView(titre, lpTitre);

        TextView details = Vues.texte(this, 14, Jetons.ENCRE2);
        details.setText(Fil.typeLisible(mime, nom) + " · " + Vues.taille(fichier.length()));
        details.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lpDet = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpDet.topMargin = Jetons.dp(this, 6);
        carte.addView(details, lpDet);

        if (partageable) {
            Button ouvrir = Vues.bouton(this, "Ouvrir avec une autre application", true);
            ouvrir.setOnClickListener(v -> ouvrirExterne());
            LinearLayout.LayoutParams lpBtn = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lpBtn.topMargin = dp24;
            carte.addView(ouvrir, lpBtn);
        } else {
            TextView note = Vues.texte(this, 13, Jetons.DISCRET);
            note.setText("Ce fichier reste confiné dans le stockage privé de Williams.");
            note.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lpNote = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lpNote.topMargin = dp16;
            carte.addView(note, lpNote);
        }

        enveloppe.addView(carte, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        monterContenu(enveloppe, false);
    }

    // ---------------------------------------------------------------- actions de la barre

    private void partager() {
        if (cheminActuel.isEmpty()) return;
        Uri u;
        try {
            u = Fichiers.uri(this, cheminActuel, nomActuel, mimeActuel);
        } catch (IOException e) {
            Vues.dire(this, "Ce fichier n'est pas dans le dossier des médias de Williams : il ne peut pas être partagé.");
            return;
        }
        String type = mimeActuel.isEmpty() ? "application/octet-stream" : mimeActuel;
        Intent envoi = new Intent(Intent.ACTION_SEND)
                .setType(type)
                .putExtra(Intent.EXTRA_STREAM, u)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        envoi.setClipData(ClipData.newUri(getContentResolver(), nomActuel, u));
        try {
            startActivity(Intent.createChooser(envoi, "Partager"));
        } catch (ActivityNotFoundException e) {
            Vues.dire(this, "Aucune application de ce téléphone ne peut partager ce fichier.");
        }
    }

    private void enregistrer() {
        if (cheminActuel.isEmpty()) return;
        cheminAEnregistrer = cheminActuel;
        String type = mimeActuel.isEmpty() ? "application/octet-stream" : mimeActuel;
        Intent creer = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType(type)
                .putExtra(Intent.EXTRA_TITLE, nomPourEnregistrement());
        try {
            startActivityForResult(creer, REQ_ENREGISTRER);
        } catch (ActivityNotFoundException e) {
            Vues.dire(this, "Impossible d'ouvrir le sélecteur d'enregistrement.");
        }
    }

    private String nomPourEnregistrement() {
        String nom = !nomActuel.isEmpty() ? nomActuel : new File(cheminActuel).getName();
        if (nom.isEmpty()) nom = "williams_" + listeIds.get(indexCourant);
        if (nom.indexOf('.') < 0 && !mimeActuel.isEmpty()) {
            String ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeActuel);
            if (ext != null && !ext.isEmpty()) nom = nom + "." + ext;
        }
        return nom;
    }

    private void ouvrirExterne() {
        if (cheminActuel.isEmpty()) return;
        Uri u;
        try {
            u = Fichiers.uri(this, cheminActuel, nomActuel, mimeActuel);
        } catch (IOException e) {
            Vues.dire(this, "Ce fichier n'est pas dans le dossier des médias de Williams : il ne peut pas être prêté.");
            return;
        }
        String type = mimeActuel.isEmpty() ? "application/octet-stream" : mimeActuel;
        Intent voir = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(u, type)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(Intent.createChooser(voir, "Ouvrir avec"));
        } catch (ActivityNotFoundException e) {
            Vues.dire(this, "Aucune application de ce téléphone n'ouvre ce fichier.");
        }
    }

    // ---------------------------------------------------------------- cycle de vie du contenu

    private void monterContenu(View vue, boolean pleinEcran) {
        contenuPleinEcran = pleinEcran;
        appliquerMargeContenu();
        contenu.removeAllViews();
        contenu.addView(vue, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        Vues.entree(vue);
    }

    private void montrerErreur(String texte, boolean avecBoutonOuvrir) {
        attente.setVisibility(View.GONE);
        libererContenu();
        message.setText(texte);
        btnErreurOuvrir.setVisibility(avecBoutonOuvrir ? View.VISIBLE : View.GONE);
        zoneErreur.setVisibility(View.VISIBLE);
    }

    private void libererContenu() {
        arreterMajAudio();
        boutonAudio = null;
        if (audio != null) {
            try {
                if (audio.isPlaying()) audio.stop();
            } catch (IllegalStateException ignored) {
            }
            try {
                audio.reset();
                audio.release();
            } catch (Exception ignored) {
            }
            audio = null;
        }
        if (video != null) {
            if (commandesVideo != null) {
                commandesVideo.hide();
                commandesVideo = null;
            }
            video.setMediaController(null);
            video.stopPlayback();
            video = null;
        }
        if (web != null) {
            ViewParent p = web.getParent();
            if (p instanceof ViewGroup) ((ViewGroup) p).removeView(web);
            web.stopLoading();
            web.loadUrl("about:blank");
            web.clearHistory();
            web.removeAllViews();
            web.destroy();
            web = null;
        }
        libererPdf();
        if (imageVue != null) {
            imageVue.setImageDrawable(null);
            imageVue = null;
        }
        if (bitmapImage != null) {
            bitmapImage.recycle();
            bitmapImage = null;
        }
        if (contenu != null) {
            contenu.removeAllViews();
        }
    }

    private void libererPdf() {
        pdfFerme = true;
        if (listePdf != null) {
            listePdf.setAdapter(null);
            listePdf = null;
        }
        if (pdfExec != null) {
            pdfExec.shutdownNow();
            pdfExec = null;
        }
        if (cachePdf != null) {
            cachePdf.evictAll();
            cachePdf = null;
        }
        synchronized (pdfVerrou) {
            fermerPdfBrut(pdfRenderer, pdfPfd);
            pdfRenderer = null;
            pdfPfd = null;
        }
    }

    // ---------------------------------------------------------------- utilitaires fichiers et chaînes

    private static final class LectureOctets {
        final byte[] donnees;
        final boolean tronque;
        final long tailleTotale;

        LectureOctets(byte[] donnees, boolean tronque, long tailleTotale) {
            this.donnees = donnees;
            this.tronque = tronque;
            this.tailleTotale = tailleTotale;
        }
    }

    private static LectureOctets lireOctets(String chemin, int maxOctets) {
        File f = new File(chemin);
        long total = f.length();
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream((int) Math.min(total, maxOctets));
            byte[] tampon = new byte[8192];
            int restant = maxOctets;
            while (restant > 0) {
                int n = in.read(tampon, 0, Math.min(tampon.length, restant));
                if (n < 0) break;
                out.write(tampon, 0, n);
                restant -= n;
            }
            boolean tronque = in.read() >= 0;
            byte[] brut = out.toByteArray();
            if (tronque) brut = rognerFinUtf8(brut);
            return new LectureOctets(brut, tronque, total);
        } catch (IOException e) {
            return null;
        }
    }

    /** Évite de couper au milieu d'un caractère UTF-8 multi-octets en fin de tampon. */
    private static byte[] rognerFinUtf8(byte[] b) {
        int fin = b.length;
        int recul = 0;
        while (fin > 0 && recul < 3 && (b[fin - 1] & 0xC0) == 0x80) {
            fin--;
            recul++;
        }
        if (fin > 0 && (b[fin - 1] & 0x80) != 0 && (b[fin - 1] & 0xC0) != 0x80) {
            fin--;
        }
        return fin == b.length ? b : Arrays.copyOf(b, fin);
    }

    private boolean copierVersUri(String cheminSource, Uri dest) {
        try (InputStream in = new FileInputStream(cheminSource);
             OutputStream out = getContentResolver().openOutputStream(dest)) {
            if (out == null) return false;
            byte[] tampon = new byte[16384];
            int n;
            while ((n = in.read(tampon)) >= 0) {
                if (n > 0) out.write(tampon, 0, n);
            }
            out.flush();
            return true;
        } catch (IOException | SecurityException e) {
            return false;
        }
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }

    private static String extension(String nom) {
        if (nom == null) return "";
        int p = nom.lastIndexOf('.');
        return p >= 0 && p < nom.length() - 1 ? nom.substring(p + 1).toLowerCase(Locale.ROOT) : "";
    }

    private static boolean aSuffixe(String nomBas, String... suffixes) {
        for (String s : suffixes) {
            if (nomBas.endsWith(s)) return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- vue image zoomable

    /** ImageView en mode MATRIX bornée entre l'ajustement plein écran (fit-center) et 4x, avec pincement et double-tap. */
    private static final class ImageZoom extends ImageView {
        private final Matrix matrice = new Matrix();
        private final float[] valeurs = new float[9];
        private final ScaleGestureDetector detecteurZoom;
        private final GestureDetector detecteurGeste;

        private float echelleMin = 1f;
        private float echelleMax = 4f;
        private int largeurImg, hauteurImg, largeurVue, hauteurVue;
        private ValueAnimator animZoom;

        ImageZoom(Context c) {
            super(c);
            setScaleType(ScaleType.MATRIX);
            detecteurZoom = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override
                public boolean onScale(ScaleGestureDetector d) {
                    arreterAnim();
                    appliquerEchelle(echelleCourante() * d.getScaleFactor(), d.getFocusX(), d.getFocusY());
                    return true;
                }
            });
            detecteurGeste = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
                @Override
                public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                    if (echelleCourante() <= echelleMin * 1.01f) return false;
                    arreterAnim();
                    matrice.postTranslate(-dx, -dy);
                    bornerTranslation();
                    setImageMatrix(matrice);
                    return true;
                }

                @Override
                public boolean onDoubleTap(MotionEvent e) {
                    float cur = echelleCourante();
                    float cible = cur > echelleMin * 1.15f ? echelleMin : Math.min(echelleMax, echelleMin * 2.5f);
                    animerVers(cible, e.getX(), e.getY());
                    return true;
                }
            });
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            Drawable d = getDrawable();
            if (d == null) return;
            int iw = d.getIntrinsicWidth(), ih = d.getIntrinsicHeight();
            int vw = getWidth(), vh = getHeight();
            if (iw <= 0 || ih <= 0 || vw <= 0 || vh <= 0) return;
            if (iw != largeurImg || ih != hauteurImg || vw != largeurVue || vh != hauteurVue) {
                largeurImg = iw;
                hauteurImg = ih;
                largeurVue = vw;
                hauteurVue = vh;
                reinitialiser();
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            detecteurZoom.onTouchEvent(event);
            detecteurGeste.onTouchEvent(event);
            ViewParent p = getParent();
            if (p != null) {
                p.requestDisallowInterceptTouchEvent(
                        echelleCourante() > echelleMin * 1.01f || event.getPointerCount() > 1);
            }
            return true;
        }

        private void reinitialiser() {
            arreterAnim();
            echelleMin = Math.min((float) largeurVue / largeurImg, (float) hauteurVue / hauteurImg);
            echelleMax = echelleMin * 4f;
            matrice.reset();
            matrice.postScale(echelleMin, echelleMin);
            matrice.postTranslate((largeurVue - largeurImg * echelleMin) / 2f,
                    (hauteurVue - hauteurImg * echelleMin) / 2f);
            setImageMatrix(matrice);
        }

        private float echelleCourante() {
            matrice.getValues(valeurs);
            return valeurs[Matrix.MSCALE_X];
        }

        private void appliquerEchelle(float cible, float pivotX, float pivotY) {
            float cur = echelleCourante();
            if (cur <= 0f) return;
            float bornee = Math.max(echelleMin, Math.min(echelleMax, cible));
            float facteur = bornee / cur;
            matrice.postScale(facteur, facteur, pivotX, pivotY);
            bornerTranslation();
            setImageMatrix(matrice);
        }

        private void bornerTranslation() {
            if (largeurImg <= 0 || hauteurImg <= 0) return;
            matrice.getValues(valeurs);
            float s = valeurs[Matrix.MSCALE_X];
            float w = largeurImg * s, h = hauteurImg * s;
            float tx = valeurs[Matrix.MTRANS_X], ty = valeurs[Matrix.MTRANS_Y];
            float dx = ajusterAxe(tx, w, largeurVue);
            float dy = ajusterAxe(ty, h, hauteurVue);
            if (dx != 0f || dy != 0f) matrice.postTranslate(dx, dy);
        }

        private static float ajusterAxe(float pos, float tailleContenu, float tailleVue) {
            if (tailleContenu <= tailleVue) return (tailleVue - tailleContenu) / 2f - pos;
            if (pos > 0f) return -pos;
            if (pos + tailleContenu < tailleVue) return tailleVue - (pos + tailleContenu);
            return 0f;
        }

        private void animerVers(float cible, float pivotX, float pivotY) {
            arreterAnim();
            if (!Vues.mouvement()) {
                appliquerEchelle(cible, pivotX, pivotY);
                return;
            }
            float depart = echelleCourante();
            animZoom = Vues.progression(200);
            animZoom.addUpdateListener(a -> {
                float f = (Float) a.getAnimatedValue();
                appliquerEchelle(depart + (cible - depart) * f, pivotX, pivotY);
            });
            animZoom.start();
        }

        private void arreterAnim() {
            if (animZoom != null) {
                animZoom.cancel();
                animZoom = null;
            }
        }
    }
}
