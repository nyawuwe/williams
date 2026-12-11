package pc.faucon.mobile;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Insets;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Base64;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Galerie modale des médias et pièces du fil : onglets par catégorie avec compteurs,
 * groupement par mois, grille à 3 colonnes pour les images/vidéos et cartes détaillées pour les documents.
 */
final class Galerie {
    interface Hote {
        List<Agents.Msg> messages();
        boolean localEpuise();
        void chargerToutLocal(Runnable quandFini);
        void ouvrir(Agents.Msg m);
        void allerA(String id);
    }

    private static final String ONGLET_TOUT = "Tout";
    private static final String ONGLET_IMAGES = "Images";
    private static final String ONGLET_VIDEOS = "Vidéos";
    private static final String ONGLET_PDF = "PDF";
    private static final String ONGLET_PAGES = "Pages";
    private static final String ONGLET_AUDIO = "Audio";
    private static final String ONGLET_DOCUMENTS = "Documents";
    private static final String[] ONGLETS = {
            ONGLET_TOUT, ONGLET_IMAGES, ONGLET_VIDEOS, ONGLET_PDF, ONGLET_PAGES, ONGLET_AUDIO, ONGLET_DOCUMENTS
    };

    private static final int NB_COLONNES = 3;
    private static final long DUREE_ANIM_MS = 200L;
    private static final ThreadLocal<SimpleDateFormat> FORMAT_MOIS =
            ThreadLocal.withInitial(() -> new SimpleDateFormat("MMMM yyyy", Locale.FRANCE));

    private static Dialog dialogue;

    private Galerie() {}

    /** Détermine l'onglet d'un message média ou pièce, ou null s'il doit être ignoré. */
    static String categorie(Agents.Msg m) {
        if (m == null || m.technique) return null;
        if (m.j != null && m.j.optBoolean("supprime", false)) return null;
        String type = m.type != null ? m.type : "";
        if (type.isEmpty() || "texte".equals(type) || "autre".equals(type)) return null;

        String mime = m.j != null ? m.j.optString("mime", "").toLowerCase(Locale.ROOT).trim() : "";
        String nom = m.j != null ? m.j.optString("nom", "").toLowerCase(Locale.ROOT).trim() : "";

        if ("image".equals(type) || "sticker".equals(type)) return ONGLET_IMAGES;
        if ("video".equals(type)) return ONGLET_VIDEOS;
        if ("audio".equals(type) || mime.startsWith("audio/")) return ONGLET_AUDIO;
        if ("document".equals(type)) {
            if (mime.contains("pdf") || nom.endsWith(".pdf")) return ONGLET_PDF;
            if (mime.contains("html") || nom.endsWith(".html") || nom.endsWith(".htm")) return ONGLET_PAGES;
            return ONGLET_DOCUMENTS;
        }
        return null;
    }

    /** Affiche la boîte de dialogue modale de la galerie. */
    static void afficher(Context c, Hote hote) {
        if (c == null || hote == null) return;
        if (dialogue != null && dialogue.isShowing()) dialogue.dismiss();

        Dialog d = new Dialog(c, android.R.style.Theme_DeviceDefault_Light_NoActionBar);
        dialogue = d;
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0x00000000));
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }

        FrameLayout fond = creerFond(c, d);
        LinearLayout feuille = creerFeuille(c);
        feuille.addView(creerEntete(c, d));

        Button[] boutonsOnglets = new Button[ONGLETS.length];
        feuille.addView(creerBarreOnglets(c, boutonsOnglets));

        Button chargerTout = Vues.lien(c, "Charger tout l'historique local");
        chargerTout.setSingleLine(false);
        chargerTout.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        chargerTout.setVisibility(hote.localEpuise() ? View.GONE : View.VISIBLE);
        feuille.addView(chargerTout, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View filet = new View(c);
        filet.setBackgroundColor(Jetons.FILET);
        feuille.addView(filet, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Jetons.dp(c, 1))));

        FrameLayout corps = new FrameLayout(c);
        ListView liste = creerListe(c);
        TextView vide = creerVueVide(c);
        corps.addView(liste, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        corps.addView(vide, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        feuille.addView(corps, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        fond.addView(feuille, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.BOTTOM));

        Session session = new Session(c, d, hote, boutonsOnglets, liste, vide);
        liste.setAdapter(session.adaptateur);

        for (int i = 0; i < ONGLETS.length; i++) {
            final int idx = i;
            boutonsOnglets[i].setOnClickListener(v -> session.choisirOnglet(idx));
        }

        chargerTout.setOnClickListener(v -> {
            Vues.activer(chargerTout, false);
            chargerTout.setText("Chargement de l'historique local…");
            hote.chargerToutLocal(() -> session.principal.post(() -> {
                if (!d.isShowing()) return;
                chargerTout.setVisibility(hote.localEpuise() ? View.GONE : View.VISIBLE);
                Vues.activer(chargerTout, true);
                chargerTout.setText("Charger tout l'historique local");
                session.recharger();
            }));
        });

        session.recharger();

        d.setContentView(fond);
        d.setOnDismissListener(di -> {
            session.fermer();
            if (dialogue == d) dialogue = null;
        });
        d.show();
        animerEntree(c, fond, feuille);
    }

    private static FrameLayout creerFond(Context c, Dialog d) {
        FrameLayout fond = new FrameLayout(c);
        fond.setBackgroundColor(0x5517191c);
        fond.setOnClickListener(v -> d.dismiss());
        if (Build.VERSION.SDK_INT >= 35) {
            fond.setOnApplyWindowInsetsListener((v, ins) -> {
                Insets b = ins.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                fond.setPadding(b.left, b.top + Jetons.dp(c, 24), b.right, b.bottom);
                return WindowInsets.CONSUMED;
            });
        } else {
            fond.setPadding(0, Jetons.dp(c, 24), 0, 0);
        }
        return fond;
    }

    private static LinearLayout creerFeuille(Context c) {
        LinearLayout feuille = new LinearLayout(c);
        feuille.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable fondFeuille = new GradientDrawable();
        fondFeuille.setColor(Jetons.PAGE);
        float r = Jetons.dp(c, 16);
        fondFeuille.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        feuille.setBackground(fondFeuille);
        feuille.setClickable(true);
        return feuille;
    }

    private static LinearLayout creerEntete(Context c, Dialog d) {
        LinearLayout tete = new LinearLayout(c);
        tete.setOrientation(LinearLayout.HORIZONTAL);
        tete.setGravity(Gravity.CENTER_VERTICAL);
        tete.setPadding(Jetons.dp(c, 16), Jetons.dp(c, 10), Jetons.dp(c, 8), Jetons.dp(c, 4));
        TextView titre = Vues.titre(c, 18, Jetons.ENCRE);
        titre.setText("Galerie des médias");
        tete.addView(titre, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        View fermer = Vues.icone(c, R.drawable.ic_fermer, "Fermer la galerie", Jetons.ENCRE2);
        fermer.setOnClickListener(v -> d.dismiss());
        tete.addView(fermer, new LinearLayout.LayoutParams(Jetons.dp(c, 48), Jetons.dp(c, 48)));
        return tete;
    }

    private static HorizontalScrollView creerBarreOnglets(Context c, Button[] boutons) {
        HorizontalScrollView scroll = new HorizontalScrollView(c);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout rangee = new LinearLayout(c);
        rangee.setOrientation(LinearLayout.HORIZONTAL);
        rangee.setPadding(Jetons.dp(c, 16), Jetons.dp(c, 2), Jetons.dp(c, 16), Jetons.dp(c, 6));
        int marge = Jetons.dp(c, 8);
        for (int i = 0; i < ONGLETS.length; i++) {
            Button b = Vues.pastille(c, ONGLETS[i] + "  0");
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i < ONGLETS.length - 1) lp.setMarginEnd(marge);
            rangee.addView(b, lp);
            boutons[i] = b;
        }
        scroll.addView(rangee);
        return scroll;
    }

    private static ListView creerListe(Context c) {
        ListView liste = new ListView(c);
        liste.setDivider(null);
        liste.setDividerHeight(0);
        liste.setSelector(new ColorDrawable(0));
        liste.setClipToPadding(false);
        liste.setPadding(0, Jetons.dp(c, 4), 0, Jetons.dp(c, 20));
        return liste;
    }

    private static TextView creerVueVide(Context c) {
        TextView vide = Vues.texte(c, 14, Jetons.DISCRET);
        vide.setGravity(Gravity.CENTER);
        vide.setPadding(Jetons.dp(c, 24), Jetons.dp(c, 24), Jetons.dp(c, 24), Jetons.dp(c, 24));
        vide.setVisibility(View.GONE);
        return vide;
    }

    private static void animerEntree(Context c, View fond, View feuille) {
        if (!Vues.mouvement()) return;
        DecelerateInterpolator interp = new DecelerateInterpolator();
        fond.setAlpha(0f);
        fond.animate().alpha(1f).setDuration(DUREE_ANIM_MS).setInterpolator(interp).start();
        feuille.setAlpha(0f);
        feuille.setTranslationY(Jetons.dp(c, 24));
        feuille.animate().alpha(1f).translationY(0f).setDuration(DUREE_ANIM_MS).setInterpolator(interp).start();
    }

    private static String libelleMois(long ts) {
        if (ts <= 0) return "Date inconnue";
        String brut = FORMAT_MOIS.get().format(new Date(ts));
        if (brut == null || brut.isEmpty()) return "Date inconnue";
        return Character.toUpperCase(brut.charAt(0)) + brut.substring(1);
    }

    private static boolean estGrille(String onglet) {
        return ONGLET_IMAGES.equals(onglet) || ONGLET_VIDEOS.equals(onglet);
    }

    private static boolean estVisuel(Agents.Msg m) {
        return "image".equals(m.type) || "video".equals(m.type) || "sticker".equals(m.type);
    }

    private static String nomAffiche(Agents.Msg m) {
        String r = Agents.resume(m);
        if (r == null) return "Document";
        String propre = r.replace('\r', ' ').replace('\n', ' ').trim();
        return propre.isEmpty() ? "Document" : propre;
    }

    private static String typeCarte(Agents.Msg m, String mime, String nom) {
        String lisible = Fil.typeLisible(mime, nom);
        if (!"fichier".equals(lisible)) return lisible;
        switch (m.type) {
            case "image":
                return "image";
            case "video":
                return "vidéo";
            case "audio":
                return "audio";
            case "sticker":
                return "autocollant";
            default:
                return lisible;
        }
    }

    private static String auteurAffiche(Agents.Msg m) {
        if (m.nom != null && !m.nom.trim().isEmpty()) return m.nom.trim();
        return m.humain() ? "Kevin" : "Agent";
    }

    // ---------------------------------------------------------------- session et cache vignettes

    private interface RecepteurVignette {
        void quandVignettePrete(String id, Bitmap b);
    }

    private static final class Entree {
        final Agents.Msg msg;
        final String cat;

        Entree(Agents.Msg msg, String cat) {
            this.msg = msg;
            this.cat = cat;
        }
    }

    private static final class Ligne {
        static final int TYPE_MOIS = 0;
        static final int TYPE_GRILLE = 1;
        static final int TYPE_CARTE = 2;

        final int type;
        final String mois;
        final List<Entree> tuiles;
        final Entree carte;

        private Ligne(int type, String mois, List<Entree> tuiles, Entree carte) {
            this.type = type;
            this.mois = mois;
            this.tuiles = tuiles;
            this.carte = carte;
        }

        static Ligne mois(String titre) {
            return new Ligne(TYPE_MOIS, titre, null, null);
        }

        static Ligne grille(List<Entree> tuiles) {
            return new Ligne(TYPE_GRILLE, null, tuiles, null);
        }

        static Ligne carte(Entree e) {
            return new Ligne(TYPE_CARTE, null, null, e);
        }
    }

    private static final class Session {
        final Context c;
        final Dialog d;
        final Hote hote;
        final Button[] boutonsOnglets;
        final ListView liste;
        final TextView vide;
        final Handler principal = new Handler(Looper.getMainLooper());
        final LruCache<String, Bitmap> vignettes = new LruCache<String, Bitmap>(4 << 20) {
            @Override
            protected int sizeOf(String id, Bitmap b) {
                return b.getByteCount();
            }
        };
        final Set<String> enCours = new HashSet<>();
        final Set<String> echecs = new HashSet<>();
        final Set<RecepteurVignette> recepteurs = Collections.newSetFromMap(new WeakHashMap<>());
        final ExecutorService decodeur = Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "faucon-galerie-vignette");
            t.setDaemon(true);
            return t;
        });
        final List<Entree> toutes = new ArrayList<>();
        final List<Ligne> lignes = new ArrayList<>();
        final AdaptateurGalerie adaptateur;
        int ongletIndex = 0;
        boolean ferme = false;

        Session(Context c, Dialog d, Hote hote, Button[] boutonsOnglets, ListView liste, TextView vide) {
            this.c = c;
            this.d = d;
            this.hote = hote;
            this.boutonsOnglets = boutonsOnglets;
            this.liste = liste;
            this.vide = vide;
            this.adaptateur = new AdaptateurGalerie(this);
        }

        void recharger() {
            toutes.clear();
            List<Agents.Msg> source = hote.messages();
            Map<String, Integer> compteurs = new HashMap<>();
            for (String o : ONGLETS) compteurs.put(o, 0);

            if (source != null) {
                for (int i = source.size() - 1; i >= 0; i--) {
                    Agents.Msg m = source.get(i);
                    String cat = categorie(m);
                    if (cat == null) continue;
                    toutes.add(new Entree(m, cat));
                    compteurs.put(cat, compteurs.get(cat) + 1);
                }
            }
            Collections.sort(toutes, (a, b) -> Long.compare(b.msg.ts, a.msg.ts));
            compteurs.put(ONGLET_TOUT, toutes.size());

            for (int i = 0; i < ONGLETS.length; i++) {
                String nom = ONGLETS[i];
                int n = compteurs.get(nom);
                boutonsOnglets[i].setText(nom + "  " + n);
            }
            appliquerOnglet(false);
        }

        void choisirOnglet(int index) {
            if (index < 0 || index >= ONGLETS.length || index == ongletIndex) return;
            ongletIndex = index;
            appliquerOnglet(true);
        }

        private void appliquerOnglet(boolean remonter) {
            String actif = ONGLETS[ongletIndex];
            for (int i = 0; i < boutonsOnglets.length; i++) {
                Vues.choisir(boutonsOnglets[i], i == ongletIndex);
            }

            Map<String, List<Entree>> parMois = new LinkedHashMap<>();
            for (Entree e : toutes) {
                if (!ONGLET_TOUT.equals(actif) && !actif.equals(e.cat)) continue;
                String mois = libelleMois(e.msg.ts);
                List<Entree> groupe = parMois.get(mois);
                if (groupe == null) {
                    groupe = new ArrayList<>();
                    parMois.put(mois, groupe);
                }
                groupe.add(e);
            }

            lignes.clear();
            boolean grille = estGrille(actif);
            for (Map.Entry<String, List<Entree>> entry : parMois.entrySet()) {
                lignes.add(Ligne.mois(entry.getKey()));
                List<Entree> items = entry.getValue();
                if (grille) {
                    for (int i = 0; i < items.size(); i += NB_COLONNES) {
                        int fin = Math.min(items.size(), i + NB_COLONNES);
                        lignes.add(Ligne.grille(items.subList(i, fin)));
                    }
                } else {
                    for (Entree e : items) {
                        lignes.add(Ligne.carte(e));
                    }
                }
            }

            adaptateur.notifyDataSetChanged();
            if (lignes.isEmpty()) {
                vide.setText(toutes.isEmpty() ? "Aucun média dans l'historique chargé" : "Aucun élément dans « " + actif + " »");
                vide.setVisibility(View.VISIBLE);
            } else {
                vide.setVisibility(View.GONE);
                if (remonter) liste.setSelection(0);
            }
        }

        Bitmap vignetteOuCharger(Agents.Msg m) {
            if (m == null || m.id.isEmpty() || m.j == null || echecs.contains(m.id)) return null;
            String b64 = m.j.optString("vignette", "");
            if (b64.isEmpty()) return null;
            Bitmap cache = vignettes.get(m.id);
            if (cache != null) return cache;
            if (enCours.add(m.id)) chargerVignette(m.id, b64);
            return null;
        }

        private void chargerVignette(String id, String b64) {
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
                    if (ferme || !d.isShowing()) return;
                    if (resultat == null) {
                        echecs.add(id);
                        return;
                    }
                    vignettes.put(id, resultat);
                    for (RecepteurVignette r : recepteurs) {
                        r.quandVignettePrete(id, resultat);
                    }
                });
            });
        }

        void ouvrir(Agents.Msg m) {
            if (m == null) return;
            d.dismiss();
            hote.ouvrir(m);
        }

        void allerA(Agents.Msg m) {
            if (m == null) return;
            d.dismiss();
            hote.allerA(m.id);
        }

        void fermer() {
            ferme = true;
            principal.removeCallbacksAndMessages(null);
            decodeur.shutdownNow();
            vignettes.evictAll();
            recepteurs.clear();
        }
    }

    // ---------------------------------------------------------------- adaptateur et vues de lignes

    private static final class AdaptateurGalerie extends BaseAdapter {
        private final Session session;

        AdaptateurGalerie(Session session) {
            this.session = session;
        }

        @Override
        public int getCount() {
            return session.lignes.size();
        }

        @Override
        public Ligne getItem(int position) {
            return position >= 0 && position < session.lignes.size() ? session.lignes.get(position) : null;
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public int getViewTypeCount() {
            return 3;
        }

        @Override
        public int getItemViewType(int position) {
            Ligne l = getItem(position);
            return l != null ? l.type : Ligne.TYPE_MOIS;
        }

        @Override
        public boolean isEnabled(int position) {
            return false;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            Ligne l = getItem(position);
            if (l == null) return new View(session.c);
            switch (l.type) {
                case Ligne.TYPE_GRILLE:
                    return vueGrille(l, convertView);
                case Ligne.TYPE_CARTE:
                    return vueCarte(l, convertView);
                default:
                    return vueMois(l, convertView);
            }
        }

        private View vueMois(Ligne l, View convertView) {
            TextView tv;
            if (convertView instanceof TextView) {
                tv = (TextView) convertView;
            } else {
                Context c = session.c;
                tv = Vues.titre(c, 13, Jetons.DISCRET);
                tv.setPadding(Jetons.dp(c, 16), Jetons.dp(c, 12), Jetons.dp(c, 16), Jetons.dp(c, 6));
            }
            tv.setText(l.mois);
            return tv;
        }

        private View vueGrille(Ligne l, View convertView) {
            RangeeGrilleVue holder;
            if (convertView != null && convertView.getTag() instanceof RangeeGrilleVue) {
                holder = (RangeeGrilleVue) convertView.getTag();
            } else {
                holder = new RangeeGrilleVue(session);
            }
            holder.lier(l.tuiles);
            return holder.racine;
        }

        private View vueCarte(Ligne l, View convertView) {
            CarteVue holder;
            if (convertView != null && convertView.getTag() instanceof CarteVue) {
                holder = (CarteVue) convertView.getTag();
            } else {
                holder = new CarteVue(session);
            }
            holder.lier(l.carte);
            return holder.racine;
        }
    }

    /** FrameLayout carré basé sur sa largeur pour les tuiles de la grille à 3 colonnes. */
    private static final class TuileCarree extends FrameLayout {
        TuileCarree(Context c) {
            super(c);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(widthMeasureSpec, widthMeasureSpec);
        }
    }

    private static final class RangeeGrilleVue {
        final LinearLayout racine;
        final TuileVue[] tuiles = new TuileVue[NB_COLONNES];

        RangeeGrilleVue(Session session) {
            Context c = session.c;
            racine = new LinearLayout(c);
            racine.setOrientation(LinearLayout.HORIZONTAL);
            int padH = Jetons.dp(c, 16);
            int gap = Jetons.dp(c, 4);
            racine.setPadding(padH, 0, padH, gap);
            for (int i = 0; i < NB_COLONNES; i++) {
                TuileVue tv = new TuileVue(session);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (i < NB_COLONNES - 1) lp.setMarginEnd(gap);
                racine.addView(tv.cadre, lp);
                tuiles[i] = tv;
            }
            racine.setTag(this);
        }

        void lier(List<Entree> items) {
            for (int i = 0; i < NB_COLONNES; i++) {
                Entree e = items != null && i < items.size() ? items.get(i) : null;
                tuiles[i].lier(e);
            }
        }
    }

    private static final class TuileVue implements RecepteurVignette {
        final Session session;
        final TuileCarree cadre;
        final ImageView image;
        final ImageView repli;
        final ImageView lecture;
        final TextView duree;
        String idCourant = "";
        Agents.Msg msgCourant;

        TuileVue(Session session) {
            this.session = session;
            Context c = session.c;
            cadre = new TuileCarree(c);
            cadre.setBackground(Vues.forme(c, Jetons.SURFACE, 8, Jetons.FILET));
            cadre.setClipToOutline(true);
            cadre.setForeground(Vues.touchable(c, 0, 8, 0));

            image = new ImageView(c);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            cadre.addView(image, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            int dp28 = Jetons.dp(c, 28);
            repli = new ImageView(c);
            repli.setImageResource(R.drawable.ic_galerie);
            repli.setImageTintList(ColorStateList.valueOf(Jetons.DISCRET));
            repli.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            cadre.addView(repli, new FrameLayout.LayoutParams(dp28, dp28, Gravity.CENTER));

            int dp40 = Jetons.dp(c, 40);
            lecture = new ImageView(c);
            lecture.setImageResource(R.drawable.ic_lecture);
            lecture.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            cadre.addView(lecture, new FrameLayout.LayoutParams(dp40, dp40, Gravity.CENTER));

            duree = Vues.titre(c, 11, Jetons.PAGE);
            duree.setBackground(Vues.forme(c, 0xaa17191c, 4, 0));
            duree.setPadding(Jetons.dp(c, 5), Jetons.dp(c, 2), Jetons.dp(c, 5), Jetons.dp(c, 2));
            FrameLayout.LayoutParams lpDuree = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM | Gravity.END);
            int m = Jetons.dp(c, 4);
            lpDuree.setMargins(m, m, m, m);
            cadre.addView(duree, lpDuree);

            cadre.setOnClickListener(v -> session.ouvrir(msgCourant));
            cadre.setOnLongClickListener(v -> {
                session.allerA(msgCourant);
                return true;
            });

            session.recepteurs.add(this);
        }

        void lier(Entree e) {
            if (e == null) {
                idCourant = "";
                msgCourant = null;
                image.setImageDrawable(null);
                cadre.setVisibility(View.INVISIBLE);
                cadre.setClickable(false);
                cadre.setLongClickable(false);
                return;
            }
            cadre.setVisibility(View.VISIBLE);
            cadre.setClickable(true);
            cadre.setLongClickable(true);
            msgCourant = e.msg;
            idCourant = e.msg.id;

            boolean video = ONGLET_VIDEOS.equals(e.cat) || "video".equals(e.msg.type);
            Bitmap bmp = session.vignetteOuCharger(e.msg);
            appliquerBitmap(bmp, video);

            long sec = e.msg.j != null ? e.msg.j.optLong("duree", 0) : 0;
            if (video && sec > 0) {
                duree.setText(Vues.duree(sec));
                duree.setVisibility(View.VISIBLE);
            } else {
                duree.setVisibility(View.GONE);
            }
            cadre.setContentDescription(nomAffiche(e.msg) + " · " + Vues.jour(e.msg.ts));
        }

        private void appliquerBitmap(Bitmap bmp, boolean video) {
            if (bmp != null) {
                image.setImageBitmap(bmp);
                image.setVisibility(View.VISIBLE);
                repli.setVisibility(View.GONE);
            } else {
                image.setImageDrawable(null);
                image.setVisibility(View.GONE);
                repli.setVisibility(video ? View.GONE : View.VISIBLE);
            }
            lecture.setVisibility(video ? View.VISIBLE : View.GONE);
        }

        @Override
        public void quandVignettePrete(String id, Bitmap b) {
            if (msgCourant == null || !id.equals(idCourant)) return;
            boolean video = "video".equals(msgCourant.type);
            appliquerBitmap(b, video);
        }
    }

    private static final class CarteVue implements RecepteurVignette {
        final Session session;
        final FrameLayout racine;
        final FrameLayout apercuBoite;
        final ImageView vignette;
        final ImageView icone;
        final ImageView badgeLecture;
        final TextView nomVue;
        final TextView metaVue;
        final TextView auteurVue;
        final Button ouvrirBtn;
        final Button voirBtn;
        String idCourant = "";
        Agents.Msg msgCourant;

        CarteVue(Session session) {
            this.session = session;
            Context c = session.c;

            racine = new FrameLayout(c);
            racine.setPadding(Jetons.dp(c, 16), 0, Jetons.dp(c, 16), Jetons.dp(c, 8));

            LinearLayout carte = new LinearLayout(c);
            carte.setOrientation(LinearLayout.VERTICAL);
            carte.setBackground(Vues.forme(c, Jetons.SURFACE, 12, Jetons.FILET));
            carte.setPadding(Jetons.dp(c, 12), Jetons.dp(c, 12), Jetons.dp(c, 12), Jetons.dp(c, 10));

            LinearLayout haut = new LinearLayout(c);
            haut.setOrientation(LinearLayout.HORIZONTAL);
            haut.setGravity(Gravity.CENTER_VERTICAL);

            int dp52 = Jetons.dp(c, 52);
            apercuBoite = new FrameLayout(c);
            apercuBoite.setBackground(Vues.forme(c, Jetons.PAGE, 8, Jetons.FILET));
            apercuBoite.setClipToOutline(true);

            vignette = new ImageView(c);
            vignette.setScaleType(ImageView.ScaleType.CENTER_CROP);
            apercuBoite.addView(vignette, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            int dp24 = Jetons.dp(c, 24);
            icone = new ImageView(c);
            icone.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            apercuBoite.addView(icone, new FrameLayout.LayoutParams(dp24, dp24, Gravity.CENTER));

            int dp28 = Jetons.dp(c, 28);
            badgeLecture = new ImageView(c);
            badgeLecture.setImageResource(R.drawable.ic_lecture);
            badgeLecture.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            apercuBoite.addView(badgeLecture, new FrameLayout.LayoutParams(dp28, dp28, Gravity.CENTER));

            LinearLayout.LayoutParams lpApercu = new LinearLayout.LayoutParams(dp52, dp52);
            lpApercu.setMarginEnd(Jetons.dp(c, 12));
            haut.addView(apercuBoite, lpApercu);

            LinearLayout textes = new LinearLayout(c);
            textes.setOrientation(LinearLayout.VERTICAL);

            nomVue = Vues.titre(c, 15, Jetons.ENCRE);
            nomVue.setMaxLines(2);
            nomVue.setEllipsize(TextUtils.TruncateAt.END);
            textes.addView(nomVue);

            metaVue = Vues.texte(c, 13, Jetons.ENCRE2);
            metaVue.setMaxLines(1);
            metaVue.setEllipsize(TextUtils.TruncateAt.END);
            metaVue.setPadding(0, Jetons.dp(c, 2), 0, 0);
            textes.addView(metaVue);

            auteurVue = Vues.texte(c, 12, Jetons.DISCRET);
            auteurVue.setMaxLines(1);
            auteurVue.setEllipsize(TextUtils.TruncateAt.END);
            auteurVue.setPadding(0, Jetons.dp(c, 2), 0, 0);
            textes.addView(auteurVue);

            haut.addView(textes, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            carte.addView(haut);

            LinearLayout actions = new LinearLayout(c);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            actions.setPadding(0, Jetons.dp(c, 8), 0, 0);

            voirBtn = Vues.bouton(c, "Voir", false);
            voirBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            LinearLayout.LayoutParams lpVoir = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lpVoir.setMarginEnd(Jetons.dp(c, 8));
            actions.addView(voirBtn, lpVoir);

            ouvrirBtn = Vues.bouton(c, "Ouvrir", true);
            ouvrirBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            actions.addView(ouvrirBtn);

            carte.addView(actions);
            racine.addView(carte);

            ouvrirBtn.setOnClickListener(v -> session.ouvrir(msgCourant));
            voirBtn.setOnClickListener(v -> session.allerA(msgCourant));
            racine.setTag(this);
            session.recepteurs.add(this);
        }

        void lier(Entree e) {
            if (e == null) return;
            msgCourant = e.msg;
            idCourant = e.msg.id;
            JSONObject j = e.msg.j;
            String mime = j != null ? j.optString("mime", "") : "";
            String nomFichier = j != null ? j.optString("nom", "") : "";
            long taille = j != null ? j.optLong("taille", 0) : 0;
            long duree = j != null ? j.optLong("duree", 0) : 0;

            nomVue.setText(nomAffiche(e.msg));

            List<String> infos = new ArrayList<>();
            infos.add(typeCarte(e.msg, mime, nomFichier));
            if (duree > 0) infos.add(Vues.duree(duree));
            if (taille > 0) infos.add(Vues.taille(taille));
            metaVue.setText(TextUtils.join(" · ", infos));

            auteurVue.setText(auteurAffiche(e.msg) + " · " + Vues.jour(e.msg.ts));

            Bitmap bmp = estVisuel(e.msg) ? session.vignetteOuCharger(e.msg) : null;
            appliquerApercu(bmp, e);
        }

        private void appliquerApercu(Bitmap bmp, Entree e) {
            boolean video = ONGLET_VIDEOS.equals(e.cat) || "video".equals(e.msg.type);
            if (bmp != null) {
                vignette.setImageBitmap(bmp);
                vignette.setVisibility(View.VISIBLE);
                icone.setVisibility(View.GONE);
                badgeLecture.setVisibility(video ? View.VISIBLE : View.GONE);
                return;
            }
            vignette.setImageDrawable(null);
            vignette.setVisibility(View.GONE);
            badgeLecture.setVisibility(View.GONE);

            boolean audioOuVideo = video || ONGLET_AUDIO.equals(e.cat) || "audio".equals(e.msg.type);
            int cibleDp = audioOuVideo ? 32 : 24;
            int taille = Jetons.dp(session.c, cibleDp);
            ViewGroup.LayoutParams lp = icone.getLayoutParams();
            if (lp.width != taille || lp.height != taille) {
                lp.width = taille;
                lp.height = taille;
                icone.setLayoutParams(lp);
            }
            if (audioOuVideo) {
                icone.setImageResource(R.drawable.ic_lecture);
                icone.setImageTintList(null);
            } else if (ONGLET_IMAGES.equals(e.cat)) {
                icone.setImageResource(R.drawable.ic_galerie);
                icone.setImageTintList(ColorStateList.valueOf(Jetons.ENCRE2));
            } else {
                icone.setImageResource(R.drawable.ic_document);
                icone.setImageTintList(ColorStateList.valueOf(Jetons.VERT));
            }
            icone.setVisibility(View.VISIBLE);
        }

        @Override
        public void quandVignettePrete(String id, Bitmap b) {
            if (msgCourant == null || !id.equals(idCourant)) return;
            String cat = categorie(msgCourant);
            appliquerApercu(b, new Entree(msgCourant, cat != null ? cat : ONGLET_TOUT));
        }
    }
}
