package pc.faucon.mobile;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Insets;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Feuille d'équipage et suivi local des messages non lus par agent.
 * Regroupe les membres par rôle (Moi, Poste techlead, Agents, Sessions), affiche leur état en direct,
 * leurs sujets récents et permet de filtrer ou d'écrire directement.
 */
final class Equipage {
    interface Actions {
        void filtrer(String filtreId, String sujet);
        void ecrire(Agents.EtatAgent agent);
    }

    private static final String PREFS = "faucon_equipage";
    private static final String CLE_INIT = "vu_init";
    private static final String PREFIXE_VU = "vu_";
    private static final int SUJETS_VISIBLES = 5;
    private static final int SUJETS_MAX = 30;
    private static final long DUREE_ANIM = 200L;

    private final SharedPreferences prefs;
    private Dialog dialogue;

    Equipage(Context c) {
        this.prefs = c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Au premier lancement, cale chaque agent présent sur son dernier message pour éviter un arriéré factice. */
    void synchroniser(List<Agents.Msg> tous) {
        if (tous == null || tous.isEmpty() || aTimestampMemorise()) return;
        Map<String, Long> maxParAgent = new HashMap<>();
        for (Agents.Msg m : tous) {
            if (m == null || m.technique || m.auteur == null || m.auteur.isEmpty()) continue;
            Long prev = maxParAgent.get(m.auteur);
            if (prev == null || m.ts > prev) maxParAgent.put(m.auteur, m.ts);
        }
        if (maxParAgent.isEmpty()) return;
        SharedPreferences.Editor ed = prefs.edit();
        ed.putBoolean(CLE_INIT, true);
        for (Map.Entry<String, Long> e : maxParAgent.entrySet()) {
            ed.putLong(PREFIXE_VU + e.getKey(), e.getValue());
        }
        ed.apply();
    }

    long dernierVu(String agentId) {
        return agentId == null || agentId.isEmpty() ? 0L : prefs.getLong(PREFIXE_VU + agentId, 0L);
    }

    int nonLus(String agentId, List<Agents.Msg> tous) {
        if (agentId == null || agentId.isEmpty() || tous == null || tous.isEmpty()) return 0;
        long vu = dernierVu(agentId);
        int n = 0;
        for (Agents.Msg m : tous) {
            if (m != null && !m.technique && agentId.equals(m.auteur) && m.ts > vu) n++;
        }
        return n;
    }

    int totalNonLus(List<Agents.Msg> tous) {
        if (tous == null || tous.isEmpty()) return 0;
        Map<String, Long> vus = new HashMap<>();
        int n = 0;
        for (Agents.Msg m : tous) {
            if (m == null || m.technique || m.humain()) continue;
            Long vu = vus.get(m.auteur);
            if (vu == null) {
                vu = dernierVu(m.auteur);
                vus.put(m.auteur, vu);
            }
            if (m.ts > vu) n++;
        }
        return n;
    }

    void marquerVu(String filtreId, List<Agents.Msg> tous) {
        if (tous == null || tous.isEmpty()) return;
        String f = (filtreId == null || filtreId.isEmpty()) ? "tout" : filtreId;
        boolean tout = "tout".equals(f);
        Map<String, Long> maxParAgent = new HashMap<>();
        for (Agents.Msg m : tous) {
            if (m == null || m.technique || m.auteur == null || m.auteur.isEmpty()) continue;
            boolean concerne = tout || f.equals(m.auteur)
                    || (!m.humain() && Agents.passeFiltre(m, f, null));
            if (!concerne) continue;
            Long prev = maxParAgent.get(m.auteur);
            if (prev == null || m.ts > prev) maxParAgent.put(m.auteur, m.ts);
        }
        if (maxParAgent.isEmpty()) return;
        SharedPreferences.Editor ed = prefs.edit();
        ed.putBoolean(CLE_INIT, true);
        boolean modifie = false;
        for (Map.Entry<String, Long> e : maxParAgent.entrySet()) {
            long courant = dernierVu(e.getKey());
            if (e.getValue() > courant) {
                ed.putLong(PREFIXE_VU + e.getKey(), e.getValue());
                modifie = true;
            }
        }
        if (modifie) ed.apply();
    }

    void vider() {
        prefs.edit().clear().apply();
        if (dialogue != null && dialogue.isShowing()) dialogue.dismiss();
    }

    private boolean aTimestampMemorise() {
        if (prefs.getBoolean(CLE_INIT, false)) return true;
        for (String k : prefs.getAll().keySet()) {
            if (k.startsWith(PREFIXE_VU) && prefs.getLong(k, 0L) > 0L) return true;
        }
        return false;
    }

    boolean ouvert() {
        return dialogue != null && dialogue.isShowing();
    }

    /** Ouvre la feuille d'équipage avec entrée douce de 200 ms respectant Vues.mouvement(). */
    void afficher(Activity a, List<Agents.Msg> tous, String filtreActif, String sujetActif, Actions actions) {
        if (a == null || a.isFinishing() || a.isDestroyed()) return;
        if (dialogue != null && dialogue.isShowing()) dialogue.dismiss();

        long maintenant = System.currentTimeMillis();
        List<Agents.EtatAgent> etats = Agents.etatAgents(tous, maintenant);

        Dialog d = new Dialog(a, android.R.style.Theme_DeviceDefault_Light_NoActionBar);
        dialogue = d;
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0x00000000));
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }

        FrameLayout fond = new FrameLayout(a);
        fond.setBackgroundColor(0x5517191c);
        fond.setOnClickListener(v -> d.dismiss());

        LinearLayout feuille = new LinearLayout(a);
        feuille.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable fondFeuille = new GradientDrawable();
        fondFeuille.setColor(Jetons.PAGE);
        float r = dp(a, 16);
        fondFeuille.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        feuille.setBackground(fondFeuille);
        feuille.setClickable(true);

        if (Build.VERSION.SDK_INT >= 35) {
            fond.setOnApplyWindowInsetsListener((v, ins) -> {
                Insets b = ins.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                fond.setPadding(b.left, b.top + dp(a, 24), b.right, 0);
                feuille.setPadding(0, 0, 0, b.bottom);
                return WindowInsets.CONSUMED;
            });
        } else {
            fond.setPadding(0, dp(a, 24), 0, 0);
        }

        // en-tête de la feuille
        LinearLayout tete = new LinearLayout(a);
        tete.setOrientation(LinearLayout.HORIZONTAL);
        tete.setGravity(Gravity.CENTER_VERTICAL);
        tete.setPadding(dp(a, 16), dp(a, 12), dp(a, 8), dp(a, 10));
        LinearLayout teteTextes = new LinearLayout(a);
        teteTextes.setOrientation(LinearLayout.VERTICAL);
        TextView titre = Vues.titre(a, 18, Jetons.ENCRE);
        titre.setText("Équipage");
        teteTextes.addView(titre);
        int nonLusTotal = totalNonLus(tous);
        TextView sousTitre = Vues.texte(a, 12, nonLusTotal > 0 ? Jetons.VERT : Jetons.DISCRET);
        sousTitre.setText(etats.size() + " membres"
                + (nonLusTotal > 0 ? " · " + nonLusTotal + (nonLusTotal > 1 ? " non lus" : " non lu") : ""));
        teteTextes.addView(sousTitre);
        tete.addView(teteTextes, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        View fermer = Vues.icone(a, R.drawable.ic_fermer, "Fermer l'équipage", Jetons.ENCRE2);
        fermer.setOnClickListener(v -> d.dismiss());
        tete.addView(fermer, new LinearLayout.LayoutParams(dp(a, 48), dp(a, 48)));
        feuille.addView(tete);

        View filet = new View(a);
        filet.setBackgroundColor(Jetons.FILET);
        feuille.addView(filet, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(a, 1))));

        // corps défilant borné pour laisser voir l'en-tête et le fil derrière
        ScrollView defile = new ScrollView(a) {
            @Override
            protected void onMeasure(int wSpec, int hSpec) {
                int maxH = Math.round(a.getResources().getDisplayMetrics().heightPixels * 0.76f);
                int mode = MeasureSpec.getMode(hSpec);
                int size = MeasureSpec.getSize(hSpec);
                if (mode == MeasureSpec.UNSPECIFIED || size > maxH) {
                    hSpec = MeasureSpec.makeMeasureSpec(maxH, MeasureSpec.AT_MOST);
                }
                super.onMeasure(wSpec, hSpec);
            }
        };
        LinearLayout corps = new LinearLayout(a);
        corps.setOrientation(LinearLayout.VERTICAL);
        corps.setPadding(dp(a, 16), dp(a, 8), dp(a, 16), dp(a, 20));

        List<Agents.EtatAgent> moi = new ArrayList<>();
        List<Agents.EtatAgent> poste = new ArrayList<>();
        List<Agents.EtatAgent> agents = new ArrayList<>();
        List<Agents.EtatAgent> sessions = new ArrayList<>();
        for (Agents.EtatAgent e : etats) {
            if ("humain".equals(e.famille)) moi.add(e);
            else if ("techlead".equals(e.famille) || "garde".equals(e.famille) || "releve".equals(e.id)) poste.add(e);
            else if ("agy".equals(e.famille)) agents.add(e);
            else if ("session".equals(e.famille) || "prime".equals(e.famille)) sessions.add(e);
            else agents.add(e);
        }

        ajouterSection(a, corps, "Moi", moi, tous, maintenant, filtreActif, sujetActif, d, actions);
        ajouterSection(a, corps, "Poste techlead", poste, tous, maintenant, filtreActif, sujetActif, d, actions);
        ajouterSection(a, corps, "Agents", agents, tous, maintenant, filtreActif, sujetActif, d, actions);
        ajouterSection(a, corps, "Sessions", sessions, tous, maintenant, filtreActif, sujetActif, d, actions);

        defile.addView(corps);
        feuille.addView(defile, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams lpf = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        fond.addView(feuille, lpf);

        d.setContentView(fond);
        d.setOnDismissListener(di -> {
            if (dialogue == d) dialogue = null;
        });
        d.show();

        if (Vues.mouvement()) {
            fond.setAlpha(0f);
            fond.animate().alpha(1f).setDuration(DUREE_ANIM).setInterpolator(new DecelerateInterpolator()).start();
            feuille.setAlpha(0f);
            feuille.setTranslationY(dp(a, 32));
            feuille.animate().alpha(1f).translationY(0f).setDuration(DUREE_ANIM)
                    .setInterpolator(new DecelerateInterpolator()).start();
        }
    }

    private void ajouterSection(Activity a, LinearLayout corps, String titreSection, List<Agents.EtatAgent> groupe,
                                List<Agents.Msg> tous, long maintenant, String filtreActif, String sujetActif,
                                Dialog d, Actions actions) {
        if (groupe.isEmpty()) return;
        TextView titre = Vues.titre(a, 12, Jetons.DISCRET);
        titre.setText(titreSection);
        titre.setPadding(dp(a, 2), dp(a, 10), 0, dp(a, 6));
        corps.addView(titre);
        for (Agents.EtatAgent e : groupe) {
            corps.addView(carteAgent(a, e, tous, maintenant, filtreActif, sujetActif, d, actions));
        }
    }

    private View carteAgent(Activity a, Agents.EtatAgent e, List<Agents.Msg> tous, long maintenant,
                            String filtreActif, String sujetActif, Dialog d, Actions actions) {
        boolean actif = e.actif();
        boolean selectionne = e.id.equals(filtreActif) && (sujetActif == null || sujetActif.isEmpty());
        int nbNonLus = "humain".equals(e.famille) ? 0 : nonLus(e.id, tous);

        LinearLayout carte = new LinearLayout(a);
        carte.setOrientation(LinearLayout.VERTICAL);
        carte.setBackground(Vues.touchable(a, selectionne ? Jetons.VERT_DOUX : Jetons.SURFACE, 12,
                selectionne ? Jetons.VERT : Jetons.FILET));
        carte.setPadding(dp(a, 12), dp(a, 10), dp(a, 12), dp(a, 10));
        LinearLayout.LayoutParams lpc = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lpc.bottomMargin = dp(a, 8);
        carte.setLayoutParams(lpc);
        carte.setOnClickListener(v -> {
            d.dismiss();
            if (actions != null) actions.filtrer(e.id, null);
        });

        // ligne haute : avatar, nom + état + compteurs, heure + bouton Écrire
        LinearLayout haut = new LinearLayout(a);
        haut.setOrientation(LinearLayout.HORIZONTAL);
        haut.setGravity(Gravity.CENTER_VERTICAL);

        haut.addView(avatarAgent(a, e, actif));

        LinearLayout infos = new LinearLayout(a);
        infos.setOrientation(LinearLayout.VERTICAL);
        LinearLayout ligneNom = new LinearLayout(a);
        ligneNom.setOrientation(LinearLayout.HORIZONTAL);
        ligneNom.setGravity(Gravity.CENTER_VERTICAL);

        TextView nom = Vues.titre(a, 15, Jetons.ENCRE);
        nom.setText(e.nom);
        nom.setMaxLines(1);
        nom.setEllipsize(TextUtils.TruncateAt.END);
        ligneNom.addView(nom, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView total = Vues.texte(a, 12, Jetons.DISCRET);
        total.setText(" · " + e.nb);
        ligneNom.addView(total);

        if (nbNonLus > 0) {
            TextView badge = Vues.titre(a, 11, Jetons.PAGE);
            badge.setText(nbNonLus > 99 ? "99+" : String.valueOf(nbNonLus));
            badge.setGravity(Gravity.CENTER);
            badge.setBackground(Vues.forme(a, Jetons.VERT, 10, 0));
            badge.setPadding(dp(a, 6), dp(a, 1), dp(a, 6), dp(a, 1));
            LinearLayout.LayoutParams lpb = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lpb.setMarginStart(dp(a, 8));
            ligneNom.addView(badge, lpb);
        }
        infos.addView(ligneNom);

        TextView etat = Vues.texte(a, 12, actif ? Jetons.VERT : Jetons.DISCRET);
        etat.setText(Agents.libelleEtat(e, maintenant));
        etat.setMaxLines(1);
        etat.setEllipsize(TextUtils.TruncateAt.END);
        infos.addView(etat);

        LinearLayout.LayoutParams lpi = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lpi.setMarginEnd(dp(a, 8));
        haut.addView(infos, lpi);

        if (e.dernier > 0L) {
            TextView heure = Vues.texte(a, 12, Jetons.DISCRET);
            heure.setText(Vues.heure(e.dernier));
            LinearLayout.LayoutParams lph = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lph.setMarginEnd(dp(a, 8));
            haut.addView(heure, lph);
        }

        Button ecrire = new Button(a);
        ecrire.setText("Écrire");
        ecrire.setAllCaps(false);
        ecrire.setTypeface(Vues.MOYEN);
        ecrire.setTextSize(13f);
        ecrire.setTextColor(Jetons.VERT);
        ecrire.setStateListAnimator(null);
        ecrire.setMinWidth(0);
        ecrire.setMinimumWidth(0);
        ecrire.setMinHeight(dp(a, 36));
        ecrire.setMinimumHeight(dp(a, 36));
        ecrire.setPadding(dp(a, 12), 0, dp(a, 12), 0);
        ecrire.setBackground(Vues.touchable(a, Jetons.PAGE, 18, Jetons.VERT));
        ecrire.setContentDescription("Écrire à " + e.nom);
        ecrire.setOnClickListener(v -> {
            d.dismiss();
            if (actions != null) actions.ecrire(e);
        });
        haut.addView(ecrire);

        carte.addView(haut);

        // résumé du dernier message
        TextView resume = Vues.texte(a, 13, e.dernierMsg != null ? Jetons.ENCRE2 : Jetons.DISCRET);
        resume.setText(e.dernierMsg != null
                ? Agents.extrait(Agents.resume(e.dernierMsg), 120)
                : e.dernier > 0L
                ? "Dernier message le " + new java.text.SimpleDateFormat("dd/MM 'à' HH:mm", java.util.Locale.FRANCE)
                        .format(new java.util.Date(e.dernier)) + ", avant le fil chargé"
                : "Aucun message dans le fil chargé");
        resume.setMaxLines(2);
        resume.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams lpr = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lpr.topMargin = dp(a, 6);
        carte.addView(resume, lpr);

        // sujets récents (5 visibles par défaut, dépliables jusqu'à 30)
        if (!e.sujets.isEmpty()) {
            ajouterSujets(a, carte, e, filtreActif, sujetActif, d, actions);
        }

        return carte;
    }

    private View avatarAgent(Activity a, Agents.EtatAgent e, boolean actif) {
        int taille = dp(a, 32);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(taille, taille);
        lp.setMarginEnd(dp(a, 10));
        if ("humain".equals(e.famille)) {
            TextView pastille = pastilleKevin(a, taille);
            pastille.setLayoutParams(lp);
            return pastille;
        }
        ImageView icone = new ImageView(a);
        icone.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        Drawable drawable = a.getDrawable(Fil.dessin(e.bot(), actif));
        icone.setImageDrawable(drawable);
        if (actif && drawable instanceof Animatable && Vues.mouvement()) ((Animatable) drawable).start();
        icone.setLayoutParams(lp);
        return icone;
    }

    static TextView pastilleKevin(Context c, int taillePx) {
        TextView t = Vues.titre(c, 14, Jetons.VERT);
        t.setText("K");
        t.setGravity(Gravity.CENTER);
        t.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(Jetons.VERT_DOUX);
        g.setStroke(Math.max(1, Jetons.dp(c, 1)), Jetons.VERT);
        t.setBackground(g);
        t.setLayoutParams(new ViewGroup.LayoutParams(taillePx, taillePx));
        return t;
    }

    private void ajouterSujets(Activity a, LinearLayout carte, Agents.EtatAgent e, String filtreActif,
                               String sujetActif, Dialog d, Actions actions) {
        int total = Math.min(e.sujets.size(), SUJETS_MAX);
        RangSouple puces = new RangSouple(a, dp(a, 6), dp(a, 6));
        LinearLayout.LayoutParams lpp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lpp.topMargin = dp(a, 8);
        carte.addView(puces, lpp);

        List<View> caches = new ArrayList<>();
        for (int i = 0; i < total; i++) {
            Agents.SujetAgent s = e.sujets.get(i);
            boolean actifIci = e.id.equals(filtreActif) && s.nom.equals(sujetActif);
            TextView puce = Vues.texte(a, 12, actifIci ? Jetons.VERT : Jetons.ENCRE2);
            if (actifIci) puce.setTypeface(Vues.MOYEN);
            puce.setText(s.nb > 1 ? s.nom + " · " + s.nb : s.nom);
            puce.setPadding(dp(a, 10), dp(a, 6), dp(a, 10), dp(a, 6));
            puce.setBackground(Vues.touchable(a, actifIci ? Jetons.VERT_DOUX : Jetons.PAGE, 14,
                    actifIci ? Jetons.VERT : Jetons.FILET));
            puce.setOnClickListener(v -> {
                d.dismiss();
                if (actions != null) actions.filtrer(e.id, s.nom);
            });
            if (i >= SUJETS_VISIBLES) {
                puce.setVisibility(View.GONE);
                caches.add(puce);
            }
            puces.addView(puce);
        }

        if (!caches.isEmpty()) {
            String libellePlus = caches.size() + (caches.size() > 1 ? " autres sujets" : " autre sujet");
            TextView bascule = Vues.titre(a, 12, Jetons.VERT);
            bascule.setText(libellePlus);
            bascule.setPadding(dp(a, 2), dp(a, 8), dp(a, 8), dp(a, 2));
            final boolean[] deplie = {false};
            bascule.setOnClickListener(v -> {
                deplie[0] = !deplie[0];
                for (View c : caches) c.setVisibility(deplie[0] ? View.VISIBLE : View.GONE);
                bascule.setText(deplie[0] ? "Moins de sujets" : libellePlus);
            });
            carte.addView(bascule);
        }
    }

    private static int dp(Context c, float v) {
        return Jetons.dp(c, v);
    }

    /** Conteneur souple à retour à la ligne pour les puces de sujets. */
    private static final class RangSouple extends ViewGroup {
        private final int espaceH, espaceV;

        RangSouple(Context c, int espaceH, int espaceV) {
            super(c);
            this.espaceH = espaceH;
            this.espaceV = espaceV;
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int maxW = MeasureSpec.getMode(wSpec) == MeasureSpec.UNSPECIFIED
                    ? Integer.MAX_VALUE : MeasureSpec.getSize(wSpec);
            int padG = getPaddingLeft(), padD = getPaddingRight();
            int padH = getPaddingTop(), padB = getPaddingBottom();
            int dispo = Math.max(0, maxW - padG - padD);
            int x = 0, y = padH, ligneH = 0, maxLigneW = 0;

            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                if (v.getVisibility() == GONE) continue;
                measureChild(v, wSpec, hSpec);
                int cw = v.getMeasuredWidth(), ch = v.getMeasuredHeight();
                if (x > 0 && x + cw > dispo) {
                    maxLigneW = Math.max(maxLigneW, x - espaceH);
                    x = 0;
                    y += ligneH + espaceV;
                    ligneH = 0;
                }
                x += cw + espaceH;
                ligneH = Math.max(ligneH, ch);
            }
            if (x > 0) maxLigneW = Math.max(maxLigneW, x - espaceH);
            int totalH = y + ligneH + padB;
            int totalW = MeasureSpec.getMode(wSpec) == MeasureSpec.EXACTLY
                    ? MeasureSpec.getSize(wSpec)
                    : Math.min(maxW, maxLigneW + padG + padD);
            setMeasuredDimension(resolveSize(totalW, wSpec), resolveSize(totalH, hSpec));
        }

        @Override
        protected void onLayout(boolean changed, int g, int h, int d, int b) {
            int dispo = Math.max(0, (d - g) - getPaddingLeft() - getPaddingRight());
            int x = getPaddingLeft(), y = getPaddingTop(), ligneH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                if (v.getVisibility() == GONE) continue;
                int cw = v.getMeasuredWidth(), ch = v.getMeasuredHeight();
                if (x > getPaddingLeft() && (x - getPaddingLeft()) + cw > dispo) {
                    x = getPaddingLeft();
                    y += ligneH + espaceV;
                    ligneH = 0;
                }
                v.layout(x, y, x + cw, y + ch);
                x += cw + espaceH;
                ligneH = Math.max(ligneH, ch);
            }
        }
    }
}
