package pc.faucon.mobile;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;
import android.webkit.JavascriptInterface;
import android.webkit.ConsoleMessage;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.window.OnBackInvokedDispatcher;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Unique activité principale : Williams embarqué, relié au cœur par un pont étroit. */
public final class Principal extends Activity implements Lien.Ecouteur {
    private static final String ORIGINE = "https://faucon.local";
    private static final String PREFIXE = "/williams/";
    private static final int CHOIX_PIECE = 41, EXPORT_JSON = 42;
    /**
     * Politique de contenu de l'APK, posée en en-tête de chaque réponse locale. La page garde la sienne (celle de la
     * démo web) : les deux s'appliquent, la plus stricte l'emporte. Aucun script en ligne, aucune connexion.
     */
    static final String CSP = "default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src data:; "
            + "font-src data:; media-src data:; connect-src 'none'; form-action 'none'; frame-src 'none'; "
            + "frame-ancestors 'none'; object-src 'none'; base-uri 'none'; worker-src 'none'";

    /** Délai de garde de la page de chargement : au-delà, un blocage se signale au lieu de rester silencieux. */
    private static final long GARDE_CHARGEMENT_MS = 12_000;

    private Lien lien;
    private PontWilliams pont;
    private FrameLayout conteneur;
    private WebView web;
    private View chargement;
    private TextView attente;
    private Button reessayer;
    private final android.os.Handler gardeHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable garde = this::declencherGarde;
    private boolean pageDemandee;
    private String exportJson;

    @Override
    protected void onCreate(Bundle etat) {
        super.onCreate(etat);
        lien = Lien.de(this);
        pont = new PontWilliams(this, lien);
        conteneur = new FrameLayout(this);
        conteneur.setBackgroundColor(Color.WHITE);
        chargement = construireChargement();
        conteneur.addView(chargement, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(conteneur);
        demarrerGarde();
        if (Build.VERSION.SDK_INT >= 35) {
            // Comme la 2.4.1 : Android 15 et plus dessinent bord à bord ; barres du système, découpe de l'écran et
            // clavier (adjustResize ne redimensionne plus) deviennent des marges, et Williams garde son cadre.
            conteneur.setOnApplyWindowInsetsListener((v, ins) -> {
                Insets b = ins.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()
                        | WindowInsets.Type.ime());
                v.setPadding(b.left, b.top, b.right, b.bottom);
                return WindowInsets.CONSUMED;
            });
        }
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::retour);
        }
        lien.ecouter(this);
        lien.demarrer();
        LiaisonDirecte.de(this).charger(pont::rafraichirPoste);
    }

    /** Williams en boule, flottant, endormi ; légende ; bouton Réessayer, caché tant que tout va bien. */
    private View construireChargement() {
        float dp = getResources().getDisplayMetrics().density;
        LinearLayout colonne = new LinearLayout(this);
        colonne.setOrientation(LinearLayout.VERTICAL);
        colonne.setGravity(Gravity.CENTER);
        View boule = VueBoule.construire(this);
        int taille = (int) (168 * dp);
        colonne.setClipChildren(false);
        colonne.addView(boule, new LinearLayout.LayoutParams(taille + (int) (12 * dp), taille + (int) (40 * dp)));   // marge pour la lévitation
        attente = new TextView(this);
        attente.setText("Ouverture de Williams…");
        attente.setTextColor(0xff3b3b42);
        attente.setTextSize(15);
        attente.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lpTexte = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lpTexte.topMargin = (int) (20 * dp);
        lpTexte.leftMargin = lpTexte.rightMargin = (int) (32 * dp);
        colonne.addView(attente, lpTexte);
        reessayer = new Button(this);
        reessayer.setText("Réessayer");
        reessayer.setVisibility(View.GONE);
        reessayer.setOnClickListener(v -> relancer());
        LinearLayout.LayoutParams lpBouton = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lpBouton.topMargin = (int) (12 * dp);
        colonne.addView(reessayer, lpBouton);
        FrameLayout page = new FrameLayout(this);
        page.setBackgroundColor(Color.WHITE);
        page.setClipChildren(false);   // le halo de la boule déborde de sa colonne
        page.addView(colonne, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        return page;
    }

    private void demarrerGarde() {
        gardeHandler.removeCallbacks(garde);
        gardeHandler.postDelayed(garde, GARDE_CHARGEMENT_MS);
    }

    /** La page de chargement est restée affichée au-delà du délai de garde : le dire, proposer de réessayer. */
    private void declencherGarde() {
        if (chargement.getParent() == null) return;
        attente.setText("Le chargement prend plus de temps que prévu.");
        reessayer.setVisibility(View.VISIBLE);
    }

    /** Bouton Réessayer : relance la construction de la page si la session est prête, sinon relance la session. */
    private void relancer() {
        reessayer.setVisibility(View.GONE);
        attente.setText("Ouverture de Williams…");
        demarrerGarde();
        if (web != null) {
            conteneur.removeView(web);
            web.destroy();
            web = null;
        }
        pageDemandee = false;
        if (lien.pret()) {
            pageDemandee = true;
            construireWeb();
            demanderPermissions();
        } else {
            lien.demarrer();
        }
    }

    private void construireWeb() {
        if (web != null) return;
        web = new WebView(this) {
            // Le clavier logiciel écrit par sa propre connexion, sans passer par dispatchKeyEvent : sa validation
            // (« Envoyer ») et ses touches comptent aussi comme un geste de l'utilisateur.
            @Override
            public InputConnection onCreateInputConnection(EditorInfo info) {
                InputConnection ic = super.onCreateInputConnection(info);
                return ic == null ? null : new InputConnectionWrapper(ic, false) {
                    @Override public boolean commitText(CharSequence t, int p) { pont.geste(); return super.commitText(t, p); }
                    @Override public boolean performEditorAction(int a) { pont.geste(); return super.performEditorAction(a); }
                    @Override public boolean sendKeyEvent(KeyEvent e) { pont.geste(); return super.sendKeyEvent(e); }
                };
            }

            // Un clic de TalkBack, Switch Access ou Voice Access active un nœud virtuel de la page par ce chemin,
            // qui ne passe ni par dispatchTouchEvent ni par dispatchKeyEvent. Seul un service d'accessibilité
            // accordé par l'utilisateur dans les réglages système peut appeler performAction ; une page ne peut
            // pas le simuler, donc ce relais ne rouvre pas la garde de geste.
            @Override
            public AccessibilityNodeProvider getAccessibilityNodeProvider() {
                AccessibilityNodeProvider base = super.getAccessibilityNodeProvider();
                if (base == null) return null;
                return new AccessibilityNodeProvider() {
                    @Override public AccessibilityNodeInfo createAccessibilityNodeInfo(int virtualViewId) {
                        return base.createAccessibilityNodeInfo(virtualViewId);
                    }
                    @Override public boolean performAction(int virtualViewId, int action, Bundle arguments) {
                        if (action == AccessibilityNodeInfo.ACTION_CLICK || action == AccessibilityNodeInfo.ACTION_LONG_CLICK) {
                            android.util.Log.i("FauconGeste", "clic d'accessibilité relevé comme geste, action=" + action);
                            pont.geste();
                        }
                        return base.performAction(virtualViewId, action, arguments);
                    }
                    @Override public List<AccessibilityNodeInfo> findAccessibilityNodeInfosByText(String text, int virtualViewId) {
                        return base.findAccessibilityNodeInfosByText(text, virtualViewId);
                    }
                    @Override public AccessibilityNodeInfo findFocus(int focus) { return base.findFocus(focus); }
                };
            }
        };
        web.setBackgroundColor(Color.WHITE);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setAllowFileAccessFromFileURLs(false);
        s.setAllowUniversalAccessFromFileURLs(false);
        s.setBlockNetworkLoads(true);
        s.setBlockNetworkImage(true);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setSupportMultipleWindows(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setBuiltInZoomControls(false);
        s.setDisplayZoomControls(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        WebView.setWebContentsDebuggingEnabled(false);
        web.addJavascriptInterface(pont, "FauconPont");
        web.setWebViewClient(new ClientLocal());
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onConsoleMessage(ConsoleMessage message) {
                if (message.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                    android.util.Log.e("FauconWeb", message.message() + " (" + message.lineNumber() + ")");
                }
                return true;
            }
        });
        conteneur.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        // la WebView, ajoutée après, se dessinerait sinon PAR-DESSUS la page de chargement (ordre d'empilement du
        // FrameLayout) : la ramener devant la garde visible tant que pageDessinee() ne l'a pas masquée.
        chargement.bringToFront();
        web.loadUrl(ORIGINE + PREFIXE + "index.html");
    }

    private final class ClientLocal extends WebViewClient {
        @Override
        public boolean onRenderProcessGone(WebView vue, android.webkit.RenderProcessGoneDetail detail) {
            android.util.Log.e("FauconWeb", "Moteur de rendu arrêté, rechargement local");
            conteneur.removeView(vue);
            vue.destroy();
            if (web == vue) web = null;
            construireWeb();
            return true;
        }

        @Override
        public WebResourceResponse shouldInterceptRequest(WebView vue, WebResourceRequest demande) {
            Uri u = demande.getUrl();
            if (!ORIGINE.equals(u.getScheme() + "://" + u.getHost()) || u.getPath() == null
                    || !u.getPath().startsWith(PREFIXE)) return refus();
            String nom = u.getPath().substring(PREFIXE.length());
            if (!nom.matches("[a-z0-9-]+\\.(html|js)")) return refus();
            String mime = nom.endsWith(".html") ? "text/html" : "application/javascript";
            try {
                InputStream in = getAssets().open("williams/" + nom);
                return new WebResourceResponse(mime, "UTF-8", 200, "OK", entetes(), in);
            } catch (IOException e) {
                return refus();
            }
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView vue, WebResourceRequest demande) {
            Uri u = demande.getUrl();
            String cible = u == null ? "" : u.toString();
            // startsWith, pas equals : la page se renavigue elle-même avec des paramètres (?mode=film,
            // ?mode=interactif), qui doivent rester dans la WebView plutôt que de s'ouvrir dans Chrome.
            if (cible.startsWith(ORIGINE + PREFIXE + "index.html")) return false;
            if (demande.hasGesture() && u != null && ("https".equals(u.getScheme()) || "http".equals(u.getScheme()))) {
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); }
                catch (ActivityNotFoundException ignored) { }
            }
            return true;
        }
    }

    private static Map<String, String> entetes() {
        Map<String, String> h = new HashMap<>();
        h.put("Cache-Control", "no-store");
        h.put("X-Content-Type-Options", "nosniff");
        h.put("Content-Security-Policy", CSP);
        return h;
    }

    private static WebResourceResponse refus() {
        return new WebResourceResponse("text/plain", "UTF-8", 403, "Interdit", entetes(),
                new ByteArrayInputStream(new byte[0]));
    }

    @Override
    public void evenement(JSONObject e) {
        if ("pret".equals(e.optString("type"))) {
            if (lien.pret()) {
                if (!pageDemandee) {
                    pageDemandee = true;
                    // la vue d'attente reste au-dessus de la WebView jusqu'à ce que la page signale sa première
                    // image (pretVisuel) : sans cela, l'écran est blanc entre la fin du chargement et le premier
                    // tracé du buste.
                    construireWeb();
                    demanderPermissions();
                }
            } else {
                gardeHandler.removeCallbacks(garde);
                attente.setText("La session n'a pas pu s'ouvrir : " + lien.erreur());
                reessayer.setVisibility(View.VISIBLE);
            }
            return;
        }
        pont.evenement(e);
    }

    void transmettre(JSONObject e) {
        if (web == null) return;
        String script = "window.SourceWilliamsEvenement&&window.SourceWilliamsEvenement(" + e.toString() + ")";
        web.evaluateJavascript(script, null);
    }

    /** Toucher et touches passent ici avant la page : seuls de vrais gestes ouvrent les actions sensibles du pont. */
    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        pont.geste();
        return super.dispatchTouchEvent(ev);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent ev) {
        pont.geste();
        return super.dispatchKeyEvent(ev);
    }

    @Override
    protected void onStart() {
        super.onStart();
        lien.visible(true);
        if (web != null) web.onResume();
    }

    @Override
    protected void onStop() {
        pont.annulerVocal();   // un message vocal commencé n'est jamais envoyé en arrière-plan
        if (web != null) web.onPause();
        lien.visible(false);
        super.onStop();
    }

    /**
     * La page a dessiné sa première image (pretVisuel) : la page de chargement native peut disparaître.
     * Retirée, pas seulement cachée (GONE) : la boule flotte par un ObjectAnimator sans fin, qui ne s'arrête qu'à
     * onDetachedFromWindow. Une vue cachée reste attachée, donc l'animation continuait pour toujours, empêchant
     * uiautomator (nos essais) d'atteindre l'état « idle » qu'il attend avant de lire l'écran.
     */
    void pageDessinee() {
        gardeHandler.removeCallbacks(garde);
        conteneur.removeView(chargement);
    }

    @Override
    protected void onDestroy() {
        gardeHandler.removeCallbacks(garde);
        lien.taire(this);
        pont.fermer();
        if (web != null) {
            web.stopLoading();
            web.removeJavascriptInterface("FauconPont");
            web.loadUrl("about:blank");
            web.clearHistory();
            web.removeAllViews();
            web.destroy();
        }
        super.onDestroy();
    }

    @Override
    protected void onNewIntent(Intent intention) {
        super.onNewIntent(intention);
        setIntent(intention);
        if (web != null) web.evaluateJavascript("window.Williams&&Williams.partie('discussion')", null);
    }

    @Override
    public void onConfigurationChanged(Configuration nouvelle) {
        super.onConfigurationChanged(nouvelle);
        if (web != null) web.evaluateJavascript("window.dispatchEvent(new Event('resize'))", null);
    }

    /** Avant Android 13. Ensuite, et avec le retour prédictif d'Android 16, seul le rappel posé dans onCreate est appelé. */
    @Override
    public void onBackPressed() {
        retour();
    }

    /** Comme Échap dans Williams : la couronne se referme, sinon la partie ouverte ; sinon Faucon passe derrière. */
    private void retour() {
        if (web == null) { moveTaskToBack(true); return; }
        web.evaluateJavascript("window.WilliamsUI&&WilliamsUI.retour?WilliamsUI.retour():false", valeur -> {
            if (!"true".equals(valeur)) moveTaskToBack(true);
        });
    }

    @Override
    protected void onActivityResult(int demande, int resultat, Intent donnees) {
        super.onActivityResult(demande, resultat, donnees);
        if (demande == CHOIX_PIECE) {
            Uri u = resultat == RESULT_OK && donnees != null ? donnees.getData() : null;
            if (u != null) pont.geste();   // choisir une pièce dans le sélecteur du système est le geste qui l'envoie
            pont.piecePrete(u);
        } else if (demande == EXPORT_JSON) {
            if (resultat == RESULT_OK && donnees != null && donnees.getData() != null && exportJson != null) {
                ecrireExport(donnees.getData(), exportJson);
            }
            exportJson = null;
        }
    }

    /** Ouvre le sélecteur natif de documents ; jamais depuis la page, seulement depuis PontWilliams.choisirPiece(). */
    void ouvrirSelecteurPiece() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        try {
            startActivityForResult(i, CHOIX_PIECE);
        } catch (ActivityNotFoundException e) {
            pont.piecePrete(null);
        }
    }

    void exporterJson(String json) {
        exporter(json, "application/json", "releve-poste.json");
    }

    /** Enregistre un texte (relevé JSON, statistiques CSV) là où l'utilisateur le choisit, par le sélecteur du système. */
    void exporter(String texte, String mime, String nom) {
        exportJson = texte;
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(mime).putExtra(Intent.EXTRA_TITLE, nom);
        try { startActivityForResult(i, EXPORT_JSON); }
        catch (ActivityNotFoundException e) { Vues.dire(this, "Impossible d'ouvrir le sélecteur d'enregistrement."); }
    }

    private void ecrireExport(Uri cible, String json) {
        try (OutputStream out = getContentResolver().openOutputStream(cible)) {
            if (out == null) throw new IOException("sortie absente");
            out.write(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            out.flush();
            Vues.dire(this, "Fichier enregistré.");
        } catch (IOException | SecurityException e) {
            Vues.dire(this, "Le fichier n'a pas pu être enregistré.");
        }
    }

    /**
     * Notifications et micro sont demandés ensemble, en une seule fenêtre du système : deux demandes l'une après
     * l'autre se marchent dessus (la seconde est ignorée tant que la première est ouverte), et le micro, marqué
     * comme déjà demandé, ne l'était en fait jamais.
     */
    private void demanderPermissions() {
        java.util.ArrayList<String> liste = new java.util.ArrayList<>();
        SharedPreferences p = getSharedPreferences("faucon", MODE_PRIVATE);
        SharedPreferences.Editor e = p.edit();
        if (Build.VERSION.SDK_INT >= 33 && !lien.rejeu() && lien.appaire()
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                && !p.getBoolean("notifications_demandees", false)) {
            liste.add(Manifest.permission.POST_NOTIFICATIONS);
            e.putBoolean("notifications_demandees", true);
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
                && !p.getBoolean("micro_demande", false)) {
            liste.add(Manifest.permission.RECORD_AUDIO);
            e.putBoolean("micro_demande", true);
        }
        if (liste.isEmpty()) return;
        e.apply();
        requestPermissions(liste.toArray(new String[0]), 7);
    }

    /** Le micro peut encore être demandé par la fenêtre du système (jamais demandé, ou refusé une seule fois). */
    boolean peutDemanderMicro() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) return false;
        SharedPreferences p = getSharedPreferences("faucon", MODE_PRIVATE);
        return !p.getBoolean("micro_demande", false) || shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO);
    }

    /** Demande du micro au moment où l'on maintient un bouton micro (geste réel, relevé par le pont). */
    void demanderMicro() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) return;
        getSharedPreferences("faucon", MODE_PRIVATE).edit().putBoolean("micro_demande", true).apply();
        requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 8);
    }
}
