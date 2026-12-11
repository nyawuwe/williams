package pc.faucon.mobile;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.OvalShape;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.TypefaceSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static pc.faucon.mobile.PcTexte.GO;
import static pc.faucon.mobile.PcTexte.NB;
import static pc.faucon.mobile.PcTexte.duree;
import static pc.faucon.mobile.PcTexte.go;
import static pc.faucon.mobile.PcTexte.goMo;
import static pc.faucon.mobile.PcTexte.heure;
import static pc.faucon.mobile.PcTexte.jourCourt;
import static pc.faucon.mobile.PcTexte.jourLong;
import static pc.faucon.mobile.PcTexte.minuit;
import static pc.faucon.mobile.PcTexte.nombre;
import static pc.faucon.mobile.PcTexte.ok;
import static pc.faucon.mobile.PcTexte.pct;
import static pc.faucon.mobile.PcTexte.propre;
import static pc.faucon.mobile.PcTexte.taille;

/**
 * Écrans natifs de l'état du PC, dans l'ordre du relevé HTML (compagnon/releve.py, dont ils reprennent les mots) :
 * Maintenant, Ce qui consomme, Onglets d'Edge, Conseils, La journée, La semaine, Matériel, Disques, puis les sources sans réponse.
 * Toute clé peut manquer, être nulle ou d'un autre type : chaque lecture passe par opt*, et une partie sans
 * données ne s'affiche pas. Un niveau « attention » ou « critique » se voit (point ou barre de couleur) et se lit
 * (un mot) ; la couleur ATTENTION ne sert jamais à un texte.
 */
final class VuePc {
    private static final int MP = ViewGroup.LayoutParams.MATCH_PARENT, WC = ViewGroup.LayoutParams.WRAP_CONTENT;

    /** En liaison directe : ce que demandent les boutons. Sans liaison (photo par WhatsApp), aucun bouton. */
    interface Actions {
        /** quoi : « detail », « stop » ou « restart » */
        void groupe(JSONObject g, String quoi);

        /** action brute d'une piste de Faucon (kind, key, cmd, libelle) */
        void piste(JSONObject action);

        /** action : « focus », « discard » ou « close » */
        void onglet(JSONObject t, String action);

        void ongletsInactifs();
    }

    private final Context c;
    private final JSONObject precedent;
    private final boolean animer;
    private final Actions actions;
    private final Typeface normal = Typeface.create("sans-serif", Typeface.NORMAL);
    private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    private VuePc(Context c, JSONObject precedent, boolean animer, Actions actions) {
        this.c = c;
        this.precedent = precedent;
        this.animer = animer;
        this.actions = actions;
    }

    /**
     * @param pc      objet « pc » du document faucon-donnees-*.json (sortie de releve.nettoyer())
     * @param genere  secondes depuis 1970 : heure de la photo du PC
     * @return une colonne verticale (LinearLayout), que l'appelant place dans un ScrollView ; elle porte ses
     *         propres marges (16 dp sur les côtés)
     */
    static View construire(Context c, JSONObject pc, long genere) {
        return construire(c, pc, genere, null, true);
    }

    /** Variante avec relevé précédent (pour animer depuis les anciennes valeurs) et activation des animations. */
    static View construire(Context c, JSONObject pc, long genere, JSONObject precedent, boolean animer) {
        return construire(c, pc, genere, precedent, animer, null);
    }

    /** Liaison directe : mêmes écrans, avec les boutons d'action (actions non nul). */
    static View construire(Context c, JSONObject pc, long genere, JSONObject precedent, boolean animer, Actions actions) {
        return new VuePc(c, precedent, animer, actions).colonne(pc != null ? pc : new JSONObject(), genere);
    }

    /** Panneau des statistiques : la journée ({stats: {jour}}, StatutPc.jour) ; null sans mesure. */
    static View journee(Context c, JSONObject p, double ts, boolean animer) {
        return new VuePc(c, null, animer, null).journee(p, ts);
    }

    /** Panneau des statistiques : les 7 derniers jours ({stats: {j7: {resume}, bilan}}) ; null sans mesure. */
    static View semaine(Context c, JSONObject p, boolean animer) {
        return new VuePc(c, null, animer, null).semaine(p);
    }

    /** Panneau des statistiques : une période de 1 h à 30 jours (StatutPc.periode) ; null sans mesure. */
    static View periode(Context c, JSONObject per, String titre, String sous, boolean animer) {
        return new VuePc(c, null, animer, null).periode(per, titre, sous);
    }

    /** Ce que le téléphone peut faire à distance ; le reste (ouvrir un dossier, une fenêtre) se fait sur le PC. */
    static boolean aDistance(JSONObject a) {
        String k = a.optString("kind", "");
        switch (k) {
            case "details":
            case "stop":
            case "restart":
                return !a.optString("key", "").isEmpty();
            case "empty_temp":
            case "empty_bin":
            case "rescan":
                return true;
            case "run":
                return "wsl_shutdown".equals(a.optString("cmd", ""));
            default:
                return false;
        }
    }

    private Button bouton(String libelle, String description, Runnable geste) {
        Button b = Vues.lien(c, libelle);
        b.setContentDescription(description);
        b.setOnClickListener(v -> {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            geste.run();
        });
        return b;
    }

    private View boutons(List<Button> liste) {
        LinearLayout r = rang();
        r.setGravity(Gravity.CENTER_VERTICAL);
        for (Button b : liste) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WC, WC);
            lp.setMarginEnd(dp(4));
            r.addView(b, lp);
        }
        return r;
    }

    /** Les actions d'une piste : boutons pour ce qui se fait à distance, mention « Sur le PC » pour le reste. */
    private void actionsPiste(LinearLayout l, JSONObject k) {
        if (actions == null) {
            List<String> libelles = textes(liste(k, "actions"));
            if (!libelles.isEmpty()) ajouter(l, note("Sur le PC : " + String.join(", ", libelles)), 8);
            return;
        }
        List<Button> bs = new ArrayList<>();
        List<String> ailleurs = new ArrayList<>();
        for (JSONObject a : objets(liste(k, "actions_direct"))) {
            String libelle = txt(a, "libelle");
            if (libelle.isEmpty()) continue;
            if (aDistance(a)) bs.add(bouton(libelle, libelle, () -> actions.piste(a)));
            else ailleurs.add(libelle);
        }
        if (!bs.isEmpty()) ajouter(l, boutons(bs), 4);
        if (!ailleurs.isEmpty()) ajouter(l, note("Sur le PC seulement : " + String.join(", ", ailleurs)), 4);
    }

    private View colonne(JSONObject p, long genere) {
        double releve = num(p, "releve");
        double ts = releve > 0 ? releve : genere > 0 ? genere : Double.NaN;
        LinearLayout col = pile();
        col.setPadding(dp(16), dp(16), dp(16), dp(32));
        View[] parties = {maintenant(p, ts), consomme(p), edge(p, ts), conseils(p), journee(p, ts), semaine(p), materiel(p),
                disques(p), indisponibles(p)};
        for (View v : parties) {
            if (v == null) continue;
            if (col.getChildCount() > 0) col.addView(filet(24, 24));
            col.addView(v, new LinearLayout.LayoutParams(MP, WC));
        }
        if (col.getChildCount() == 0) col.addView(aide("Ce relevé du PC ne contient aucune donnée lisible."));
        return col;
    }

    // ------------------------------------------------------------------ lectures sûres du JSON

    private static JSONObject obj(JSONObject o, String k) {
        JSONObject v = o.optJSONObject(k);
        return v != null ? v : new JSONObject();
    }

    private static JSONObject obj(JSONArray a, int i) {
        JSONObject v = a.optJSONObject(i);
        return v != null ? v : new JSONObject();
    }

    private static JSONArray liste(JSONObject o, String k) {
        JSONArray v = o.optJSONArray(k);
        return v != null ? v : new JSONArray();
    }

    /** Un nombre, ou NaN : ni texte, ni booléen, ni null ne passent pour un nombre. */
    private static double num(Object v) {
        double d = v instanceof Number ? ((Number) v).doubleValue() : Double.NaN;
        return ok(d) ? d : Double.NaN;
    }

    private static double num(JSONObject o, String k) {
        return num(o.opt(k));
    }

    /** Un texte, ou "" : optString rendrait « null » pour une valeur nulle et le JSON d'un objet. */
    private static String txt(JSONObject o, String k) {
        Object v = o.opt(k);
        return v instanceof String ? propre((String) v) : "";
    }

    private static boolean vrai(JSONObject o, String k) {
        return Boolean.TRUE.equals(o.opt(k));
    }

    private static List<JSONObject> objets(JSONArray a) {
        List<JSONObject> l = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null) l.add(o);
        }
        return l;
    }

    private static List<String> textes(JSONArray a) {
        List<String> l = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            Object v = a.opt(i);
            String s = v instanceof String ? propre((String) v) : "";
            if (!s.isEmpty()) l.add(s);
        }
        return l;
    }

    // ------------------------------------------------------------------ mots

    private static String joindre(String sep, String... morceaux) {
        StringBuilder b = new StringBuilder();
        for (String m : morceaux) {
            if (m.isEmpty()) continue;
            if (b.length() > 0) b.append(sep);
            b.append(m);
        }
        return b.toString();
    }

    private static String aHeure(double ts) {
        return ok(ts) ? " à " + heure(ts) : "";
    }

    private static String pluriel(double n, String mot) {
        return nombre(n) + " " + mot + (n > 1 ? "s" : "");
    }

    private static String motNiveau(String n) {
        switch (n) {
            case "critique": return "Critique";
            case "attention": return "Attention";
            case "ok": return "Bien";
            default: return "Conseil";
        }
    }

    private static String niveauRam(double v) {
        return v >= 90 ? "critique" : v >= 85 ? "attention" : "";
    }

    private static int couleur(String niveau) {
        switch (niveau) {
            case "critique": case "attention": case "ok": return Jetons.niveau(niveau);
            default: return Jetons.DISCRET;
        }
    }

    private static String motPages(double pages, double charge) {
        if (!ok(pages)) return "";
        return pages < 800 ? "calme" : pages < 4000 ? "modéré"
                : charge >= 85 ? "élevé, la RAM déborde sur le disque" : "élevé, lecture de fichiers";
    }

    private static String etatDisque(String cle) {
        switch (cle) {
            case "healthy": case "sain": return "sain";
            case "warning": return "avertissement";
            case "unhealthy": return "défaillant";
            case "unknown": return "état inconnu";
            default: return null;
        }
    }

    private static String fichierSysteme(String nom) {
        switch (nom) {
            case "pagefile.sys": return "Fichier d'échange";
            case "hiberfil.sys": return "Fichier d'hibernation";
            case "swapfile.sys": return "Fichier d'échange des applis";
            default: return null;
        }
    }

    // ------------------------------------------------------------------ briques de mise en page

    private int dp(float v) {
        return Jetons.dp(c, v);
    }

    private LinearLayout pile() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout rang() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        return l;
    }

    private void ajouter(LinearLayout parent, View v, int hautDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MP, WC);
        lp.topMargin = dp(hautDp);
        parent.addView(v, lp);
    }

    private TextView texte(CharSequence s, float sp, int teinte, boolean gras) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(teinte);
        t.setTypeface(gras ? medium : normal);
        return t;
    }

    private TextView aide(String s) {
        return texte(s, 15, Jetons.ENCRE2, false);
    }

    private TextView note(String s) {
        return texte(s, 13, Jetons.DISCRET, false);
    }

    private TextView chiffres(TextView t) {
        t.setFontFeatureSettings("tnum");
        return t;
    }

    private TextView aDroite(TextView t) {
        t.setGravity(Gravity.END);
        return chiffres(t);
    }

    private View filet(int hautDp, int basDp) {
        View v = new View(c);
        v.setBackgroundColor(Jetons.FILET);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MP, Math.max(1, dp(1)));
        lp.topMargin = dp(hautDp);
        lp.bottomMargin = dp(basDp);
        v.setLayoutParams(lp);
        return v;
    }

    private View point(int teinte) {
        ShapeDrawable d = new ShapeDrawable(new OvalShape());
        d.getPaint().setColor(teinte);
        View v = new View(c);
        v.setBackground(d);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(8), dp(8));
        lp.setMarginEnd(dp(8));
        lp.gravity = Gravity.CENTER_VERTICAL;
        v.setLayoutParams(lp);
        return v;
    }

    /** Point de couleur et mot : le niveau se voit et se lit. Le mot n'est en couleur que pour « critique ». */
    private View niveau(String niveau, String mot) {
        LinearLayout r = rang();
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.addView(point(couleur(niveau)));
        r.addView(texte(mot, 13, "critique".equals(niveau) ? Jetons.CRITIQUE : Jetons.ENCRE2, false));
        return r;
    }

    private LinearLayout section(String titre, String meta) {
        LinearLayout s = pile();
        s.addView(texte(titre, 17, Jetons.ENCRE, true));
        if (!meta.isEmpty()) ajouter(s, note(meta), 4);
        return s;
    }

    /** Sous-titre puis rangées ; rien si la liste est vide. */
    private void bloc(LinearLayout s, String titre, List<View> rangs) {
        if (rangs.isEmpty()) return;
        ajouter(s, texte(titre, 15, Jetons.ENCRE, true), 24);
        LinearLayout b = pile();
        for (View v : rangs) b.addView(v);
        ajouter(s, b, 8);
    }

    /** Case de chiffre : étiquette, valeur en grand, précision, niveau éventuel (point et mot). */
    private View chiffre(String etiquette, String valeur, String sous, String niveau) {
        LinearLayout k = pile();
        k.addView(filet(0, 12));
        k.addView(texte(etiquette, 13, Jetons.ENCRE2, false));
        ajouter(k, chiffres(texte(valeur, 22, Jetons.ENCRE, true)), 4);
        if (!sous.isEmpty()) ajouter(k, note(sous), 4);
        if (!niveau.isEmpty()) ajouter(k, niveau(niveau, motNiveau(niveau)), 4);
        k.setPadding(0, 0, 0, dp(12));
        return k;
    }

    /** Deux colonnes égales ; les cases d'une même rangée prennent la même hauteur. */
    private View grille(List<View> cases) {
        LinearLayout g = pile();
        for (int i = 0; i < cases.size(); i += 2) {
            LinearLayout r = rang();
            r.addView(cases.get(i), new LinearLayout.LayoutParams(0, MP, 1f));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, MP, 1f);
            lp.setMarginStart(dp(16));
            r.addView(i + 1 < cases.size() ? cases.get(i + 1) : new View(c), lp);
            g.addView(r);
        }
        return g;
    }

    /** Rangée « étiquette : valeur », chaque côté sur la moitié de la largeur ; null si la valeur manque. */
    private View ligne(String etiquette, String sousEtiquette, String valeur, String sousValeur) {
        if (valeur.isEmpty()) return null;
        LinearLayout l = pile();
        l.addView(filet(0, 8));
        LinearLayout r = rang();
        LinearLayout g = pile();
        g.addView(texte(etiquette, 15, Jetons.ENCRE2, false));
        if (!sousEtiquette.isEmpty()) g.addView(note(sousEtiquette));
        LinearLayout d = pile();
        d.addView(aDroite(texte(valeur, 15, Jetons.ENCRE, true)));
        if (!sousValeur.isEmpty()) d.addView(aDroite(note(sousValeur)));
        r.addView(g, new LinearLayout.LayoutParams(0, WC, 1f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, WC, 1f);
        lp.setMarginStart(dp(16));
        r.addView(d, lp);
        l.addView(r);
        l.setPadding(0, 0, 0, dp(8));
        return l;
    }

    private View ligne(String etiquette, String valeur, String sous) {
        return ligne(etiquette, "", valeur, sous);
    }

    private static void si(List<View> l, View v) {
        if (v != null) l.add(v);
    }

    private TextView noteDansBloc(String s) {
        TextView t = note(s);
        t.setPadding(0, dp(8), 0, 0);
        return t;
    }

    /** Conseil ou constat de Faucon : niveau, titre, texte, et les actions à faire sur le PC. */
    private View constat(JSONObject k, boolean avecActions) {
        String titre = txt(k, "titre"), corps = txt(k, "texte"), niv = txt(k, "niveau");
        if (titre.isEmpty() && corps.isEmpty()) return null;
        LinearLayout l = pile();
        l.addView(filet(0, 12));
        l.addView(niveau(niv, motNiveau(niv)));
        if (!titre.isEmpty()) ajouter(l, texte(titre, 15, Jetons.ENCRE, true), 4);
        if (!corps.isEmpty()) ajouter(l, aide(corps), 4);
        if (avecActions) actionsPiste(l, k);
        l.setPadding(0, 0, 0, dp(12));
        return l;
    }

    // ------------------------------------------------------------------ 1. Maintenant

    private View maintenant(JSONObject p, double ts) {
        JSONObject m = obj(p, "memoire"), et = obj(p, "etat");
        String meta = "";
        if (ok(ts)) {
            boolean aujourdhui = jourLong(ts).equals(jourLong(System.currentTimeMillis() / 1000.0));
            meta = aujourdhui ? "mesuré à " + heure(ts) : "mesuré le " + jourLong(ts) + aHeure(ts);
        }
        LinearLayout s = section("Maintenant", meta);
        int vide = s.getChildCount();

        String mot = txt(et, "mot"), niv = txt(et, "niveau");
        if (!mot.isEmpty()) {
            LinearLayout r = rang();
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.addView(point(couleur(niv)));
            r.addView(texte(mot, 15, "critique".equals(niv) ? Jetons.CRITIQUE : Jetons.ENCRE, true));
            ajouter(s, r, 16);
        }

        double occ = num(m, "occupee"), tot = num(m, "totale"), charge = num(m, "charge");
        if (!ok(charge) && ok(occ) && tot > 0) charge = occ / tot * 100;
        JSONObject rj = obj(obj(obj(p, "stats"), "jour"), "resume");
        double pointe = num(rj, "observed") > 0 ? num(rj, "ram_peak_pct") : Double.NaN, pointeTs = num(rj, "ram_peak_ts");
        if (ok(charge)) {
            String detail = ok(occ) && tot > 0 ? go(occ) + " sur " + go(tot) : "";
            PcCadran cadran = new PcCadran(c, chargeMemoire(precedent), charge, pointe, detail, animer);
            cadran.setContentDescription("Mémoire occupée : " + pct(charge) + (detail.isEmpty() ? "" : ", soit " + detail)
                    + (ok(pointe) ? ", pointe de la journée " + pct(pointe) + aHeure(pointeTs) : ""));
            ajouter(s, cadran, 16);
            if (ok(pointe)) ajouter(s, centre(note("Triangle : pointe de la journée, " + pct(pointe) + aHeure(pointeTs))), 8);
            ajouter(s, centre(note("Repères du cadran : alerte à partir de 85" + NB + "%, saturation à 90" + NB + "%")), 4);
        }

        List<View> cases = new ArrayList<>();
        double dispo = num(m, "disponible");
        if (ok(dispo)) cases.add(chiffre("Disponible", go(dispo), tot > 0 ? "sur " + go(tot) : "", niveauRam(charge)));
        double cpu = num(p, "processeur");
        if (ok(cpu)) {
            JSONObject sur = obj(p, "processeur_surtout");
            String nom = txt(sur, "nom");
            double part = num(sur, "cpu");
            cases.add(chiffre("Processeur", pct(cpu), !nom.isEmpty() && ok(part) ? "surtout " + nom + ", " + pct(part)
                    : cpu < 20 ? "au repos" : "sans programme dominant", ""));
        }
        double res = num(m, "reservee"), lim = num(m, "limite");
        if (ok(res) && lim > 0) {
            double r = res / lim * 100;
            cases.add(chiffre("Mémoire réservée", pct(r), go(res) + " sur " + go(lim),
                    r >= 90 ? "critique" : tot > 0 && res > 1.3 * tot ? "attention" : ""));
        }
        double up = num(p, "allume_depuis");
        if (up > 0) cases.add(chiffre("Allumé depuis", duree(up),
                ok(ts) && ts > up ? "démarré " + jourCourt(ts - up) + aHeure(ts - up) : "", ""));
        if (!cases.isEmpty()) ajouter(s, grille(cases), 16);

        View prevision = prevision(p);
        if (prevision != null) ajouter(s, prevision, 16);

        JSONObject k = obj(p, "compteurs");
        double pic = num(m, "reservee_pic"), np = num(m, "noyau_pagine"), nnp = num(m, "noyau_non_pagine");
        double win = num(m, "windows"), pr = num(m, "processus"), th = num(m, "threads");
        double pages = num(k, "pages_s"), durs = num(k, "defauts_durs_s"), deb = num(p, "debordement");
        List<View> l = new ArrayList<>();
        si(l, ligne("Pic de mémoire réservée", pic > 0 ? go(pic) : "", ""));
        si(l, ligne("Cache", go(num(m, "cache")), ""));
        si(l, ligne("Noyau", ok(np) && ok(nnp) ? go(np) + " paginé" : "", ok(nnp) ? go(nnp) + " non paginé" : ""));
        si(l, ligne("Windows (noyau, pilotes, système)", win > 0 ? go(win) : "", ""));
        si(l, ligne("Processus", nombre(pr), ok(th) ? nombre(th) + " threads" : ""));
        si(l, ligne("Échanges avec le disque", ok(pages) ? nombre(pages) + NB + "pages/s" : "", motPages(pages, charge)));
        si(l, ligne("Défauts de page durs", ok(durs) ? nombre(durs) + NB + "par seconde" : "", ""));
        si(l, ligne("Disque inactif", pct(num(k, "disque_inactif")), ""));
        if (deb > 0) si(l, ligne("Débordement de la RAM", pluriel(deb, "mesure") + " sur 4", "la RAM déborde sur le disque"));
        bloc(s, "Mémoire et compteurs", l);
        return s.getChildCount() > vide ? s : null;
    }

    private TextView centre(TextView t) {
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        return t;
    }

    /** Saturation prévue par Faucon : barre de niveau à gauche, mot, échéance, rythme, cause, actions. */
    private View prevision(JSONObject p) {
        JSONObject f = obj(p, "prevision");
        double dans = num(f, "dans_s");
        if (!ok(dans)) return null;
        long mins = Math.max(1, Math.round(dans / 60));
        String niv = mins <= 5 ? "critique" : "attention";
        double pente = num(f, "pente_mo_min"), fenetre = num(f, "fenetre_s");
        String quoi = "reservee".equals(txt(f, "cible")) ? "la mémoire réservée atteindra 97" + NB + "% de sa limite"
                : "la RAM atteindra 95" + NB + "%";
        LinearLayout corps = pile();
        corps.addView(niveau(niv, motNiveau(niv)));
        ajouter(corps, texte("Saturation prévue dans environ " + mins + NB + "min", 15, Jetons.ENCRE, true), 4);
        ajouter(corps, aide("Au rythme actuel (+" + nombre(ok(pente) ? pente : 0) + NB + "Mo par minute), " + quoi + "."), 4);
        JSONObject cause = obj(liste(f, "coupables"), 0);
        String nom = txt(cause, "nom");
        double hausse = num(cause, "hausse");
        if (!nom.isEmpty() && hausse > 0) ajouter(corps, aide(nom + " a pris " + go(hausse) + " en "
                + Math.round((fenetre > 0 ? fenetre : 300) / 60) + NB + "min."), 4);
        for (JSONObject k : objets(liste(p, "conseils"))) {
            if (!txt(k, "titre").startsWith("Saturation prévue")) continue;
            actionsPiste(corps, k);
            break;
        }
        LinearLayout b = rang();
        View barre = new View(c);
        barre.setBackgroundColor(couleur(niv));
        barre.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        b.addView(barre, new LinearLayout.LayoutParams(dp(4), MP));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, WC, 1f);
        lp.setMarginStart(dp(12));
        b.addView(corps, lp);
        return b;
    }

    // ------------------------------------------------------------------ 2. Ce qui consomme

    private View consomme(JSONObject p) {
        List<JSONObject> groupes = objets(liste(p, "groupes"));
        if (groupes.isEmpty()) return null;
        double total = num(p, "nb_groupes");
        int n = groupes.size();
        LinearLayout s = section("Ce qui consomme",
                total > n ? n + " premiers sur " + nombre(total) + " groupes" : pluriel(n, "groupe"));
        ajouter(s, aide("Classés par mémoire privée, le chiffre en gras : ce que chaque programme garde pour lui "
                + "seul. RAM : ce qu'il occupe en mémoire vive à cet instant."), 16);
        double plus = 1;
        for (JSONObject g : groupes) plus = Math.max(plus, ok(num(g, "privee")) ? num(g, "privee") : 0);
        Map<String, Double> precParts = partsGroupesPrecedents();
        LinearLayout l = pile();
        for (JSONObject g : groupes) l.addView(groupe(g, plus, precParts));
        ajouter(s, l, 16);
        return s;
    }

    private Map<String, Double> partsGroupesPrecedents() {
        if (precedent == null) return Collections.emptyMap();
        List<JSONObject> prec = objets(liste(precedent, "groupes"));
        if (prec.isEmpty()) return Collections.emptyMap();
        double precPlus = 1;
        for (JSONObject g : prec) precPlus = Math.max(precPlus, ok(num(g, "privee")) ? num(g, "privee") : 0);
        Map<String, Double> parts = new HashMap<>();
        for (JSONObject g : prec) {
            String nom = txt(g, "nom");
            if (nom.isEmpty() || parts.containsKey(nom)) continue;
            double privee = num(g, "privee");
            parts.put(nom, ok(privee) ? privee / precPlus : 0);
        }
        return parts;
    }

    private View groupe(JSONObject g, double plus, Map<String, Double> precParts) {
        double privee = num(g, "privee"), ram = num(g, "ram"), cpu = num(g, "cpu"), n = num(g, "processus");
        String projet = txt(g, "projet"), nom = txt(g, "nom");
        String meta = joindre(" · ", txt(g, "categorie"), projet.isEmpty() ? "" : "projet " + projet,
                n > 0 ? nombre(n) + " processus" : "", ok(cpu) ? "CPU " + pct(cpu, cpu < 10 ? 1 : 0) : "");
        LinearLayout l = pile();
        l.addView(filet(0, 12));
        LinearLayout r = rang();
        LinearLayout gauche = pile();
        gauche.addView(texte(nom.isEmpty() ? "Programme sans nom" : nom, 15, Jetons.ENCRE, true));
        if (!meta.isEmpty()) gauche.addView(note(meta));
        LinearLayout droite = pile();
        droite.addView(aDroite(texte(taille(privee), 15, Jetons.ENCRE, true)));
        if (ok(ram)) droite.addView(aDroite(note("RAM " + taille(ram))));
        r.addView(gauche, new LinearLayout.LayoutParams(0, WC, 1f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WC, WC);
        lp.setMarginStart(dp(16));
        r.addView(droite, lp);
        l.addView(r);
        double part = ok(privee) ? privee / plus : 0;
        Double oldPart = !nom.isEmpty() ? precParts.get(nom) : null;
        PcBarre barre = new PcBarre(c, oldPart != null ? oldPart : 0, Jetons.DISCRET, part, Jetons.DISCRET, 4, animer);
        barre.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);  // les chiffres sont écrits à côté
        ajouter(l, barre, 8);
        if (actions != null && !txt(g, "cle").isEmpty()) {
            String qui = nom.isEmpty() ? "ce programme" : nom;
            List<Button> bs = new ArrayList<>();
            bs.add(bouton("Détail", "Détail de " + qui, () -> actions.groupe(g, "detail")));
            if (vrai(g, "arretable")) {   // Windows et ses services : Faucon ne les arrête pas
                bs.add(bouton("Arrêter", "Arrêter " + qui, () -> actions.groupe(g, "stop")));
                bs.add(bouton("Relancer", "Relancer " + qui, () -> actions.groupe(g, "restart")));
            }
            ajouter(l, boutons(bs), 4);
        }
        l.setPadding(0, 0, 0, dp(12));
        return l;
    }

    // ------------------------------------------------------------------ 3. Onglets d'Edge

    private View edge(JSONObject p, double tsRef) {
        JSONObject ed = p.optJSONObject("edge");
        if (ed == null) return null;

        double synchro = num(ed, "synchro");
        String meta = "";
        if (ok(synchro)) {
            boolean aujourdhui = jourLong(synchro).equals(jourLong(System.currentTimeMillis() / 1000.0));
            String h = heure(synchro);
            if (!h.isEmpty()) meta = aujourdhui ? "synchronisé à " + h : "synchronisé le " + jourLong(synchro) + " à " + h;
        }
        LinearLayout s = section("Onglets d'Edge", meta);

        JSONArray ongletsBruts = liste(ed, "onglets");
        double memPrivee = num(ed, "memoire_privee");
        double memRam = num(ed, "memoire_ram");
        boolean relie = vrai(ed, "relie");
        if (!relie && ongletsBruts.length() == 0 && !ok(memPrivee)) {
            ajouter(s, aide("Edge n'est pas relié à Faucon."), 16);
            return s;
        }

        List<JSONObject> chargesOnglets = new ArrayList<>();
        List<JSONObject> nonChargesOnglets = new ArrayList<>();
        for (JSONObject t : objets(ongletsBruts)) {
            if ("unloaded".equals(txt(t, "status"))) nonChargesOnglets.add(t);
            else chargesOnglets.add(t);
        }
        Collections.sort(chargesOnglets, VuePc::comparerOnglets);
        Collections.sort(nonChargesOnglets, VuePc::comparerOnglets);

        double proc = num(ed, "processus");
        double chargesNum = num(ed, "charges");
        double nonChargesNum = num(ed, "non_charges");
        int charges = ok(chargesNum) ? (int) Math.max(0, Math.round(chargesNum)) : chargesOnglets.size();
        int nonCharges = ok(nonChargesNum) ? (int) Math.max(0, Math.round(nonChargesNum)) : nonChargesOnglets.size();

        List<View> cases = new ArrayList<>();
        if (ok(memPrivee) || ok(memRam)) {
            String valeurMem = ok(memPrivee) ? go(memPrivee) : go(memRam);
            String sousMem = joindre(" · ",
                    proc > 0 ? nombre(proc) + " processus" : "",
                    ok(memPrivee) && ok(memRam) ? "RAM " + go(memRam) : "");
            cases.add(chiffre("Mémoire d'Edge", valeurMem, sousMem, ""));
        }
        if (relie || ongletsBruts.length() > 0 || ok(chargesNum) || ok(num(ed, "nb_onglets"))) {
            String valOnglets = nombre(charges) + (charges > 1 ? " chargés" : " chargé");
            String sousOnglets = nonCharges > 0
                    ? nombre(nonCharges) + (nonCharges > 1 ? " non chargés" : " non chargé")
                    : "aucun non chargé";
            cases.add(chiffre("Onglets", valOnglets, sousOnglets, ""));
        }
        if (!cases.isEmpty()) ajouter(s, grille(cases), 16);

        if (!relie && ongletsBruts.length() == 0) {
            ajouter(s, aide("Edge n'est pas relié à Faucon."), 12);
            return s;
        }

        ajouter(s, aide("La mémoire par onglet est approximative ; les onglets non chargés ne coûtent presque rien."), 12);
        if (actions != null && relie) {
            ajouter(s, boutons(Collections.singletonList(bouton("Mettre en veille les inactifs",
                    "Mettre en veille les onglets inactifs depuis 30 minutes", actions::ongletsInactifs))), 4);
        }

        if (!chargesOnglets.isEmpty()) {
            LinearLayout listeCharges = pile();
            for (JSONObject t : chargesOnglets) listeCharges.addView(ligneOnglet(t, tsRef));
            ajouter(s, listeCharges, 12);
        }

        if (!nonChargesOnglets.isEmpty()) {
            int nNon = nonChargesOnglets.size();
            String libelleAfficher = nNon == 1 ? "Afficher 1 onglet non chargé" : "Afficher les " + nNon + " onglets non chargés";
            String libelleMasquer = nNon == 1 ? "Masquer l'onglet non chargé" : "Masquer les onglets non chargés";
            LinearLayout blocRepli = pile();
            blocRepli.setVisibility(View.GONE);
            for (JSONObject t : nonChargesOnglets) blocRepli.addView(ligneOnglet(t, tsRef));

            Button bascule = Vues.lien(c, libelleAfficher);
            bascule.setOnClickListener(v -> {
                boolean ouvert = blocRepli.getVisibility() == View.VISIBLE;
                if (ouvert) {
                    Vues.repos(blocRepli);
                    blocRepli.setVisibility(View.GONE);
                    bascule.setText(libelleAfficher);
                } else {
                    blocRepli.setVisibility(View.VISIBLE);
                    if (animer) Vues.entree(blocRepli);
                    bascule.setText(libelleMasquer);
                }
            });
            ajouter(s, bascule, 8);
            ajouter(s, blocRepli, 4);
        }

        return s;
    }

    private static int comparerOnglets(JSONObject a, JSONObject b) {
        double ha = num(a, "heap_mb"), hb = num(b, "heap_mb");
        double va = ok(ha) ? ha : Double.NEGATIVE_INFINITY;
        double vb = ok(hb) ? hb : Double.NEGATIVE_INFINITY;
        int cmp = Double.compare(vb, va);
        if (cmp != 0) return cmp;
        double ta = num(a, "lastAccessed"), tb = num(b, "lastAccessed");
        double la = ok(ta) && ta > 0 ? (ta > 1e11 ? ta : ta * 1000.0) : Double.NEGATIVE_INFINITY;
        double lb = ok(tb) && tb > 0 ? (tb > 1e11 ? tb : tb * 1000.0) : Double.NEGATIVE_INFINITY;
        return Double.compare(lb, la);
    }

    private static String sitePropre(String origin) {
        if (origin.isEmpty() || "null".equals(origin)) return "";
        String s = origin;
        if (s.startsWith("https://")) s = s.substring(8);
        else if (s.startsWith("http://")) s = s.substring(7);
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }

    private View ligneOnglet(JSONObject t, double tsRef) {
        LinearLayout l = pile();
        l.addView(filet(0, 10));

        String site = sitePropre(txt(t, "origin"));
        String titreBrut = txt(t, "titre");
        String titreAffiche = !titreBrut.isEmpty() ? titreBrut : !site.isEmpty() ? site : "Onglet sans titre";

        LinearLayout haut = rang();
        TextView tvTitre = texte(titreAffiche, 15, Jetons.ENCRE, false);
        tvTitre.setMaxLines(2);
        tvTitre.setEllipsize(TextUtils.TruncateAt.END);
        haut.addView(tvTitre, new LinearLayout.LayoutParams(0, WC, 1f));

        double heapMb = num(t, "heap_mb");
        if (ok(heapMb)) {
            String memTxt = heapMb >= 1024 ? goMo(heapMb) : nombre(heapMb) + NB + "Mo";
            LinearLayout.LayoutParams lpMem = new LinearLayout.LayoutParams(WC, WC);
            lpMem.setMarginStart(dp(12));
            haut.addView(aDroite(texte(memTxt, 14, Jetons.ENCRE, true)), lpMem);
        }
        l.addView(haut);

        SpannableStringBuilder meta = new SpannableStringBuilder();
        if (!site.isEmpty() && !site.equals(titreAffiche)) meta.append(site);
        double last = num(t, "lastAccessed");
        if (ok(last) && last > 0) {
            long lastMs = last > 1e11 ? Math.round(last) : Math.round(last * 1000.0);
            if (meta.length() > 0) meta.append(" · ");
            meta.append("vu ").append(Vues.depuis(lastMs));
        }
        if (vrai(t, "active")) {
            if (meta.length() > 0) meta.append(" · ");
            int debut = meta.length();
            meta.append("actif");
            meta.setSpan(new ForegroundColorSpan(Jetons.VERT), debut, meta.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            meta.setSpan(new TypefaceSpan("sans-serif-medium"), debut, meta.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (vrai(t, "audible")) {
            if (meta.length() > 0) meta.append(" · ");
            meta.append("son");
        }
        if (vrai(t, "pinned")) {
            if (meta.length() > 0) meta.append(" · ");
            meta.append("épinglé");
        }
        if (meta.length() > 0) ajouter(l, texte(meta, 13, Jetons.DISCRET, false), 4);
        if (actions != null && ok(num(t, "id"))) {
            List<Button> bs = new ArrayList<>();
            bs.add(bouton("Afficher", "Afficher " + titreAffiche + " sur le PC", () -> actions.onglet(t, "focus")));
            if (!"unloaded".equals(txt(t, "status"))) {
                bs.add(bouton("Mettre en veille", "Mettre en veille " + titreAffiche, () -> actions.onglet(t, "discard")));
            }
            bs.add(bouton("Fermer", "Fermer " + titreAffiche, () -> actions.onglet(t, "close")));
            ajouter(l, boutons(bs), 4);
        }

        l.setPadding(0, 0, 0, dp(10));
        return l;
    }

    // ------------------------------------------------------------------ 4. Conseils

    private View conseils(JSONObject p) {
        JSONArray brut = p.optJSONArray("conseils");
        if (brut == null) return null;
        boolean prevue = ok(num(obj(p, "prevision"), "dans_s"));  // ce conseil-là est déjà montré dans Maintenant
        LinearLayout s = section("Conseils", "");
        LinearLayout l = pile();
        boolean actions = false;
        for (JSONObject k : objets(brut)) {
            if (prevue && txt(k, "titre").startsWith("Saturation prévue")) continue;
            View v = constat(k, true);
            if (v == null) continue;
            l.addView(v);
            actions |= !textes(liste(k, "actions")).isEmpty();
        }
        if (l.getChildCount() == 0) {
            ajouter(s, aide("Aucun conseil : Faucon ne voit rien à corriger"), 16);
            return s;
        }
        ajouter(s, l, 16);
        if (actions && this.actions == null) {
            ajouter(s, note("Ces actions se font sur le PC, dans Faucon : l'application ne fait que lire"), 12);
        }
        return s;
    }

    // ------------------------------------------------------------------ 5. La journée

    private View journee(JSONObject p, double ts) {
        JSONObject j = obj(obj(p, "stats"), "jour"), r = obj(j, "resume");
        double observe = num(r, "observed");
        if (!(observe > 0)) return null;
        LinearLayout s = section("La journée", ok(ts) ? jourLong(ts) : "");

        List<JSONObject> pics = objets(liste(j, "pics"));
        Collections.sort(pics, (a, b) -> Double.compare(num(a, "de"), num(b, "de")));
        List<String> heuresPic = new ArrayList<>();
        double plusFort = 0;
        for (JSONObject x : pics) {
            double de = num(x, "de"), a = num(x, "a"), v = num(x, "ram");
            if (ok(de) && ok(a)) heuresPic.add(nombre(de) + NB + "h à " + nombre(a) + NB + "h");
            if (v > plusFort) plusFort = v;
        }
        double moyenne = num(r, "ram_avg_pct"), pointe = num(r, "ram_peak_pct"), pointeTs = num(r, "ram_peak_ts");
        double sature = num(r, "above90"), echanges = num(r, "paging"), alertes = num(r, "alerts");
        double cpu = num(r, "cpu_avg"), cpuPointe = num(r, "cpu_peak"), cpuTs = num(r, "cpu_peak_ts");
        double premier = num(r, "first"), dernier = num(r, "last"), fin = num(j, "fin");

        List<View> cases = new ArrayList<>();
        if (ok(moyenne)) cases.add(chiffre("RAM moyenne", pct(moyenne),
                ok(pointe) ? "pointe " + pct(pointe) + aHeure(pointeTs) : "", niveauRam(moyenne)));
        boolean calme = heuresPic.isEmpty();
        cases.add(chiffre("Heures de pic", calme ? "aucune" : String.join(", ", heuresPic),
                calme ? "journée calme" : plusFort > 0 ? "RAM à " + pct(plusFort) + " au plus fort" : "",
                calme ? "" : niveauRam(plusFort)));
        boolean sat = sature > 0;
        cases.add(chiffre("RAM saturée", sat ? duree(sature) : "jamais",
                "à 90" + NB + "% ou plus" + (echanges > 0 ? ", " + duree(echanges) + " d'échanges disque" : ""),
                sature >= 900 ? "critique" : sat ? "attention" : ""));
        if (ok(cpu)) cases.add(chiffre("Processeur moyen", pct(cpu),
                ok(cpuPointe) ? "pointe " + pct(cpuPointe) + aHeure(cpuTs) : "", ""));
        String finVue = ok(dernier) && ok(fin) && dernier + 60 >= fin ? "24:00" : heure(dernier + 60);
        cases.add(chiffre("PC allumé", duree(observe),
                ok(premier) && !finVue.isEmpty() ? "de " + heure(premier) + " à " + finVue : "", ""));
        double n = ok(alertes) ? alertes : 0;
        cases.add(chiffre("Alertes", nombre(n), n > 0 ? "notifications mémoire ou disque" : "aucune notification",
                n > 0 ? "attention" : ""));
        ajouter(s, grille(cases), 16);

        View courbe = courbe(p, j, r, pics);
        if (courbe != null) ajouter(s, courbe, 24);
        double prem = num(p, "premiere_mesure"), deb = num(j, "debut");
        if (ok(prem) && ok(deb) && ok(fin) && deb <= prem && prem <= fin)
            ajouter(s, note("Faucon mesure depuis le " + jourLong(prem) + aHeure(prem) + "."), 12);

        List<View> constats = new ArrayList<>();
        for (JSONObject k : objets(liste(j, "constats"))) si(constats, constat(k, false));
        bloc(s, "Constats de la journée", constats);
        return s;
    }

    /** La courbe de stats.jour.serie, en Go, et sa légende ; null sans aucune mesure. */
    private View courbe(JSONObject p, JSONObject j, JSONObject r, List<JSONObject> pics) {
        JSONObject serie = obj(j, "serie");
        JSONArray at = liste(serie, "t"), ar = liste(serie, "ram"), am = liste(serie, "ram_max"), atot = liste(serie, "total");
        int n = at.length();
        double[] t = new double[n], moy = new double[n], max = new double[n];
        double premier = Double.NaN, dernier = Double.NaN, totale = Double.NaN;
        boolean avecMax = false;
        for (int i = 0; i < n; i++) {
            t[i] = num(at.opt(i));
            moy[i] = num(ar.opt(i)) / 1024;
            max[i] = num(am.opt(i)) / 1024;
            avecMax |= ok(max[i]);
            double v = num(atot.opt(i));
            if (v > 0) totale = v / 1024;
            if (ok(t[i]) && ok(moy[i])) {
                if (!ok(premier)) premier = t[i];
                dernier = t[i];
            }
        }
        if (!ok(premier)) return null;
        double octets = num(obj(p, "memoire"), "totale");
        if (!ok(totale) && octets > 0) totale = octets / GO;
        double pas = num(j, "pas") > 0 ? num(j, "pas") : 300;
        double deb = num(j, "debut"), fin = num(j, "fin");
        if (!ok(deb)) deb = minuit(premier);
        if (!ok(fin) || !(fin > deb)) fin = deb + 86400;
        double x0 = Math.max(deb, premier - (premier - deb) % 3600);
        double x1 = Math.min(fin, deb + Math.ceil((dernier + pas - deb) / 3600) * 3600);
        if (x1 - x0 < 3600) x1 = Math.min(fin, x0 + 3600);
        if (!ok(x0) || !ok(x1) || !(x1 > x0)) return null;

        double[] bandes = new double[2 * pics.size()];
        int nb = 0;
        for (JSONObject x : pics) {
            double de = num(x, "de"), a = num(x, "a");
            if (!ok(de) || !ok(a)) continue;
            bandes[nb++] = deb + de * 3600;
            bandes[nb++] = deb + a * 3600;
        }
        bandes = Arrays.copyOf(bandes, nb);
        double piT = num(r, "ram_peak_ts"), piMo = num(r, "ram_peak");
        boolean pointe = ok(piMo) && ok(piT) && piT >= x0 && piT <= x1;

        PcCourbe k = new PcCourbe(c, t, moy, max, totale, pas, x0, x1, piT, piMo / 1024, bandes,
                couleurCourbe(precedent), animer);
        double moyenne = num(r, "ram_avg_pct");
        boolean jours = x1 - x0 > 86400;
        k.setContentDescription((jours ? "Courbe de la mémoire vive, en Go, du " + jourCourt(x0) + aHeure(x0) + " au "
                + jourCourt(x1) + aHeure(x1) : "Courbe de la mémoire vive de la journée, en Go, de " + heure(x0) + " à "
                + (x1 >= fin ? "24:00" : heure(x1))) + (ok(moyenne) ? " : moyenne " + pct(moyenne) : "")
                + (pointe ? ", pointe " + goMo(piMo) + aHeure(piT) : "")
                + (ok(totale) ? ", mémoire totale " + nombre(totale, 1) + NB + "Go" : ""));
        LinearLayout b = pile();
        b.addView(k);
        LinearLayout leg = pile();
        int teinte = k.couleurCible();
        leg.addView(cle(aplat(teinte), 16, 2, "RAM occupée, moyenne "
                + (pas > 3600 ? "sur " + nombre(pas / 3600) + NB + "h" : pas == 3600 ? "par heure"
                : "sur " + Math.round(pas / 60) + NB + "min")));
        if (avecMax) leg.addView(cle(aplat(PcCourbe.alpha(teinte, 0x66)), 16, 2, "pointes"));
        if (nb > 0) leg.addView(cle(aplat(PcCourbe.alpha(Jetons.ATTENTION, 0x33)), 16, 8, "heures de pic"));
        if (pointe) leg.addView(cle(point(Jetons.ENCRE), 8, 8, "pointe de la journée, " + goMo(piMo) + aHeure(piT)));
        ajouter(b, leg, 12);
        return b;
    }

    private View aplat(int teinte) {
        View v = new View(c);
        v.setBackgroundColor(teinte);
        return v;
    }

    /** Clé de légende : l'échantillon (largeur et hauteur en dp), puis le texte. */
    private View cle(View echantillon, int largeurDp, int hauteurDp, String texte) {
        LinearLayout r = rang();
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(dp(20));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(largeurDp), dp(hauteurDp));
        lp.setMarginEnd(dp(8));
        lp.gravity = Gravity.CENTER_VERTICAL;
        echantillon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        r.addView(echantillon, lp);
        r.addView(note(texte));
        return r;
    }

    // ------------------------------------------------------------------ 6. La semaine

    private View semaine(JSONObject p) {
        JSONObject st = obj(p, "stats"), r = obj(obj(st, "j7"), "resume"), bilan = obj(st, "bilan");
        double observe = num(r, "observed");
        List<String> lignes = textes(liste(bilan, "lignes"));
        if (!(observe > 0) && lignes.isEmpty()) return null;
        LinearLayout s = section("La semaine", "7 derniers jours");
        if (observe > 0) ajouter(s, grille(casesPeriode(r)), 16);
        if (!lignes.isEmpty()) {
            double debut = num(bilan, "debut"), fin = num(bilan, "fin");
            String compare = num(bilan, "precedente") > 0 ? "comparé aux 7 jours d'avant"
                    : "pas encore de semaine précédente à comparer";
            ajouter(s, texte("Bilan de la semaine", 15, Jetons.ENCRE, true), 24);
            ajouter(s, aide(ok(debut) && ok(fin) ? "Du " + jourLong(debut) + " au " + jourLong(fin) + ", " + compare
                    : Character.toUpperCase(compare.charAt(0)) + compare.substring(1)), 4);
            LinearLayout l = pile();
            for (String x : lignes) {
                LinearLayout rang = pile();
                rang.addView(filet(0, 8));
                rang.addView(texte(x, 15, Jetons.ENCRE, false));
                rang.setPadding(0, 0, 0, dp(8));
                l.addView(rang);
            }
            ajouter(s, l, 12);
        }
        return s;
    }

    /** Une période quelconque (resume, serie, debut, fin, pas) : chiffres puis courbe ; null sans mesure. */
    private View periode(JSONObject per, String titre, String sous) {
        JSONObject r = obj(per, "resume");
        if (!(num(r, "observed") > 0)) return null;
        LinearLayout s = section(titre, sous);
        ajouter(s, grille(casesPeriode(r)), 16);
        View k = courbe(new JSONObject(), per, r, Collections.<JSONObject>emptyList());
        if (k != null) ajouter(s, k, 24);
        return s;
    }

    /** Les chiffres d'une période (resume de releve.py) : RAM, saturation, réservée, processeur, alertes, disque. */
    private List<View> casesPeriode(JSONObject r) {
        double observe = num(r, "observed");
        double moyenne = num(r, "ram_avg_pct"), pointe = num(r, "ram_peak_pct"), pointeTs = num(r, "ram_peak_ts");
        double sature = num(r, "above90"), reserve = num(r, "commit_peak"), reservePct = num(r, "commit_peak_pct");
        double cpu = num(r, "cpu_avg"), cpuPointe = num(r, "cpu_peak"), alertes = num(r, "alerts"), departs = num(r, "starts");
        double libre0 = num(r, "disk_first"), libre1 = num(r, "disk_last");
        List<View> cases = new ArrayList<>();
        if (ok(moyenne)) cases.add(chiffre("RAM moyenne", pct(moyenne), "sur " + duree(observe) + " de fonctionnement",
                niveauRam(moyenne)));
        if (ok(pointe)) cases.add(chiffre("Pic de RAM", pct(pointe),
                ok(pointeTs) ? jourCourt(pointeTs) + aHeure(pointeTs) : "", niveauRam(pointe)));
        boolean sat = sature > 0;
        cases.add(chiffre("RAM saturée", sat ? duree(sature) : "jamais",
                sat ? pct(sature / observe * 100) + " du temps" : "à 90" + NB + "% ou plus", sat ? "attention" : ""));
        if (reserve > 0) cases.add(chiffre("Pic de mémoire réservée", goMo(reserve),
                ok(reservePct) ? pct(reservePct) + " de la limite" : "", reservePct >= 90 ? "critique" : ""));
        if (ok(cpu)) cases.add(chiffre("Processeur moyen", pct(cpu), ok(cpuPointe) ? "pointe " + pct(cpuPointe) : "", ""));
        double n = ok(alertes) ? alertes : 0;
        cases.add(chiffre("Alertes", nombre(n), pluriel(ok(departs) ? departs : 0, "démarrage") + " de Faucon",
                n > 0 ? "attention" : ""));
        if (ok(libre0) && ok(libre1)) {
            double ecart = libre1 - libre0;
            cases.add(chiffre("Espace libre sur C:", goMo(libre1),
                    (ecart >= 0 ? "+" : "\u2212") + goMo(Math.abs(ecart)) + " sur la période", ""));
        }
        return cases;
    }

    // ------------------------------------------------------------------ 7. Matériel

    private View materiel(JSONObject p) {
        JSONObject mt = obj(p, "materiel"), sa = obj(p, "sante");
        LinearLayout s = section("Matériel", txt(mt, "modele"));
        int vide = s.getChildCount();

        List<JSONObject> barrettes = objets(liste(mt, "barrettes"));
        Map<String, Integer> pareilles = new LinkedHashMap<>();
        for (JSONObject b : barrettes) {
            double cap = num(b, "capacite"), vitesse = num(b, "vitesse");
            String genre = joindre(" ", txt(b, "type"), txt(b, "format"));
            String cle = (cap > 0 ? go(cap) : "?") + (genre.isEmpty() ? "" : " " + genre)
                    + (vitesse > 0 ? " " + nombre(vitesse) + NB + "MHz" : "")
                    + "\n" + joindre(" ", txt(b, "fabricant"), txt(b, "reference"));
            Integer deja = pareilles.get(cle);
            pareilles.put(cle, deja == null ? 1 : deja + 1);
        }
        List<View> vive = new ArrayList<>();
        for (Map.Entry<String, Integer> e : pareilles.entrySet()) {
            String[] morceaux = e.getKey().split("\n", 2);
            si(vive, ligne(vive.isEmpty() ? "Barrettes" : "", e.getValue() + " × " + morceaux[0], morceaux[1]));
        }
        double emplacements = num(mt, "emplacements"), maxGo = num(mt, "max_go");
        int occupes = barrettes.size();
        if (emplacements > 0) si(vive, ligne("Emplacements", occupes > 0 ? (occupes > 1 ? occupes + " occupés" : "1 occupé")
                + " sur " + nombre(emplacements) : nombre(emplacements), ""));
        if (maxGo > 0) si(vive, ligne("Maximum accepté", nombre(maxGo) + NB + "Go", ""));
        for (JSONObject x : objets(liste(mt, "echange"))) {
            double alloue = num(x, "alloue_mo"), utilise = num(x, "utilise_mo"), pic = num(x, "pic_mo");
            if (!ok(alloue)) continue;
            String lecteur = txt(x, "lecteur");
            si(vive, ligne("Fichier d'échange", (lecteur.isEmpty() ? "" : lecteur + " ") + goMo(alloue) + " réservés",
                    joindre(", ", ok(utilise) ? nombre(utilise) + NB + "Mo utilisés" : "", ok(pic) ? "pic " + nombre(pic) + NB + "Mo" : "")));
        }
        bloc(s, "Mémoire vive", vive);

        JSONObject b = sa.optJSONObject("batterie");
        if (b != null) {
            double charge = num(b, "charge"), usure = num(b, "usure"), cycles = num(b, "cycles");
            double autonomie = num(b, "autonomie_min"), capacite = num(b, "capacite_mwh"), origine = num(b, "origine_mwh");
            boolean branchee = vrai(b, "branchee");
            String etat = vrai(b, "en_charge") ? "en charge" : branchee ? "branchée" : "sur batterie";
            if (autonomie > 0 && !branchee) etat += ", environ " + duree(autonomie * 60) + " d'autonomie";
            List<View> l = new ArrayList<>();
            si(l, ligne("Charge", pct(charge), etat));
            si(l, ligne("Usure", pct(usure), capacite > 0 && origine > 0
                    ? nombre(capacite / 1000, 1) + " sur " + nombre(origine / 1000, 1) + NB + "Wh d'origine" : ""));
            si(l, ligne("Cycles de charge", nombre(cycles), ""));
            si(l, ligne("Modèle", joindre(" ", txt(b, "fabricant"), txt(b, "modele")), ""));
            String note = txt(b, "note");
            if (!l.isEmpty() && !note.isEmpty()) l.add(noteDansBloc(note));
            bloc(s, "Batterie", l);
        }

        double temperature = num(sa, "cpu_temperature");
        if (ok(temperature)) {
            String source = txt(sa, "cpu_source"), indication = txt(sa, "cpu_note");
            List<View> l = new ArrayList<>();
            si(l, ligne("Température", nombre(temperature) + NB + "°C", indication.isEmpty() ? "" : "valeur indicative"));
            String origine = joindre(" ", source.isEmpty() ? "" : "Source : " + source + ".", indication);
            if (!origine.isEmpty()) l.add(noteDansBloc(origine));
            bloc(s, "Processeur", l);
        }

        for (JSONObject g : objets(liste(sa, "gpu"))) {
            String nom = txt(g, "nom");
            List<View> l = new ArrayList<>();
            if (vrai(g, "en_veille")) {
                l.add(aide("En veille : aucune application ne l'utilise"));
            } else {
                double memoire = num(g, "memoire_mo"), memoireTotale = num(g, "memoire_totale_mo");
                double temp = num(g, "temperature"), watts = num(g, "puissance_w"), maxW = num(g, "puissance_max_w");
                si(l, ligne("Charge", pct(num(g, "charge")), ""));
                si(l, ligne("Mémoire vidéo", ok(memoire) && memoireTotale > 0 ? goMo(memoire) + " sur " + goMo(memoireTotale) : "", ""));
                si(l, ligne("Température", ok(temp) ? nombre(temp) + NB + "°C" : "", ""));
                si(l, ligne("Consommation", ok(watts) ? nombre(watts) + NB + "W"
                        + (maxW > 0 ? " sur " + nombre(maxW) + NB + "W" : "") : "", ""));
                si(l, ligne("Utilisée par", String.join(", ", textes(liste(g, "utilisee_par"))), ""));
            }
            bloc(s, nom.isEmpty() ? "Carte graphique" : nom, l);
        }

        double mesure = num(sa, "mesure");
        if (s.getChildCount() > vide && ok(mesure)) ajouter(s, note("Mesures matérielles prises à " + heure(mesure)), 12);
        return s.getChildCount() > 1 ? s : null;  // le modèle seul suffit à montrer la partie
    }

    // ------------------------------------------------------------------ 8. Disques

    private View disques(JSONObject p) {
        JSONObject dk = obj(p, "disques");
        LinearLayout s = section("Disques", "");
        int vide = s.getChildCount();

        List<JSONObject> precLecteurs = precedent != null
                ? objets(liste(obj(precedent, "disques"), "lecteurs"))
                : Collections.emptyList();
        LinearLayout lecteurs = pile();
        for (JSONObject d : objets(liste(dk, "lecteurs"))) {
            View v = lecteur(d, precLecteurs);
            if (v != null) lecteurs.addView(v);
        }
        if (lecteurs.getChildCount() > 0) ajouter(s, lecteurs, 16);

        List<View> sante = new ArrayList<>();
        for (JSONObject d : objets(liste(obj(p, "sante"), "disques"))) sante.add(disque(d));
        bloc(s, "Santé des disques", sante);

        List<View> fs = new ArrayList<>();
        for (JSONObject x : objets(liste(dk, "fichiers_systeme"))) {
            String nom = txt(x, "nom"), libelle = fichierSysteme(nom.toLowerCase(Locale.ROOT));
            si(fs, ligne(libelle != null ? libelle : nom.isEmpty() ? "Fichier" : nom, libelle != null ? nom : "",
                    taille(num(x, "taille")), ""));
        }
        bloc(s, "Fichiers système", fs);

        JSONObject corbeille = obj(dk, "corbeille");
        double volume = num(corbeille, "taille"), elements = num(corbeille, "elements");
        if (ok(volume)) {
            List<View> l = new ArrayList<>();
            si(l, ligne("Contenu", taille(volume), ok(elements) ? pluriel(elements, "élément") : ""));
            l.add(noteDansBloc("Elle se vide depuis Faucon, sur le PC"));
            bloc(s, "Corbeille", l);
        }
        return s.getChildCount() > vide ? s : null;
    }

    private static double chargeMemoire(JSONObject p) {
        if (p == null) return 0;
        JSONObject m = obj(p, "memoire");
        double occ = num(m, "occupee"), tot = num(m, "totale"), charge = num(m, "charge");
        if (!ok(charge) && ok(occ) && tot > 0) charge = occ / tot * 100;
        return ok(charge) ? charge : 0;
    }

    private static int couleurCourbe(JSONObject p) {
        if (p == null) return Jetons.VERT;
        JSONObject j = obj(obj(p, "stats"), "jour"), r = obj(j, "resume"), serie = obj(j, "serie");
        JSONArray ar = liste(serie, "ram"), atot = liste(serie, "total");
        double maxMoy = 0, totale = Double.NaN;
        for (int i = 0; i < ar.length(); i++) {
            double v = num(ar.opt(i)) / 1024;
            if (ok(v) && v > maxMoy) maxMoy = v;
        }
        for (int i = 0; i < atot.length(); i++) {
            double v = num(atot.opt(i));
            if (v > 0) totale = v / 1024;
        }
        double octets = num(obj(p, "memoire"), "totale");
        if (!ok(totale) && octets > 0) totale = octets / GO;
        if (!ok(totale) || !(totale > 0)) return Jetons.VERT;
        double piMo = num(r, "ram_peak");
        double piV = ok(piMo) ? piMo / 1024 : Double.NaN;
        double maxPoint = ok(piV) ? Math.max(piV, maxMoy) : maxMoy;
        return PcCourbe.couleurSeuilRatio(maxPoint / totale);
    }

    private static final class EtatLecteur {
        final double part, libre, occupe, partLibre;
        final String niv;
        final int couleur;

        EtatLecteur(double total, double libre, double occupe) {
            this.libre = libre;
            this.occupe = occupe;
            this.part = occupe / total;
            this.partLibre = libre / total * 100;
            this.niv = libre < 10 * GO || partLibre < 5 ? "critique"
                    : libre < 30 * GO || partLibre < 12 ? "attention" : "";
            this.couleur = niv.isEmpty() ? Jetons.DISCRET : couleur(niv);
        }
    }

    private static EtatLecteur etatLecteur(JSONObject d) {
        double total = num(d, "total"), libre = num(d, "libre"), utilise = num(d, "utilise");
        if (!(total > 0)) return null;
        if (!ok(libre) && ok(utilise)) libre = total - utilise;
        if (!ok(libre)) return null;
        libre = Math.max(0, Math.min(total, libre));
        double occupe = ok(utilise) ? utilise : total - libre;
        return new EtatLecteur(total, libre, occupe);
    }

    private static EtatLecteur lecteurPrecedent(List<JSONObject> prec, String lettreBrute, String nom) {
        if (!lettreBrute.isEmpty()) {
            for (JSONObject pd : prec) {
                if (lettreBrute.equals(txt(pd, "lettre"))) return etatLecteur(pd);
            }
        }
        if (!nom.isEmpty()) {
            for (JSONObject pd : prec) {
                if (nom.equals(txt(pd, "nom"))) return etatLecteur(pd);
            }
        }
        return null;
    }

    /** Lecteur : place libre, barre de l'espace occupé ; peu de place libre se voit (barre) et se lit (mot). */
    private View lecteur(JSONObject d, List<JSONObject> precLecteurs) {
        EtatLecteur etat = etatLecteur(d);
        if (etat == null) return null;
        double total = num(d, "total");
        String lettreBrute = txt(d, "lettre"), nom = txt(d, "nom"), fs = txt(d, "fs");
        String lettre = lettreBrute.isEmpty() ? "Lecteur" : lettreBrute;
        EtatLecteur prec = lecteurPrecedent(precLecteurs, lettreBrute, nom);
        double partDepart = prec != null ? prec.part : 0;
        int couleurDepart = prec != null ? prec.couleur : etat.couleur;

        LinearLayout l = pile();
        l.addView(filet(0, 12));
        LinearLayout tete = rang();
        tete.addView(texte(lettre, 15, Jetons.ENCRE, true));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, WC, 1f);
        lp.setMarginStart(dp(8));
        tete.addView(texte(nom, 15, Jetons.DISCRET, false), lp);
        LinearLayout.LayoutParams lq = new LinearLayout.LayoutParams(WC, WC);
        lq.setMarginStart(dp(16));
        tete.addView(chiffres(texte(taille(etat.libre) + " libres", 15, Jetons.ENCRE2, false)), lq);
        l.addView(tete);
        PcBarre barre = new PcBarre(c, partDepart, couleurDepart, etat.part, etat.couleur, 8, animer);
        barre.setContentDescription(lettre + " utilisé à " + pct(etat.part * 100));
        ajouter(l, barre, 8);
        ajouter(l, note(joindre(" · ", taille(etat.occupe) + " occupés sur " + taille(total), pct(etat.partLibre) + " libres", fs)), 8);
        if (!etat.niv.isEmpty()) ajouter(l, niveau(etat.niv, "critique".equals(etat.niv) ? "Presque plein" : "Peu de place libre"), 8);
        l.setPadding(0, 0, 0, dp(12));
        return l;
    }

    /** Santé d'un disque physique : état, usure, température, puis heures, données écrites, réserve, erreurs. */
    private View disque(JSONObject d) {
        String nom = txt(d, "nom"), brut = txt(d, "etat"), cle = brut.toLowerCase(Locale.ROOT);
        String etat = etatDisque(cle) != null ? etatDisque(cle) : brut;
        // égalité stricte : « unhealthy » contient « healthy »
        String niv = cle.equals("healthy") || cle.equals("sain") ? "ok" : cle.equals("warning") ? "attention"
                : cle.equals("unhealthy") ? "critique" : "";
        double octets = num(d, "taille"), usure = num(d, "usure"), temp = num(d, "temperature");
        LinearLayout l = pile();
        l.addView(filet(0, 12));
        l.addView(texte(nom.isEmpty() ? "Disque" : nom, 15, Jetons.ENCRE, true));
        String sous = joindre(" · ", txt(d, "type"), octets > 0 ? nombre(octets / 1e9) + NB + "Go" : "");  // Go décimaux, comme Faucon
        if (!sous.isEmpty()) l.addView(note(sous));
        String resume = joindre(" · ", etat, ok(usure) ? "usure " + pct(usure) : "", ok(temp) ? nombre(temp) + NB + "°C" : "");
        if (!resume.isEmpty()) ajouter(l, niv.isEmpty() ? texte(resume, 13, Jetons.ENCRE2, false) : niveau(niv, resume), 8);
        double ecrits = num(d, "ecrits_to"), heures = num(d, "heures"), reserve = num(d, "reserve"), erreurs = num(d, "erreurs");
        List<View> lignes = new ArrayList<>();
        si(lignes, ligne("Données écrites", ok(ecrits) ? nombre(ecrits, 1) + NB + "To" : "", ""));
        si(lignes, ligne("Heures d'utilisation", nombre(heures), ""));
        si(lignes, ligne("Réserve", pct(reserve), ""));
        if (erreurs > 0) si(lignes, ligne("Erreurs de support", nombre(erreurs), ""));
        if (!lignes.isEmpty()) {
            LinearLayout b = pile();
            for (View v : lignes) b.addView(v);
            ajouter(l, b, 8);
        }
        String note = txt(d, "note");
        if (!note.isEmpty()) l.addView(noteDansBloc(note));
        l.setPadding(0, 0, 0, dp(12));
        return l;
    }

    // ------------------------------------------------------------------ 9. Sources sans réponse

    private View indisponibles(JSONObject p) {
        List<String> l = textes(liste(p, "indisponibles"));
        if (l.isEmpty()) return null;
        return note("Sans réponse au moment du relevé : " + String.join(", ", l)
                + ". Les parties qui en dépendent manquent ou sont incomplètes.");
    }
}
