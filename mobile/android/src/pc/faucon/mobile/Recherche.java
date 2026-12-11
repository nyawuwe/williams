package pc.faucon.mobile;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Recherche locale rapide dans le fil : recherche insensible aux accents et à la casse,
 * extraits centrés avec surlignage et chargement complet à la demande.
 */
final class Recherche {
    interface Hote {
        List<Agents.Msg> messages();
        boolean localEpuise();
        void chargerToutLocal(Runnable quandFini);
        void allerA(String id);
    }

    private static final int LIMITE_RESULTATS = 100;
    private static final int MAX_EXTRAIT = 140;
    private static final long DELAI_DEBOUNCE_MS = 250L;
    private static final long DUREE_ANIM_MS = 200L;

    private static String derniereRequete = "";
    private static Dialog dialogue;

    private Recherche() {}

    /** Cherche les messages correspondants du plus récent au plus ancien, plafonnés à limite. */
    static List<Agents.Msg> chercher(List<Agents.Msg> tous, String requete, int limite) {
        List<Agents.Msg> res = new ArrayList<>();
        if (tous == null || requete == null || limite <= 0) return res;
        String propre = requete.trim();
        if (Agents.longueur(propre) < 2) return res;
        String norm = Agents.sansAccents(propre);
        if (norm.isEmpty()) return res;

        for (int i = tous.size() - 1; i >= 0; i--) {
            Agents.Msg m = tous.get(i);
            if (m == null || m.technique || (m.j != null && m.j.optBoolean("supprime", false))) continue;
            String corps = m.corps != null ? m.corps : "";
            String nom = m.j != null ? m.j.optString("nom", "") : "";
            String foin = (m.sujet != null ? m.sujet + " " : "") + corps + " " + nom;
            if (Agents.sansAccents(foin).contains(norm)) {
                res.add(m);
                if (res.size() >= limite) break;
            }
        }
        return res;
    }

    /**
     * Extrait d'environ 140 caractères centré autour du premier match,
     * avec toutes les occurrences visibles surlignées.
     */
    static SpannableStringBuilder surligner(String source, String requeteNorm) {
        if (source == null || source.isEmpty()) return new SpannableStringBuilder("");
        if (requeteNorm == null || requeteNorm.isEmpty()) return tronquerDebut(source, MAX_EXTRAIT);

        int lenSrc = source.length();
        StringBuilder norm = new StringBuilder(lenSrc);
        int cap = Math.max(16, lenSrc * 2);
        int[] origDeb = new int[cap];
        int[] origFin = new int[cap];
        int lenNorm = 0;

        for (int i = 0; i < lenSrc; ) {
            int cp = source.codePointAt(i);
            int finCp = i + Character.charCount(cp);
            String n = Agents.sansAccents(source.substring(i, finCp));
            for (int k = 0; k < n.length(); k++) {
                if (lenNorm == origDeb.length) {
                    origDeb = Arrays.copyOf(origDeb, lenNorm * 2);
                    origFin = Arrays.copyOf(origFin, lenNorm * 2);
                }
                norm.append(n.charAt(k));
                origDeb[lenNorm] = i;
                origFin[lenNorm] = finCp;
                lenNorm++;
            }
            i = finCp;
        }

        String normStr = norm.toString();
        int premier = normStr.indexOf(requeteNorm);
        if (premier < 0) return tronquerDebut(source, MAX_EXTRAIT);

        int pDeb = origDeb[premier];
        int pFin = etendreMarques(source, origFin[premier + requeteNorm.length() - 1]);
        int deb = 0;
        int fin = lenSrc;
        if (lenSrc > MAX_EXTRAIT) {
            if (pFin - pDeb >= MAX_EXTRAIT) {
                deb = pDeb;
                fin = ajusterFin(source, Math.min(lenSrc, deb + MAX_EXTRAIT), deb + 1);
            } else {
                int centre = (pDeb + pFin) / 2;
                deb = Math.max(0, centre - MAX_EXTRAIT / 2);
                fin = Math.min(lenSrc, deb + MAX_EXTRAIT);
                if (fin - deb < MAX_EXTRAIT) deb = Math.max(0, fin - MAX_EXTRAIT);
                deb = ajusterDebut(source, deb, pDeb);
                fin = ajusterFin(source, fin, pFin);
            }
        }

        SpannableStringBuilder sb = new SpannableStringBuilder();
        if (deb > 0) sb.append("…");
        int decalage = sb.length() - deb;
        sb.append(source, deb, fin);
        if (fin < lenSrc) sb.append("…");

        int pos = premier;
        while (pos >= 0) {
            int mDeb = origDeb[pos];
            int mFin = etendreMarques(source, origFin[pos + requeteNorm.length() - 1]);
            if (mDeb >= fin) break;
            if (mFin > deb) {
                int sDeb = Math.max(mDeb, deb) + decalage;
                int sFin = Math.min(mFin, fin) + decalage;
                appliquerSurlignage(sb, sDeb, sFin);
            }
            pos = normStr.indexOf(requeteNorm, pos + requeteNorm.length());
        }
        return sb;
    }

    private static void appliquerSurlignage(SpannableStringBuilder sb, int deb, int fin) {
        if (fin <= deb) return;
        sb.setSpan(new BackgroundColorSpan(Jetons.VERT_DOUX), deb, fin, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new ForegroundColorSpan(Jetons.VERT), deb, fin, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new StyleSpan(Typeface.BOLD), deb, fin, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private static SpannableStringBuilder tronquerDebut(String source, int max) {
        if (source.length() <= max) return new SpannableStringBuilder(source);
        int fin = ajusterFin(source, Math.max(1, max - 1), 1);
        return new SpannableStringBuilder(source.substring(0, fin) + "…");
    }

    private static boolean estMarque(String s, int pos) {
        int cp = s.codePointAt(pos);
        int type = Character.getType(cp);
        return type == Character.NON_SPACING_MARK
                || type == Character.COMBINING_SPACING_MARK
                || type == Character.ENCLOSING_MARK;
    }

    private static int etendreMarques(String s, int pos) {
        int p = pos;
        while (p < s.length() && estMarque(s, p)) {
            p += Character.charCount(s.codePointAt(p));
        }
        return p;
    }

    private static int ajusterDebut(String s, int deb, int limiteMax) {
        int p = Math.max(0, Math.min(deb, limiteMax));
        if (p == 0) return 0;
        if (Character.isLowSurrogate(s.charAt(p))) p--;
        p = etendreMarques(s, p);
        if (p > limiteMax) p = limiteMax;
        if (p > 0 && !Character.isWhitespace(s.charAt(p - 1))) {
            int limite = Math.min(limiteMax, p + 16);
            for (int i = p; i < limite; i++) {
                if (Character.isWhitespace(s.charAt(i))) {
                    int apres = i + 1;
                    while (apres < limiteMax && Character.isWhitespace(s.charAt(apres))) apres++;
                    return apres <= limiteMax ? apres : p;
                }
            }
        }
        return p;
    }

    private static int ajusterFin(String s, int fin, int limiteMin) {
        int len = s.length();
        int p = Math.min(len, Math.max(fin, limiteMin));
        if (p >= len) return len;
        if (Character.isLowSurrogate(s.charAt(p))) p++;
        p = etendreMarques(s, p);
        if (p >= len) return len;
        if (!Character.isWhitespace(s.charAt(p))) {
            int borne = Math.max(limiteMin, p - 16);
            for (int i = p; i > borne; i--) {
                if (Character.isWhitespace(s.charAt(i - 1))) {
                    int avant = i - 1;
                    while (avant > limiteMin && Character.isWhitespace(s.charAt(avant - 1))) avant--;
                    return avant >= limiteMin ? avant : p;
                }
            }
        }
        while (p > limiteMin && Character.isWhitespace(s.charAt(p - 1))) p--;
        return p;
    }

    /** Affiche la boîte de dialogue modale de recherche. */
    static void afficher(Context c, Hote hote) {
        if (c == null || hote == null) return;
        if (dialogue != null && dialogue.isShowing()) dialogue.dismiss();

        Dialog d = new Dialog(c, android.R.style.Theme_DeviceDefault_Light_NoActionBar);
        dialogue = d;
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0x00000000));
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }

        FrameLayout fond = new FrameLayout(c);
        fond.setBackgroundColor(0x5517191c);
        fond.setOnClickListener(v -> d.dismiss());

        LinearLayout feuille = creerFeuille(c);
        if (Build.VERSION.SDK_INT >= 35) {
            fond.setOnApplyWindowInsetsListener((v, ins) -> {
                Insets b = ins.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                fond.setPadding(b.left, b.top + Jetons.dp(c, 24), b.right, b.bottom);
                return WindowInsets.CONSUMED;
            });
        } else {
            fond.setPadding(0, Jetons.dp(c, 24), 0, 0);
        }

        // en-tête de la feuille
        LinearLayout tete = new LinearLayout(c);
        tete.setOrientation(LinearLayout.HORIZONTAL);
        tete.setGravity(Gravity.CENTER_VERTICAL);
        tete.setPadding(Jetons.dp(c, 16), Jetons.dp(c, 10), Jetons.dp(c, 8), Jetons.dp(c, 6));
        TextView titre = Vues.titre(c, 18, Jetons.ENCRE);
        titre.setText("Rechercher");
        tete.addView(titre, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        View fermer = Vues.icone(c, R.drawable.ic_fermer, "Fermer la recherche", Jetons.ENCRE2);
        fermer.setOnClickListener(v -> d.dismiss());
        tete.addView(fermer, new LinearLayout.LayoutParams(Jetons.dp(c, 48), Jetons.dp(c, 48)));
        feuille.addView(tete);

        // champ de recherche avec icône loupe et bouton × pour effacer
        LinearLayout barre = new LinearLayout(c);
        barre.setOrientation(LinearLayout.HORIZONTAL);
        barre.setGravity(Gravity.CENTER_VERTICAL);
        barre.setBackground(Vues.forme(c, Jetons.SURFACE, 12, Jetons.FILET));
        LinearLayout.LayoutParams lpBarre = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpBarre.setMargins(Jetons.dp(c, 16), 0, Jetons.dp(c, 16), Jetons.dp(c, 8));

        ImageView loupe = new ImageView(c);
        loupe.setImageResource(R.drawable.ic_recherche);
        loupe.setColorFilter(Jetons.DISCRET);
        LinearLayout.LayoutParams lpLoupe = new LinearLayout.LayoutParams(Jetons.dp(c, 20), Jetons.dp(c, 20));
        lpLoupe.setMargins(Jetons.dp(c, 12), 0, Jetons.dp(c, 8), 0);
        barre.addView(loupe, lpLoupe);

        EditText champ = creerChamp(c);
        barre.addView(champ, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button effacer = creerBoutonEffacer(c);
        barre.addView(effacer, new LinearLayout.LayoutParams(Jetons.dp(c, 48), Jetons.dp(c, 48)));
        feuille.addView(barre, lpBarre);

        TextView statut = Vues.texte(c, 13, Jetons.DISCRET);
        statut.setPadding(Jetons.dp(c, 16), Jetons.dp(c, 2), Jetons.dp(c, 16), Jetons.dp(c, 6));
        feuille.addView(statut);

        Button chargerTout = Vues.lien(c, "Charger tout l'historique local pour élargir la recherche");
        chargerTout.setSingleLine(false);
        chargerTout.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        chargerTout.setVisibility(hote.localEpuise() ? View.GONE : View.VISIBLE);
        feuille.addView(chargerTout, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View filet = new View(c);
        filet.setBackgroundColor(Jetons.FILET);
        feuille.addView(filet, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Jetons.dp(c, 1))));

        List<Agents.Msg> resultats = new ArrayList<>();
        AdaptateurResultats adaptateur = new AdaptateurResultats(c, resultats);
        ListView liste = creerListe(c, adaptateur);
        feuille.addView(liste, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        fond.addView(feuille, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.BOTTOM));

        Handler handler = new Handler(Looper.getMainLooper());
        Runnable executer = () -> mettreAJour(champ, hote, resultats, adaptateur, statut, liste);

        effacer.setOnClickListener(v -> {
            handler.removeCallbacks(executer);
            champ.setText("");
            derniereRequete = "";
            effacer.setVisibility(View.GONE);
            executer.run();
        });

        chargerTout.setOnClickListener(v -> {
            Vues.activer(chargerTout, false);
            chargerTout.setText("Chargement de l'historique local…");
            hote.chargerToutLocal(() -> handler.post(() -> {
                if (!d.isShowing()) return;
                chargerTout.setVisibility(hote.localEpuise() ? View.GONE : View.VISIBLE);
                Vues.activer(chargerTout, true);
                chargerTout.setText("Charger tout l'historique local pour élargir la recherche");
                executer.run();
            }));
        });

        liste.setOnItemClickListener((parent, view, position, id) -> {
            Agents.Msg m = adaptateur.getItem(position);
            if (m == null) return;
            d.dismiss();
            hote.allerA(m.id);
        });

        if (!derniereRequete.isEmpty()) {
            champ.setText(derniereRequete);
            champ.setSelection(derniereRequete.length());
            effacer.setVisibility(View.VISIBLE);
        } else {
            effacer.setVisibility(View.GONE);
        }

        champ.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                derniereRequete = s.toString();
                effacer.setVisibility(s.length() > 0 ? View.VISIBLE : View.GONE);
                handler.removeCallbacks(executer);
                handler.postDelayed(executer, DELAI_DEBOUNCE_MS);
            }
        });

        champ.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                handler.removeCallbacks(executer);
                executer.run();
                masquerClavier(c, champ);
                return true;
            }
            return false;
        });

        executer.run();

        d.setContentView(fond);
        d.setOnDismissListener(di -> {
            handler.removeCallbacksAndMessages(null);
            if (dialogue == d) dialogue = null;
        });
        d.show();
        champ.requestFocus();
        animerEntree(c, fond, feuille);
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

    private static EditText creerChamp(Context c) {
        EditText champ = new EditText(c);
        champ.setBackground(null);
        champ.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        champ.setTextColor(Jetons.ENCRE);
        champ.setHintTextColor(Jetons.DISCRET);
        champ.setHint("Rechercher un message, un sujet, un fichier…");
        champ.setTypeface(Vues.NORMAL);
        champ.setSingleLine(true);
        champ.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        champ.setMinHeight(Jetons.dp(c, 48));
        champ.setPadding(0, Jetons.dp(c, 10), 0, Jetons.dp(c, 10));
        return champ;
    }

    private static Button creerBoutonEffacer(Context c) {
        Button b = new Button(c);
        b.setText("×");
        b.setAllCaps(false);
        b.setTypeface(Vues.MOYEN);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        b.setTextColor(Jetons.ENCRE2);
        b.setStateListAnimator(null);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(0, 0, 0, 0);
        b.setGravity(Gravity.CENTER);
        b.setContentDescription("Effacer la recherche");
        b.setBackground(Vues.touchable(c, 0, 24, 0));
        return b;
    }

    private static ListView creerListe(Context c, AdaptateurResultats adaptateur) {
        ListView liste = new ListView(c);
        liste.setAdapter(adaptateur);
        liste.setDivider(new ColorDrawable(Jetons.FILET));
        liste.setDividerHeight(Math.max(1, Jetons.dp(c, 1)));
        liste.setClipToPadding(false);
        liste.setPadding(0, 0, 0, Jetons.dp(c, 16));
        return liste;
    }

    private static void mettreAJour(EditText champ, Hote hote, List<Agents.Msg> resultats,
                                    AdaptateurResultats adaptateur, TextView statut, ListView liste) {
        String brute = champ.getText().toString();
        derniereRequete = brute;
        String propre = brute.trim();
        resultats.clear();
        if (Agents.longueur(propre) < 2) {
            adaptateur.definirRequeteNorm("");
            statut.setText("Tape au moins 2 caractères");
            statut.setTextColor(Jetons.DISCRET);
            adaptateur.notifyDataSetChanged();
            return;
        }
        String requeteNorm = Agents.sansAccents(propre);
        adaptateur.definirRequeteNorm(requeteNorm);
        List<Agents.Msg> trouves = chercher(hote.messages(), propre, LIMITE_RESULTATS);
        resultats.addAll(trouves);
        if (trouves.isEmpty()) {
            statut.setText("Aucun résultat pour « " + propre + " »");
            statut.setTextColor(Jetons.DISCRET);
        } else if (trouves.size() >= LIMITE_RESULTATS) {
            statut.setText(LIMITE_RESULTATS + " premiers résultats");
            statut.setTextColor(Jetons.VERT);
        } else {
            statut.setText(trouves.size() + (trouves.size() > 1 ? " résultats" : " résultat"));
            statut.setTextColor(Jetons.ENCRE2);
        }
        adaptateur.notifyDataSetChanged();
        if (!trouves.isEmpty()) liste.setSelection(0);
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

    private static void masquerClavier(Context c, View v) {
        InputMethodManager imm = (InputMethodManager) c.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
    }

    private static final class AdaptateurResultats extends BaseAdapter {
        private final Context c;
        private final List<Agents.Msg> elements;
        private String requeteNorm = "";

        AdaptateurResultats(Context c, List<Agents.Msg> elements) {
            this.c = c;
            this.elements = elements;
        }

        void definirRequeteNorm(String norm) {
            this.requeteNorm = norm != null ? norm : "";
        }

        @Override
        public int getCount() {
            return elements.size();
        }

        @Override
        public Agents.Msg getItem(int position) {
            return position >= 0 && position < elements.size() ? elements.get(position) : null;
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            LigneVue vue;
            LinearLayout ligne;
            if (convertView instanceof LinearLayout && convertView.getTag() instanceof LigneVue) {
                ligne = (LinearLayout) convertView;
                vue = (LigneVue) convertView.getTag();
            } else {
                ligne = new LinearLayout(c);
                ligne.setOrientation(LinearLayout.VERTICAL);
                ligne.setPadding(Jetons.dp(c, 16), Jetons.dp(c, 12), Jetons.dp(c, 16), Jetons.dp(c, 12));
                ligne.setMinimumHeight(Jetons.dp(c, 48));

                TextView entete = Vues.texte(c, 12, Jetons.DISCRET);
                entete.setMaxLines(2);
                entete.setEllipsize(TextUtils.TruncateAt.END);
                ligne.addView(entete);

                TextView extrait = Vues.texte(c, 14, Jetons.ENCRE);
                Vues.interligne(extrait, 4);
                extrait.setMaxLines(3);
                extrait.setEllipsize(TextUtils.TruncateAt.END);
                extrait.setPadding(0, Jetons.dp(c, 4), 0, 0);
                ligne.addView(extrait);

                vue = new LigneVue(entete, extrait);
                ligne.setTag(vue);
            }

            Agents.Msg m = getItem(position);
            if (m != null) {
                vue.entete.setText(construireEntete(m));
                vue.extrait.setText(construireExtrait(m));
            }
            return ligne;
        }

        private SpannableStringBuilder construireEntete(Agents.Msg m) {
            SpannableStringBuilder sb = new SpannableStringBuilder();
            String nom = m.nom != null && !m.nom.isEmpty() ? m.nom
                    : (m.j != null ? m.j.optString("nom", "") : "");
            if (!nom.isEmpty()) sb.append(nom);
            if (m.sujet != null && !m.sujet.trim().isEmpty()) {
                if (sb.length() > 0) sb.append(" · ");
                sb.append(surligner(m.sujet.trim(), requeteNorm));
            }
            if (sb.length() > 0) sb.append(" · ");
            sb.append(Vues.jour(m.ts));
            return sb;
        }

        private SpannableStringBuilder construireExtrait(Agents.Msg m) {
            String texte = m.corps != null ? m.corps.replace('\r', ' ').replace('\n', ' ').trim() : "";
            if (texte.isEmpty() && m.j != null) texte = m.j.optString("nom", "").trim();
            if (texte.isEmpty() && m.sujet != null) texte = m.sujet.trim();
            if (texte.isEmpty()) return new SpannableStringBuilder("(message sans texte)");
            return surligner(texte, requeteNorm);
        }
    }

    private static final class LigneVue {
        final TextView entete;
        final TextView extrait;

        LigneVue(TextView entete, TextView extrait) {
            this.entete = entete;
            this.extrait = extrait;
        }
    }
}
