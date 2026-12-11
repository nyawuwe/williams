package pc.faucon.mobile;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.SpannedString;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.style.BackgroundColorSpan;
import android.text.style.ClickableSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.util.Base64;
import android.util.DisplayMetrics;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Le fil de la conversation, du plus ancien en haut au plus récent en bas : bulles de Kevin à droite sur vert doux,
 * bulles des agents à gauche sur surface, avec leur bot, leur nom et leur sujet. Les échanges techniques avec le PC
 * n'y figurent pas. Les dernières bulles des agents reflètent leur état en direct (« au travail », « écrit »).
 */
final class Fil extends BaseAdapter {
    interface Ecouteur {
        void retirerReaction(Agents.Msg m);
        void ouvrirCitation(String citeId);
        void appuiLong(View ligne, Agents.Msg m);
    }

    private static final Pattern CODE_EN_LIGNE = Pattern.compile("`([^`\\n]+)`");
    private static final Pattern GRAS = Pattern.compile("\\*([^\\s*\\n](?:[^*\\n]*[^\\s*\\n])?)\\*");
    private static final long DUREE_SURBRILLANCE_MS = 1600L;

    private final Context c;
    private final Ecouteur ecouteur;
    private List<Agents.Msg> vus = new ArrayList<>();
    /** dernier message (hors échanges techniques) de chaque agent */
    private final Map<String, Agents.Msg> derniers = new HashMap<>();
    private Map<String, Agents.EtatAgent> etatsAgents = Collections.emptyMap();
    private final Set<String> aAnimer = new HashSet<>();
    private final Set<String> accusesDeplies = new HashSet<>();
    private final Set<String> textesDeplies = new HashSet<>();
    private final Set<String> textesLongs = new HashSet<>();
    private Set<String> epingles = Collections.emptySet();
    private final Map<String, Long> idsStables = new HashMap<>();
    private long prochainId = 1L;
    private final LruCache<String, Bitmap> vignettes = new LruCache<String, Bitmap>(4 << 20) {
        @Override
        protected int sizeOf(String id, Bitmap b) {
            return b.getByteCount();
        }
    };
    private final Map<String, int[]> dimensions = new HashMap<>();
    private final Set<String> enCours = new HashSet<>(), echecs = new HashSet<>(), coches = new LinkedHashSet<>();
    private final LruCache<String, CacheMsg> textes = new LruCache<>(400);
    private final Set<Ligne> lignes = Collections.newSetFromMap(new WeakHashMap<>());
    private final Handler principal = new Handler(Looper.getMainLooper());
    private final ExecutorService decodeur = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "faucon-vignette");
        t.setDaemon(true);
        return t;
    });
    private final Calendar calTmp = Calendar.getInstance();
    private String travail = "", idSurbrille;
    private int jourActuel;
    private final Runnable finSurbrillance = () -> {
        String ancien = idSurbrille;
        idSurbrille = null;
        if (ancien == null) return;
        for (Ligne l : lignes) {
            if (ancien.equals(l.idCourant) && l.racine.isAttachedToWindow()) {
                l.eteindreSurbrillance();
            }
        }
    };

    private float densite;
    private int dp1, dp2, dp4, dp6, dp8, dp12, dp24, dp32, dp48, dp60;
    private int padMoiG, padMoiD, padAgentG, padAgentD, padV, padVSuite;
    private int contenuMoi, contenuAgent, mediaMaxW, mediaMinH, mediaMaxH;

    Fil(Context c, Ecouteur ecouteur) {
        this.c = c;
        this.ecouteur = ecouteur;
        recalculerDimensions();
        jourActuel = jourCourant();
    }

    /** Met à jour les dimensions précalculées après création ou changement d'écran. */
    void recalculerDimensions() {
        DisplayMetrics dm = c.getResources().getDisplayMetrics();
        densite = dm.density;
        dp1 = Math.max(1, dp(1));
        dp2 = dp(2);
        dp4 = dp(4);
        dp6 = dp(6);
        dp8 = dp(8);
        dp12 = dp(12);
        dp24 = dp(24);
        dp32 = dp(32);
        dp48 = dp(48);
        dp60 = dp(60);
        padMoiG = dp(64);
        padMoiD = dp12;
        padAgentG = dp12;
        padAgentD = dp(36);
        padV = dp4;
        padVSuite = dp2;
        int largeur = dm.widthPixels;
        int maxBulle = dp(560);
        contenuMoi = Math.min(largeur - dp(76), maxBulle) - dp24;
        contenuAgent = Math.min(largeur - dp(88), maxBulle) - dp24;
        mediaMaxW = dp(240);
        mediaMinH = dp(64);
        mediaMaxH = dp(320);
        textesLongs.clear();
    }

    /** tous : le fil classé, en ordre chronologique ; filtreId/filtreSujet : groupe ou agent précis ; etats : par id. */
    void montrer(List<Agents.Msg> tous, String filtreId, String filtreSujet, Map<String, Agents.EtatAgent> etats) {
        etatsAgents = etats != null ? etats : Collections.emptyMap();
        List<Agents.Msg> l = new ArrayList<>();
        derniers.clear();
        for (Agents.Msg m : tous) {
            if (m.technique) continue;
            if (!m.humain()) derniers.put(m.auteur, m);
            if (Agents.passeFiltre(m, filtreId, filtreSujet)) l.add(m);
        }
        vus = l;
        Set<String> ids = new HashSet<>();
        for (Agents.Msg m : l) ids.add(m.id);
        aAnimer.retainAll(ids);   // un message masqué par le filtre n'entrera pas plus tard
        jourActuel = jourCourant();
        travail = signatureTravail();
        notifyDataSetChanged();
    }

    /** Le message entrera une fois, à son premier affichage. */
    void animer(String id) {
        aAnimer.add(id);
    }

    /** Mémorise qu'un message envoyé d'ici a été accepté par WhatsApp. */
    void marquerEnvoye(String id) {
        if (id != null && !id.isEmpty()) coches.add(id);
    }

    /** Restaure les coches d'envoi persistées après redémarrage. */
    void chargerCoches(Set<String> ids) {
        if (ids == null || ids.isEmpty()) return;
        coches.addAll(ids);
        notifyDataSetChanged();
    }

    Set<String> cochesSnapshot() {
        return new LinkedHashSet<>(coches);
    }

    /** Efface l'état local lié à une session précédente. */
    void vider() {
        principal.removeCallbacks(finSurbrillance);
        idSurbrille = null;
        coches.clear();
        aAnimer.clear();
        accusesDeplies.clear();
        textesDeplies.clear();
        textesLongs.clear();
        epingles = Collections.emptySet();
        etatsAgents = Collections.emptyMap();
        textes.evictAll();
    }

    /** Met à jour la liste des messages épinglés affichés par un badge discret. */
    void definirEpingles(Set<String> ids) {
        Set<String> nouv = (ids == null || ids.isEmpty()) ? Collections.emptySet() : new HashSet<>(ids);
        if (nouv.equals(epingles)) return;
        epingles = nouv;
        notifyDataSetChanged();
    }

    /** Bascule l'état déplié/replié d'un accusé « Reçu » compact. */
    void basculerAccuse(String id) {
        if (id == null || id.isEmpty()) return;
        if (!accusesDeplies.remove(id)) accusesDeplies.add(id);
        notifyDataSetChanged();
    }

    /** Déplie un accusé « Reçu » compact s'il ne l'était pas encore (saut vers citation ou épingle). */
    void deplierAccuse(String id) {
        if (id != null && !id.isEmpty() && accusesDeplies.add(id)) {
            notifyDataSetChanged();
        }
    }

    /** Met brièvement en surbrillance la bulle visée (~1,6 s) lors d'un saut. */
    void surbriller(String id) {
        if (id == null || id.isEmpty()) return;
        principal.removeCallbacks(finSurbrillance);
        String precedent = idSurbrille;
        idSurbrille = id;
        boolean trouve = false;
        for (Ligne l : lignes) {
            if (!l.racine.isAttachedToWindow()) continue;
            if (precedent != null && !precedent.equals(id) && precedent.equals(l.idCourant)) {
                l.eteindreSurbrillance();
            }
            if (id.equals(l.idCourant)) {
                l.animerSurbrillance();
                trouve = true;
            }
        }
        if (!trouve) notifyDataSetChanged();
        principal.postDelayed(finSurbrillance, DUREE_SURBRILLANCE_MS);
    }

    /** Met à jour les états d'activité (« au travail », « écrit ») et le changement de jour. */
    void majEtats(Map<String, Agents.EtatAgent> etats) {
        etatsAgents = etats != null ? etats : Collections.emptyMap();
        int j = jourCourant();
        String t = signatureTravail();
        if (t.equals(travail) && j == jourActuel) return;
        jourActuel = j;
        travail = t;
        notifyDataSetChanged();
    }

    int position(String id) {
        for (int i = vus.size() - 1; i >= 0; i--) if (vus.get(i).id.equals(id)) return i;
        return -1;
    }

    private String etatTravail(Agents.Msg m) {
        if (m.humain() || derniers.get(m.auteur) != m) return "";
        Agents.EtatAgent ea = etatsAgents.get(m.auteur);
        if (ea == null) return "";
        return "ecrit".equals(ea.etat) || "recu".equals(ea.etat) ? ea.etat : "";
    }

    private String signatureTravail() {
        StringBuilder s = new StringBuilder();
        for (Agents.Msg m : derniers.values()) {
            String et = etatTravail(m);
            if (!et.isEmpty()) s.append(m.id).append(':').append(et).append(' ');
        }
        return s.toString();
    }

    private int jourDe(long ts) {
        calTmp.setTimeInMillis(ts);
        return calTmp.get(Calendar.YEAR) * 400 + calTmp.get(Calendar.DAY_OF_YEAR);
    }

    private boolean estSuite(Agents.Msg prev, Agents.Msg curr) {
        if (prev == null || curr == null) return false;
        if ("accuse".equals(prev.genre) || "accuse".equals(curr.genre)) return false;
        if (!TextUtils.equals(prev.auteur, curr.auteur)) return false;
        if (jourDe(prev.ts) != jourDe(curr.ts)) return false;
        if (curr.ts - prev.ts >= 10 * 60_000L) return false;
        return curr.humain() ? TextUtils.equals(prev.dest, curr.dest) : TextUtils.equals(prev.sujet, curr.sujet);
    }

    private static int jourCourant() {
        Calendar cal = Calendar.getInstance();
        return cal.get(Calendar.YEAR) * 400 + cal.get(Calendar.DAY_OF_YEAR);
    }

    @Override
    public int getCount() {
        return vus.size();
    }

    @Override
    public Agents.Msg getItem(int position) {
        return vus.get(position);
    }

    @Override
    public boolean hasStableIds() {
        return true;
    }

    @Override
    public long getItemId(int position) {
        String id = vus.get(position).id;
        Long v = idsStables.get(id);
        if (v == null) {
            v = prochainId++;
            idsStables.put(id, v);
        }
        return v;
    }

    @Override
    public View getView(int position, View vue, ViewGroup parent) {
        Ligne l = vue != null ? (Ligne) vue.getTag() : new Ligne();
        Agents.Msg curr = vus.get(position);
        Agents.Msg prev = position > 0 ? vus.get(position - 1) : null;
        l.lier(curr, prev, position);
        return l.racine;
    }

    private int dp(float v) {
        return Math.round(v * densite);
    }

    /** Décode la vignette JPEG hors du fil principal, une seule fois par identifiant. */
    private void chargerVignette(String id, String b64) {
        if (!enCours.add(id)) return;
        decodeur.execute(() -> {
            Bitmap b = null;
            try {
                byte[] o = Base64.decode(b64, Base64.DEFAULT);
                b = BitmapFactory.decodeByteArray(o, 0, o.length);
            } catch (IllegalArgumentException | OutOfMemoryError e) {
                b = null;
            }
            final Bitmap resultat = b;
            principal.post(() -> {
                enCours.remove(id);
                if (resultat == null) {
                    echecs.add(id);
                    notifyDataSetChanged();
                    return;
                }
                vignettes.put(id, resultat);
                dimensions.put(id, new int[]{resultat.getWidth(), resultat.getHeight()});
                for (Ligne l : lignes) {
                    if (id.equals(l.idCourant) && l.racine.isAttachedToWindow()) {
                        l.appliquerVignette(id, resultat);
                    }
                }
            });
        });
    }

    private CacheMsg cacheDe(Agents.Msg m, boolean moi, String etatTravail, boolean modifie,
                             boolean supprime, boolean aVignette, String etatEnvoi) {
        CacheMsg cache = m.id.isEmpty() ? null : textes.get(m.id);
        if (cache != null && cache.valide(m, etatTravail, modifie, supprime, aVignette, jourActuel, etatEnvoi)) {
            return cache;
        }
        cache = construireCache(m, moi, etatTravail, modifie, supprime, aVignette, jourActuel, etatEnvoi);
        if (!m.id.isEmpty()) textes.put(m.id, cache);
        return cache;
    }

    private static CacheMsg construireCache(Agents.Msg m, boolean moi, String etatTravail, boolean modifie,
                                            boolean supprime, boolean aVignette, int jour, String etatEnvoi) {
        JSONObject j = m.j;
        SpannableStringBuilder t = new SpannableStringBuilder();
        t.append(moi ? pour(m) : m.nom, new TypefaceSpan("sans-serif-medium"), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        t.setSpan(new ForegroundColorSpan(Jetons.ENCRE2), 0, t.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (m.sujet != null) t.append(" · ").append(m.sujet);
        t.append(" · ").append(Vues.jour(m.ts));
        ajouterEtatsTete(t, moi, etatTravail, modifie, supprime, etatEnvoi);
        if ("accuse".equals(m.genre) && !supprime) t.append(" \u25B4");
        SpannedString tete = SpannedString.valueOf(t);

        SpannedString teteSuite = null;
        if ((modifie && !supprime) || !etatTravail.isEmpty()
                || (moi && ("en_cours".equals(etatEnvoi) || "envoye".equals(etatEnvoi)))) {
            SpannableStringBuilder ts = new SpannableStringBuilder(Vues.heure(m.ts));
            ajouterEtatsTete(ts, moi, etatTravail, modifie, supprime, etatEnvoi);
            teteSuite = SpannedString.valueOf(ts);
        }

        String accuseLigne = (!supprime && "accuse".equals(m.genre))
                ? "\u2713 " + m.nom + " · " + Agents.extrait(m.corps, 60) + " · " + Vues.heure(m.ts) + " \u25BE"
                : null;

        JSONObject ci = j.optJSONObject("cite");
        String citeTexte = null, citeId = "";
        if (ci != null && !supprime) {
            citeId = ci.optString("id", "");
            String extrait = m.cible != null ? Agents.resume(m.cible) : ci.optString("texte", "");
            String qui = m.cible == null ? "" : (m.cible.humain() ? "Toi" : m.cible.nom) + " : ";
            citeTexte = qui + (extrait.trim().isEmpty() ? "message cité" : Agents.extrait(extrait, 140));
        }

        String type = m.type;
        boolean visuel = !supprime && ("image".equals(type) || "video".equals(type) || "sticker".equals(type));
        boolean provisoire = m.id.startsWith("local-");
        long duree = j.optLong("duree", 0), taille = j.optLong("taille", 0);
        String legende = null;
        if (visuel && "video".equals(type)) {
            legende = "Vidéo" + (duree > 0 ? ", " + Vues.duree(duree) : "") + (taille > 0 ? ", " + Vues.taille(taille) : "");
            if (!aVignette && !provisoire) legende += ", touche pour la lire";
        } else if (visuel && !aVignette) {
            legende = ("sticker".equals(type) ? "Autocollant" : "Photo") + (provisoire ? "" : ", touche pour l'ouvrir");
        }

        String docNom = null, docInfo = null;
        if (!supprime && ("document".equals(type) || "audio".equals(type))) {
            String nom = j.optString("nom", ""), mime = j.optString("mime", "");
            docNom = nom.isEmpty() ? ("audio".equals(type) ? "Message vocal" : "Document") : nom;
            List<String> info = new ArrayList<>();
            info.add(typeLisible(mime, nom));
            if (duree > 0) info.add(Vues.duree(duree));
            if (taille > 0) info.add(Vues.taille(taille));
            docInfo = TextUtils.join(" · ", info);
        }

        SpannedString corpsFormate;
        boolean longTexte;
        if (supprime) {
            corpsFormate = SpannedString.valueOf("Message supprimé");
            longTexte = false;
        } else if ("autre".equals(type) && m.corps.isEmpty()) {
            corpsFormate = SpannedString.valueOf(
                    "Contenu que Faucon ne sait pas encore afficher (un sondage, un contact ou une position, par exemple).");
            longTexte = false;
        } else {
            corpsFormate = formaterTexte(m.corps);
            longTexte = corpsFormate.length() > 650 || compterSauts(corpsFormate) >= 12;
        }

        return new CacheMsg(j, m.cible != null ? m.cible.j : null, m.cible != null ? m.cible.nom : null,
                m.corps, m.groupe, etatEnvoi, etatTravail, modifie, supprime, aVignette, jour,
                tete, teteSuite, accuseLigne, citeTexte, citeId, legende, docNom, docInfo, corpsFormate, longTexte);
    }

    private static void ajouterEtatsTete(SpannableStringBuilder t, boolean moi, String etatTravail,
                                         boolean modifie, boolean supprime, String etatEnvoi) {
        if (modifie && !supprime) t.append(" · modifié");
        if ("ecrit".equals(etatTravail)) {
            t.append(" · écrit", new ForegroundColorSpan(Jetons.VERT), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        } else if ("recu".equals(etatTravail)) {
            t.append(" · au travail", new ForegroundColorSpan(Jetons.VERT), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (moi) {
            if ("en_cours".equals(etatEnvoi)) {
                t.append(" · en cours", new ForegroundColorSpan(Jetons.ENCRE2), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if ("envoye".equals(etatEnvoi)) {
                t.append(" · \u2713", new ForegroundColorSpan(Jetons.VERT), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
    }

    private static int compterSauts(CharSequence cs) {
        int n = 0;
        for (int i = 0; i < cs.length(); i++) {
            if (cs.charAt(i) == '\n') n++;
        }
        return n;
    }

    /** Met en forme *gras*, `code` et les liens http(s) sans bloquer les gestes de la liste. */
    private static SpannedString formaterTexte(String src) {
        if (src == null || src.isEmpty()) return SpannedString.valueOf("");
        SpannableStringBuilder out = new SpannableStringBuilder();
        Matcher ml = Agents.LIEN.matcher(src);
        Matcher mc = CODE_EN_LIGNE.matcher(src);
        Matcher mg = GRAS.matcher(src);
        int pos = 0, len = src.length();
        while (pos < len) {
            boolean aLien = ml.find(pos);
            boolean aCode = mc.find(pos);
            boolean aGras = trouverGras(mg, src, pos);

            int debLien = aLien ? ml.start() : Integer.MAX_VALUE;
            int debCode = aCode ? mc.start() : Integer.MAX_VALUE;
            int debGras = aGras ? mg.start() : Integer.MAX_VALUE;
            int prochain = Math.min(debLien, Math.min(debCode, debGras));
            if (prochain == Integer.MAX_VALUE) {
                out.append(src, pos, len);
                break;
            }
            if (prochain > pos) out.append(src, pos, prochain);
            if (prochain == debLien) {
                String brut = ml.group();
                String url = Agents.rstripChars(brut, ".,;:!?)»");
                if (!url.isEmpty()) {
                    int debut = out.length();
                    out.append(url);
                    final String urlFinale = url;
                    out.setSpan(new ClickableSpan() {
                        @Override
                        public void onClick(View widget) {
                            Context ctx = widget.getContext();
                            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(urlFinale));
                            if (!(ctx instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            try {
                                ctx.startActivity(i);
                            } catch (ActivityNotFoundException | SecurityException e) {
                                Vues.dire(ctx, "Aucune application ne peut ouvrir ce lien.");
                            }
                        }

                        @Override
                        public void updateDrawState(TextPaint ds) {
                            ds.setColor(Jetons.VERT);
                            ds.setUnderlineText(true);
                        }
                    }, debut, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    if (url.length() < brut.length()) out.append(brut, url.length(), brut.length());
                } else {
                    out.append(brut);
                }
                pos = ml.end();
            } else if (prochain == debCode) {
                int debut = out.length();
                out.append(mc.group(1));
                out.setSpan(new TypefaceSpan("monospace"), debut, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new BackgroundColorSpan(Jetons.FILET), debut, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                pos = mc.end();
            } else {
                int debut = out.length();
                out.append(mg.group(1));
                out.setSpan(new StyleSpan(Typeface.BOLD), debut, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                pos = mg.end();
            }
        }
        return SpannedString.valueOf(out);
    }

    private static boolean trouverGras(Matcher mg, String src, int depuis) {
        int p = depuis;
        while (mg.find(p)) {
            int s = mg.start(), e = mg.end();
            boolean avantOk = s == 0 || !estMotOuEtoile(src.charAt(s - 1));
            boolean apresOk = e == src.length() || !estMotOuEtoile(src.charAt(e));
            if (avantOk && apresOk) return true;
            p = s + 1;
        }
        return false;
    }

    private static boolean estMotOuEtoile(char ch) {
        return ch == '*' || ch == '_' || Character.isLetterOrDigit(ch);
    }

    static int dessin(String bot, boolean auTravail) {
        switch (bot) {
            case "agy":
                return auTravail ? R.drawable.bot_agy_travail : R.drawable.bot_agy;
            case "garde":
                return auTravail ? R.drawable.bot_garde_travail : R.drawable.bot_garde;
            case "session":
                return auTravail ? R.drawable.bot_session_travail : R.drawable.bot_session;
            default:
                return auTravail ? R.drawable.bot_techlead_travail : R.drawable.bot_techlead;
        }
    }

    /** L'en-tête d'une bulle de Kevin : à qui elle s'adresse. */
    static String pour(Agents.Msg m) {
        switch (m.groupe) {
            case "techlead":
                return "Pour techlead";
            case "agy":
                return "Pour agy";
            case "sessions":
                return "Pour " + (m.cible != null ? m.cible.nom : "une session");
            default:
                return "Note";
        }
    }

    static String typeLisible(String mime, String nom) {
        String m = mime == null ? "" : mime.toLowerCase(Locale.ROOT);
        if (m.startsWith("application/pdf")) return "PDF";
        if (m.startsWith("image/")) return "image";
        if (m.startsWith("video/")) return "vidéo";
        if (m.startsWith("audio/")) return "audio";
        if (m.startsWith("text/html")) return "page HTML";
        if (m.contains("json")) return "JSON";
        if (m.startsWith("text/")) return "texte";
        if (m.contains("wordprocessingml") || m.contains("msword")) return "Word";
        if (m.contains("spreadsheetml") || m.contains("ms-excel")) return "Excel";
        if (m.contains("presentationml") || m.contains("powerpoint")) return "PowerPoint";
        if (m.contains("android.package-archive")) return "application Android";
        if (m.contains("zip")) return "archive zip";
        int p = nom == null ? -1 : nom.lastIndexOf('.');
        return p >= 0 && p < nom.length() - 1 ? "fichier ." + nom.substring(p + 1).toLowerCase(Locale.ROOT) : "fichier";
    }

    private static void arreter(ImageView v) {
        Drawable d = v.getDrawable();
        if (d instanceof Animatable) ((Animatable) d).stop();
    }

    /** Textes et spans précalculés d'un message pour éviter tout travail lourd dans getView. */
    private static final class CacheMsg {
        final JSONObject j, cibleJ;
        final String cibleNom, corpsOrig, groupe, etatEnvoi, etatTravail;
        final boolean modifie, supprime, aVignette, longTexte;
        final int jour;
        final SpannedString tete, teteSuite, corpsFormate;
        final String accuseLigne, citeTexte, citeId, legende, docNom, docInfo;

        CacheMsg(JSONObject j, JSONObject cibleJ, String cibleNom, String corpsOrig, String groupe, String etatEnvoi,
                 String etatTravail, boolean modifie, boolean supprime, boolean aVignette, int jour,
                 SpannedString tete, SpannedString teteSuite, String accuseLigne, String citeTexte, String citeId,
                 String legende, String docNom, String docInfo, SpannedString corpsFormate, boolean longTexte) {
            this.j = j;
            this.cibleJ = cibleJ;
            this.cibleNom = cibleNom;
            this.corpsOrig = corpsOrig;
            this.groupe = groupe;
            this.etatEnvoi = etatEnvoi;
            this.etatTravail = etatTravail;
            this.modifie = modifie;
            this.supprime = supprime;
            this.aVignette = aVignette;
            this.jour = jour;
            this.tete = tete;
            this.teteSuite = teteSuite;
            this.accuseLigne = accuseLigne;
            this.citeTexte = citeTexte;
            this.citeId = citeId;
            this.legende = legende;
            this.docNom = docNom;
            this.docInfo = docInfo;
            this.corpsFormate = corpsFormate;
            this.longTexte = longTexte;
        }

        boolean valide(Agents.Msg m, String etatTravail, boolean modifie, boolean supprime,
                       boolean aVignette, int jour, String etatEnvoi) {
            JSONObject cj = m.cible != null ? m.cible.j : null;
            String cn = m.cible != null ? m.cible.nom : null;
            return this.j == m.j
                    && TextUtils.equals(this.etatTravail, etatTravail)
                    && this.modifie == modifie
                    && this.supprime == supprime
                    && this.aVignette == aVignette
                    && this.jour == jour
                    && this.cibleJ == cj
                    && TextUtils.equals(this.cibleNom, cn)
                    && TextUtils.equals(this.corpsOrig, m.corps)
                    && TextUtils.equals(this.groupe, m.groupe)
                    && TextUtils.equals(this.etatEnvoi, etatEnvoi);
        }
    }

    /** Une ligne du fil, construite une fois puis recyclée par la liste. */
    private final class Ligne {
        final LinearLayout racine = new LinearLayout(c), corpsLigne = new LinearLayout(c),
                colonne = new LinearLayout(c), bulle = new LinearLayout(c), doc = new LinearLayout(c);
        final ImageView bot = new ImageView(c), image = new ImageView(c), jouer = new ImageView(c);
        final FrameLayout media = new FrameLayout(c);
        final TextView jourSep = Vues.titre(c, 12, Jetons.DISCRET),
                transfere = Vues.texte(c, 12, Jetons.DISCRET), tete = Vues.texte(c, 12, Jetons.DISCRET),
                epingleBadge = Vues.titre(c, 11, Jetons.VERT),
                accuseCompact = Vues.texte(c, 12, Jetons.ENCRE2),
                cite = Vues.texte(c, 13, Jetons.ENCRE2), legende = Vues.texte(c, 12, Jetons.DISCRET),
                docNom = Vues.titre(c, 14, Jetons.ENCRE), docInfo = Vues.texte(c, 12, Jetons.DISCRET),
                texte = Vues.texte(c, 15, Jetons.ENCRE), lireSuite = Vues.titre(c, 13, Jetons.VERT),
                etatEnvoiVue = Vues.titre(c, 12, Jetons.CRITIQUE),
                reaction = Vues.texte(c, 14, Jetons.ENCRE);
        final GradientDrawable fondMoi = Vues.forme(c, Jetons.VERT_DOUX, 16, 0),
                fondAgent = Vues.forme(c, Jetons.SURFACE, 16, 0),
                fondMediaAttente = Vues.forme(c, Jetons.PAGE, 12, Jetons.FILET);
        final ColorDrawable fondSurbrillance = new ColorDrawable(0);
        final Calendar calMsg = Calendar.getInstance(), calCourant = Calendar.getInstance();
        final SimpleDateFormat formatJourAnnee = new SimpleDateFormat("EEEE d MMMM", Locale.FRANCE);
        final SimpleDateFormat formatJourAutreAnnee = new SimpleDateFormat("d MMMM yyyy", Locale.FRANCE);
        String idCourant, botCle, citeIdCourant = "";
        Agents.Msg msgCourant;
        int dernierCote = -1, dernierContenu = -1, dernierImageW = -1, dernierImageH = -1, dernierTexteCouleur = 0;
        boolean dernierSuite, dernierAccuse, texteTailleInit, surbrilleActif, appuiLongFait;
        ValueAnimator animSurbrillance;
        ClickableSpan spanDown;
        float touchDownX, touchDownY;
        final View.OnClickListener clicCitation = v -> {
            if (ecouteur != null && !citeIdCourant.isEmpty()) ecouteur.ouvrirCitation(citeIdCourant);
        };
        final View.OnLongClickListener longClicLigne = v -> {
            if (ecouteur != null && msgCourant != null) {
                ecouteur.appuiLong(racine, msgCourant);
                return true;
            }
            return false;
        };
        final Runnable declencherAppuiLong = () -> {
            appuiLongFait = true;
            spanDown = null;
            if (ecouteur != null && msgCourant != null) {
                racine.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                ecouteur.appuiLong(racine, msgCourant);
            }
        };

        Ligne() {
            lignes.add(this);
            racine.setOrientation(LinearLayout.VERTICAL);
            racine.setLayoutParams(new AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            racine.setTag(this);

            jourSep.setGravity(Gravity.CENTER);
            jourSep.setPadding(dp12, dp8, dp12, dp8);
            racine.addView(jourSep, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));

            corpsLigne.setOrientation(LinearLayout.HORIZONTAL);
            corpsLigne.setBackground(fondSurbrillance);
            racine.addView(corpsLigne, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));

            bot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams lb = new LinearLayout.LayoutParams(dp32, dp32);
            lb.setMarginEnd(dp8);
            corpsLigne.addView(bot, lb);

            colonne.setOrientation(LinearLayout.VERTICAL);
            corpsLigne.addView(colonne, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));

            bulle.setOrientation(LinearLayout.VERTICAL);
            bulle.setPadding(dp12, dp8, dp12, dp8);
            colonne.addView(bulle, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));

            transfere.setText("Transféré");
            bulle.addView(transfere);
            bulle.addView(tete);

            epingleBadge.setText("Épinglé");
            epingleBadge.setBackground(Vues.forme(c, Jetons.PAGE, 8, Jetons.FILET));
            epingleBadge.setPadding(dp6, dp2, dp6, dp2);
            bulle.addView(epingleBadge, marge(dp4));

            accuseCompact.setSingleLine(true);
            accuseCompact.setEllipsize(TextUtils.TruncateAt.END);
            bulle.addView(accuseCompact);

            // citation : fond blanc, trait vert à gauche
            LayerDrawable fondCite = new LayerDrawable(new Drawable[]{Vues.forme(c, Jetons.PAGE, 4, 0),
                    new ColorDrawable(Jetons.VERT)});
            fondCite.setLayerGravity(1, Gravity.START | Gravity.FILL_VERTICAL);
            fondCite.setLayerWidth(1, dp2);
            cite.setBackground(fondCite);
            cite.setPadding(dp12, dp4, dp8, dp4);
            cite.setMaxLines(3);
            cite.setEllipsize(TextUtils.TruncateAt.END);
            bulle.addView(cite, marge(dp8));

            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setBackground(Vues.forme(c, Jetons.PAGE, 12, 0));
            image.setClipToOutline(true);
            media.addView(image);
            jouer.setImageResource(R.drawable.ic_lecture);
            jouer.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            media.addView(jouer, new FrameLayout.LayoutParams(dp48, dp48, Gravity.CENTER));
            bulle.addView(media, marge(dp8));
            bulle.addView(legende, marge(dp4));

            doc.setOrientation(LinearLayout.HORIZONTAL);
            doc.setGravity(Gravity.CENTER_VERTICAL);
            doc.setBackground(Vues.forme(c, Jetons.PAGE, 12, Jetons.FILET));
            doc.setPadding(dp12, dp8, dp12, dp8);
            ImageView icone = new ImageView(c);
            icone.setImageResource(R.drawable.ic_document);
            icone.setImageTintList(android.content.res.ColorStateList.valueOf(Jetons.ENCRE2));
            icone.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams li = new LinearLayout.LayoutParams(dp24, dp24);
            li.setMarginEnd(dp12);
            doc.addView(icone, li);
            LinearLayout docTextes = new LinearLayout(c);
            docTextes.setOrientation(LinearLayout.VERTICAL);
            docNom.setMaxLines(2);
            docNom.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            docTextes.addView(docNom);
            docTextes.addView(docInfo);
            doc.addView(docTextes);
            bulle.addView(doc, marge(dp8));

            configurerTexte();
            bulle.addView(texte, marge(dp4));

            lireSuite.setPadding(0, dp4, dp12, dp4);
            lireSuite.setOnClickListener(v -> {
                if (idCourant == null || idCourant.isEmpty()) return;
                if (!textesDeplies.remove(idCourant)) textesDeplies.add(idCourant);
                notifyDataSetChanged();
            });
            lireSuite.setOnLongClickListener(longClicLigne);
            bulle.addView(lireSuite, marge(dp2));

            bulle.addView(etatEnvoiVue, marge(dp4));

            reaction.setBackground(Vues.forme(c, Jetons.PAGE, 12, Jetons.FILET));
            reaction.setPadding(dp8, dp2, dp8, dp2);
            reaction.setOnClickListener(v -> {
                if (ecouteur != null && msgCourant != null) ecouteur.retirerReaction(msgCourant);
            });
            reaction.setOnLongClickListener(longClicLigne);
            colonne.addView(reaction, marge(dp4));
        }

        private void configurerTexte() {
            Vues.interligne(texte, 5);
            final int slop = ViewConfiguration.get(c).getScaledTouchSlop();
            final int delaiLong = ViewConfiguration.getLongPressTimeout();
            texte.setOnTouchListener((v, ev) -> {
                switch (ev.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN: {
                        annulerTouchTexte();
                        ClickableSpan span = spanTouche(texte, ev);
                        if (span == null) return false;
                        spanDown = span;
                        touchDownX = ev.getX();
                        touchDownY = ev.getY();
                        principal.postDelayed(declencherAppuiLong, delaiLong);
                        return true;
                    }
                    case MotionEvent.ACTION_MOVE:
                        if (spanDown != null && (Math.abs(ev.getX() - touchDownX) > slop
                                || Math.abs(ev.getY() - touchDownY) > slop)) {
                            principal.removeCallbacks(declencherAppuiLong);
                            spanDown = null;
                        }
                        return false;
                    case MotionEvent.ACTION_UP: {
                        principal.removeCallbacks(declencherAppuiLong);
                        ClickableSpan cible = spanDown;
                        boolean appuiLong = appuiLongFait;
                        spanDown = null;
                        appuiLongFait = false;
                        if (!appuiLong && cible != null) {
                            ClickableSpan span = spanTouche(texte, ev);
                            if (span == cible) {
                                span.onClick(v);
                                return true;
                            }
                        }
                        return false;
                    }
                    case MotionEvent.ACTION_CANCEL:
                        annulerTouchTexte();
                        return false;
                    default:
                        return false;
                }
            });
        }

        private void annulerTouchTexte() {
            principal.removeCallbacks(declencherAppuiLong);
            spanDown = null;
            appuiLongFait = false;
        }

        private ClickableSpan spanTouche(TextView tv, MotionEvent ev) {
            CharSequence cs = tv.getText();
            if (!(cs instanceof Spanned)) return null;
            Layout layout = tv.getLayout();
            if (layout == null) return null;
            int x = (int) ev.getX() - tv.getTotalPaddingLeft() + tv.getScrollX();
            int y = (int) ev.getY() - tv.getTotalPaddingTop() + tv.getScrollY();
            if (y < 0 || y >= layout.getHeight() || x < 0 || x >= tv.getWidth()) return null;
            int line = layout.getLineForVertical(y);
            if (x < layout.getLineLeft(line) || x > layout.getLineRight(line)) return null;
            int off = layout.getOffsetForHorizontal(line, x);
            ClickableSpan[] spans = ((Spanned) cs).getSpans(off, off, ClickableSpan.class);
            return spans.length > 0 ? spans[0] : null;
        }

        private LinearLayout.LayoutParams marge(int hautPx) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            p.topMargin = hautPx;
            return p;
        }

        private String libelleJour(long ts) {
            calMsg.setTimeInMillis(ts);
            calCourant.setTimeInMillis(System.currentTimeMillis());
            if (calMsg.get(Calendar.YEAR) == calCourant.get(Calendar.YEAR)
                    && calMsg.get(Calendar.DAY_OF_YEAR) == calCourant.get(Calendar.DAY_OF_YEAR)) {
                return "Aujourd'hui";
            }
            int anneeCourante = calCourant.get(Calendar.YEAR);
            calCourant.add(Calendar.DAY_OF_YEAR, -1);
            if (calMsg.get(Calendar.YEAR) == calCourant.get(Calendar.YEAR)
                    && calMsg.get(Calendar.DAY_OF_YEAR) == calCourant.get(Calendar.DAY_OF_YEAR)) {
                return "Hier";
            }
            Date d = new Date(ts);
            return calMsg.get(Calendar.YEAR) == anneeCourante ? formatJourAnnee.format(d) : formatJourAutreAnnee.format(d);
        }

        void appliquerVignette(String id, Bitmap b) {
            image.animate().cancel();
            image.setImageBitmap(b);
            if (Vues.mouvement()) {
                image.setAlpha(0f);
                image.animate().alpha(1f).setDuration(150)
                        .setInterpolator(new DecelerateInterpolator())
                        .withEndAction(() -> {
                            if (id.equals(idCourant)) media.setBackground(null);
                        })
                        .start();
            } else {
                image.setAlpha(1f);
                media.setBackground(null);
            }
        }

        void animerSurbrillance() {
            surbrilleActif = true;
            annulerAnimSurbrillance();
            int depart = (fondSurbrillance.getColor() >>> 24) & 0xff;
            if (!Vues.mouvement()) {
                appliquerAlphaSurbrillance(0x24);
                return;
            }
            if (depart == 0x24) return;
            ValueAnimator a = ValueAnimator.ofInt(depart, 0x24);
            a.setDuration(200);
            a.setInterpolator(new DecelerateInterpolator());
            a.addUpdateListener(anim -> {
                if (animSurbrillance == anim) appliquerAlphaSurbrillance((int) anim.getAnimatedValue());
            });
            a.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    if (animSurbrillance == animation) animSurbrillance = null;
                }
            });
            animSurbrillance = a;
            a.start();
        }

        void eteindreSurbrillance() {
            surbrilleActif = false;
            annulerAnimSurbrillance();
            int depart = (fondSurbrillance.getColor() >>> 24) & 0xff;
            if (depart == 0) return;
            if (!Vues.mouvement() || !racine.isAttachedToWindow()) {
                appliquerAlphaSurbrillance(0);
                return;
            }
            ValueAnimator a = ValueAnimator.ofInt(depart, 0);
            a.setDuration(200);
            a.setInterpolator(new DecelerateInterpolator());
            a.addUpdateListener(anim -> {
                if (animSurbrillance == anim) appliquerAlphaSurbrillance((int) anim.getAnimatedValue());
            });
            a.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    if (animSurbrillance == animation) {
                        animSurbrillance = null;
                        appliquerAlphaSurbrillance(0);
                    }
                }
            });
            animSurbrillance = a;
            a.start();
        }

        private void eteindreSurbrillanceDirect() {
            surbrilleActif = false;
            annulerAnimSurbrillance();
            if (fondSurbrillance.getColor() != 0) appliquerAlphaSurbrillance(0);
        }

        private void annulerAnimSurbrillance() {
            if (animSurbrillance != null) {
                ValueAnimator a = animSurbrillance;
                animSurbrillance = null;
                a.cancel();
            }
        }

        private void appliquerAlphaSurbrillance(int alpha) {
            fondSurbrillance.setColor(alpha <= 0 ? 0 : ((alpha & 0xff) << 24) | (Jetons.VERT & 0x00ffffff));
        }

        private void cacherMedia() {
            image.animate().cancel();
            image.setAlpha(1f);
            if (image.getDrawable() != null) image.setImageDrawable(null);
            if (media.getBackground() != null) media.setBackground(null);
            media.setVisibility(View.GONE);
        }

        void lier(Agents.Msg m, Agents.Msg prev, int position) {
            annulerTouchTexte();
            msgCourant = m;
            JSONObject j = m.j;
            boolean moi = m.humain();
            boolean supprime = j.optBoolean("supprime", false);
            boolean accuse = "accuse".equals(m.genre);
            boolean compactAccuse = accuse && !supprime && !accusesDeplies.contains(m.id);
            boolean suite = prev != null && !accuse && !supprime && estSuite(prev, m);
            String trav = moi ? "" : etatTravail(m);
            boolean travaille = !trav.isEmpty();
            boolean modifie = j.optBoolean("modifie", false);
            // DISCRET n'atteint pas 4,5:1 sur le vert doux : les bulles de Kevin passent à ENCRE2
            int secondaire = moi ? Jetons.ENCRE2 : Jetons.DISCRET;
            int contenu = moi ? contenuMoi : contenuAgent;

            if (position == 0 || prev == null || jourDe(m.ts) != jourDe(prev.ts)) {
                jourSep.setText(libelleJour(m.ts));
                jourSep.setVisibility(View.VISIBLE);
            } else {
                jourSep.setVisibility(View.GONE);
            }

            int cote = moi ? 1 : 0;
            if (cote != dernierCote || suite != dernierSuite) {
                corpsLigne.setGravity(moi ? Gravity.END : Gravity.START);
                corpsLigne.setPadding(moi ? padMoiG : padAgentG, suite ? padVSuite : padV,
                        moi ? padMoiD : padAgentD, padV);
                dernierSuite = suite;
            }
            if (cote != dernierCote) {
                colonne.setGravity(moi ? Gravity.END : Gravity.START);
                bulle.setBackground(moi ? fondMoi : fondAgent);
                transfere.setTextColor(secondaire);
                tete.setTextColor(secondaire);
                legende.setTextColor(secondaire);
                dernierCote = cote;
            }
            if (contenu != dernierContenu) {
                tete.setMaxWidth(contenu);
                accuseCompact.setMaxWidth(contenu);
                cite.setMaxWidth(contenu);
                docNom.setMaxWidth(contenu - dp60);
                texte.setMaxWidth(contenu);
                lireSuite.setMaxWidth(contenu);
                etatEnvoiVue.setMaxWidth(contenu);
                dernierContenu = contenu;
            }

            if (moi) {
                if (botCle != null || bot.getVisibility() != View.GONE) {
                    arreter(bot);
                    bot.setImageDrawable(null);
                    bot.setVisibility(View.GONE);
                    botCle = null;
                }
            } else if (suite) {
                if (botCle != null || bot.getVisibility() != View.INVISIBLE) {
                    arreter(bot);
                    bot.setImageDrawable(null);
                    bot.setVisibility(View.INVISIBLE);
                    botCle = null;
                }
            } else {
                if (bot.getVisibility() != View.VISIBLE) bot.setVisibility(View.VISIBLE);
                String cle = m.bot() + (travaille ? " " + m.id : "");
                if (!cle.equals(botCle)) {   // un bot au travail garde son mouvement d'un affichage à l'autre
                    arreter(bot);
                    Drawable d = c.getDrawable(dessin(m.bot(), travaille));
                    bot.setImageDrawable(d);
                    if (travaille && d instanceof Animatable && Vues.mouvement()) ((Animatable) d).start();
                    botCle = cle;
                }
            }

            String type = m.type;
            boolean visuel = !compactAccuse && !supprime
                    && ("image".equals(type) || "video".equals(type) || "sticker".equals(type));
            String b64 = visuel ? j.optString("vignette", "") : "";
            boolean aVignette = visuel && !b64.isEmpty() && !echecs.contains(m.id);
            Bitmap v = aVignette ? vignettes.get(m.id) : null;

            String etatEnvoi = moi ? j.optString("_etatEnvoi", "") : "";
            if (moi && etatEnvoi.isEmpty() && coches.contains(m.id)) etatEnvoi = "envoye";

            CacheMsg cache = cacheDe(m, moi, trav, modifie, supprime, aVignette, etatEnvoi);
            epingleBadge.setVisibility(epingles.contains(m.id) ? View.VISIBLE : View.GONE);

            if (compactAccuse) {
                transfere.setVisibility(View.GONE);
                tete.setVisibility(View.GONE);
                accuseCompact.setText(cache.accuseLigne != null ? cache.accuseLigne : "");
                accuseCompact.setVisibility(View.VISIBLE);
                citeIdCourant = "";
                cite.setOnClickListener(null);
                cite.setClickable(false);
                cite.setOnLongClickListener(null);
                cite.setLongClickable(false);
                cite.setVisibility(View.GONE);
                cacherMedia();
                legende.setVisibility(View.GONE);
                doc.setVisibility(View.GONE);
                texte.setVisibility(View.GONE);
                lireSuite.setVisibility(View.GONE);
            } else {
                accuseCompact.setVisibility(View.GONE);
                transfere.setVisibility(j.optBoolean("transfere", false) && !supprime ? View.VISIBLE : View.GONE);

                if (suite) {
                    if (cache.teteSuite != null) {
                        tete.setText(cache.teteSuite);
                        tete.setVisibility(View.VISIBLE);
                    } else {
                        tete.setVisibility(View.GONE);
                    }
                } else {
                    tete.setText(cache.tete);
                    tete.setVisibility(View.VISIBLE);
                }

                if (cache.citeTexte != null) {
                    citeIdCourant = cache.citeId != null ? cache.citeId : "";
                    boolean citeCliquable = !citeIdCourant.isEmpty();
                    cite.setText(cache.citeTexte);
                    cite.setOnClickListener(citeCliquable ? clicCitation : null);
                    cite.setClickable(citeCliquable);
                    cite.setOnLongClickListener(citeCliquable ? longClicLigne : null);
                    cite.setLongClickable(citeCliquable);
                    cite.setVisibility(View.VISIBLE);
                } else {
                    citeIdCourant = "";
                    cite.setOnClickListener(null);
                    cite.setClickable(false);
                    cite.setOnLongClickListener(null);
                    cite.setLongClickable(false);
                    cite.setVisibility(View.GONE);
                }

                if (aVignette) {
                    lierMedia(m, j, type, b64, v, contenu);
                } else {
                    cacherMedia();
                }

                if (cache.legende != null) {
                    legende.setText(cache.legende);
                    legende.setVisibility(View.VISIBLE);
                } else {
                    legende.setVisibility(View.GONE);
                }

                if (cache.docNom != null) {
                    docNom.setText(cache.docNom);
                    docInfo.setText(cache.docInfo);
                    doc.setVisibility(View.VISIBLE);
                } else {
                    doc.setVisibility(View.GONE);
                }

                int texteCouleur = supprime ? secondaire : accuse ? Jetons.ENCRE2 : Jetons.ENCRE;
                if (!texteTailleInit || accuse != dernierAccuse) {
                    texte.setTextSize(TypedValue.COMPLEX_UNIT_SP, accuse ? 13 : 15);
                    dernierAccuse = accuse;
                    texteTailleInit = true;
                }
                if (texteCouleur != dernierTexteCouleur) {
                    texte.setTextColor(texteCouleur);
                    dernierTexteCouleur = texteCouleur;
                }

                boolean estLong = !supprime && (cache.longTexte || textesLongs.contains(m.id));
                boolean deplie = textesDeplies.contains(m.id);
                if (estLong && !deplie) {
                    texte.setMaxLines(12);
                    texte.setEllipsize(TextUtils.TruncateAt.END);
                } else {
                    texte.setMaxLines(Integer.MAX_VALUE);
                    texte.setEllipsize(null);
                }
                texte.setText(cache.corpsFormate);
                boolean aTexte = cache.corpsFormate.length() > 0;
                texte.setVisibility(aTexte ? View.VISIBLE : View.GONE);
                if (estLong && aTexte) {
                    lireSuite.setText(deplie ? "Réduire" : "Lire la suite");
                    lireSuite.setVisibility(View.VISIBLE);
                } else {
                    lireSuite.setVisibility(View.GONE);
                }
                if (!estLong && aTexte && !supprime && !m.id.isEmpty()) {
                    final String idMsg = m.id;
                    texte.post(() -> {
                        if (idMsg.equals(idCourant) && texte.getVisibility() == View.VISIBLE
                                && texte.getLineCount() > 12 && textesLongs.add(idMsg)) {
                            notifyDataSetChanged();
                        }
                    });
                }
            }

            if (moi && "echec".equals(etatEnvoi)) {
                etatEnvoiVue.setText("Non envoyé · Toucher pour réessayer");
                etatEnvoiVue.setVisibility(View.VISIBLE);
            } else {
                etatEnvoiVue.setVisibility(View.GONE);
            }

            String r = supprime ? "" : j.optString("reaction", "");
            reaction.setText(r);
            reaction.setContentDescription(r.isEmpty() ? null : "Réaction " + r);
            reaction.setVisibility(r.isEmpty() ? View.GONE : View.VISIBLE);

            boolean surbrille = !m.id.isEmpty() && m.id.equals(idSurbrille);
            if (surbrille) {
                if (!surbrilleActif || !m.id.equals(idCourant)) animerSurbrillance();
            } else {
                eteindreSurbrillanceDirect();
            }

            idCourant = m.id;
            if (aAnimer.remove(m.id)) Vues.glisserMessage(racine);
            else Vues.repos(racine);
        }

        private void lierMedia(Agents.Msg m, JSONObject j, String type, String b64, Bitmap v, int contenu) {
            int bw = 0, bh = 0;
            if (v != null) {
                bw = v.getWidth();
                bh = v.getHeight();
            } else {
                int[] dim = dimensions.get(m.id);
                if (dim != null) {
                    bw = dim[0];
                    bh = dim[1];
                } else {
                    int jw = j.optInt("largeur", 0), jh = j.optInt("hauteur", 0);
                    if (jw > 0 && jh > 0) {
                        bw = jw;
                        bh = jh;
                    }
                }
            }
            int w = Math.min(contenu, mediaMaxW);
            int h = bw > 0 && bh > 0
                    ? Math.min(mediaMaxH, Math.max(mediaMinH, w * bh / bw))
                    : Math.min(mediaMaxH, Math.max(mediaMinH, w * 3 / 4));
            if (w != dernierImageW || h != dernierImageH) {
                image.setLayoutParams(new FrameLayout.LayoutParams(w, h));
                dernierImageW = w;
                dernierImageH = h;
            }
            if (v != null) {
                if (!m.id.equals(idCourant) || image.getDrawable() == null) {
                    image.animate().cancel();
                    image.setAlpha(1f);
                    image.setImageBitmap(v);
                    if (media.getBackground() != null) media.setBackground(null);
                }
            } else {
                image.animate().cancel();
                image.setImageDrawable(null);
                image.setAlpha(0f);
                if (media.getBackground() != fondMediaAttente) media.setBackground(fondMediaAttente);
                chargerVignette(m.id, b64);
            }
            image.setContentDescription("video".equals(type) ? "Vidéo, touche pour la lire" : "Photo, touche pour l'ouvrir");
            jouer.setVisibility("video".equals(type) ? View.VISIBLE : View.GONE);
            media.setVisibility(View.VISIBLE);
        }
    }
}
