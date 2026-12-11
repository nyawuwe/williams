package pc.faucon.mobile;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * Briques d'interface communes, toutes bâties sur Jetons : textes en 400 et 500, boutons et pastilles de 48 dp,
 * fonds pleins sans ombre ni dégradé ; puis les formats d'heure, d'âge, de durée et de taille.
 */
final class Vues {
    private Vues() {}

    static final Typeface NORMAL = Typeface.create("sans-serif", Typeface.NORMAL);
    static final Typeface MOYEN = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    /** Onde du toucher : l'encre à 16 %, ni lueur ni couleur. */
    private static final int ONDE = 0x2917191c;
    private static final String[] JOURS = {"", "dim.", "lun.", "mar.", "mer.", "jeu.", "ven.", "sam."};
    private static final ThreadLocal<SimpleDateFormat> FORMAT_HEURE =
            ThreadLocal.withInitial(() -> new SimpleDateFormat("HH:mm", Locale.FRANCE));
    private static final ThreadLocal<SimpleDateFormat> FORMAT_DATE =
            ThreadLocal.withInitial(() -> new SimpleDateFormat("EEEE d MMMM", Locale.FRANCE));
    private static final ThreadLocal<SimpleDateFormat> FORMAT_PRECISE =
            ThreadLocal.withInitial(() -> new SimpleDateFormat("EEEE d MMMM yyyy 'à' HH:mm:ss", Locale.FRANCE));
    private static final ThreadLocal<Calendar> CAL_MSG = ThreadLocal.withInitial(Calendar::getInstance);
    private static final ThreadLocal<Calendar> CAL_COURANT = ThreadLocal.withInitial(Calendar::getInstance);
    private static final ArgbEvaluator EVAL_COULEUR = new ArgbEvaluator();

    static TextView texte(Context c, float sp, int couleur) {
        TextView t = new TextView(c);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(couleur);
        t.setTypeface(NORMAL);
        return t;
    }

    static TextView titre(Context c, float sp, int couleur) {
        TextView t = texte(c, sp, couleur);
        t.setTypeface(MOYEN);
        return t;
    }

    /** Interligne de lecture : la taille plus un tiers, arrondie à la grille. */
    static void interligne(TextView t, float sp) {
        t.setLineSpacing(Jetons.sp(t.getContext(), sp), 1f);
    }

    static GradientDrawable forme(Context c, int fond, float rayon, int trait) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fond);
        g.setCornerRadius(Jetons.dp(c, rayon));
        if (trait != 0) g.setStroke(Math.max(1, Jetons.dp(c, 1)), trait);
        return g;
    }

    static Drawable touchable(Context c, int fond, float rayon, int trait) {
        return new RippleDrawable(ColorStateList.valueOf(ONDE), forme(c, fond, rayon, trait), forme(c, 0xffffffff, rayon, 0));
    }

    /** Bouton de 48 dp : plein vert pour l'action principale, contour de filet sinon. */
    static Button bouton(Context c, String libelle, boolean principal) {
        Button b = new Button(c);
        b.setText(libelle);
        b.setAllCaps(false);
        b.setTypeface(MOYEN);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setStateListAnimator(null);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(Jetons.dp(c, 48));
        b.setMinimumHeight(Jetons.dp(c, 48));
        b.setPadding(Jetons.dp(c, 16), 0, Jetons.dp(c, 16), 0);
        b.setGravity(Gravity.CENTER);
        b.setTextColor(principal ? Jetons.PAGE : Jetons.ENCRE);
        b.setBackground(touchable(c, principal ? Jetons.VERT : Jetons.PAGE, 10, principal ? 0 : Jetons.FILET));
        return b;
    }

    /** Bouton sans fond (lien d'action) : texte vert, cible de 48 dp. */
    static Button lien(Context c, String libelle) {
        Button b = bouton(c, libelle, false);
        b.setTextColor(Jetons.VERT);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setBackground(touchable(c, 0, 8, 0));
        return b;
    }

    /** Un bouton éteint garde sa place et se lit encore ; il ne répond plus. */
    static void activer(View b, boolean oui) {
        b.setEnabled(oui);
        b.setAlpha(oui ? 1f : 0.5f);
    }

    /** Pastille de filtre ou de destinataire : 40 dp dessinés dans une cible de 48 dp. */
    static Button pastille(Context c, String libelle) {
        Button b = new Button(c);
        b.setText(libelle);
        b.setAllCaps(false);
        b.setStateListAnimator(null);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(Jetons.dp(c, 48));
        b.setMinimumHeight(Jetons.dp(c, 48));
        b.setPadding(Jetons.dp(c, 12), 0, Jetons.dp(c, 12), 0);
        b.setGravity(Gravity.CENTER);
        choisir(b, false);
        return b;
    }

    static void choisir(Button b, boolean oui) {
        Context c = b.getContext();
        int marge = Jetons.dp(c, 4);
        b.setSelected(oui);
        b.setTextColor(oui ? Jetons.VERT : Jetons.ENCRE2);
        b.setTypeface(oui ? MOYEN : NORMAL);
        // un InsetDrawable impose ses marges comme remplissage de la vue : on rend celui de la pastille après coup
        int g = b.getPaddingLeft(), h = b.getPaddingTop(), d = b.getPaddingRight(), bas = b.getPaddingBottom();
        b.setBackground(new InsetDrawable(touchable(c, oui ? Jetons.VERT_DOUX : Jetons.PAGE, 8,
                oui ? Jetons.VERT : Jetons.FILET), 0, marge, 0, marge));
        b.setPadding(g, h, d, bas);
    }

    /** Bouton d'icône de 48 dp : sa description dit le geste, puisqu'il n'a pas de texte. */
    static ImageButton icone(Context c, int dessin, String description, int teinte) {
        ImageButton b = new ImageButton(c);
        b.setImageResource(dessin);
        b.setImageTintList(ColorStateList.valueOf(teinte));
        b.setScaleType(ImageView.ScaleType.CENTER);
        b.setContentDescription(description);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(ONDE), null, null));
        b.setPadding(0, 0, 0, 0);
        return b;
    }

    static void dire(Context c, String message) {
        Toast.makeText(c, message, Toast.LENGTH_LONG).show();
    }

    /** Mouvement réduit : l'échelle des animations à zéro dans les réglages du téléphone. */
    static boolean mouvement() {
        return ValueAnimator.areAnimatorsEnabled();
    }

    /** Animateur de progression de 0 à 1 avec décélération. */
    static ValueAnimator progression(long dureeMs) {
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(dureeMs);
        a.setInterpolator(new DecelerateInterpolator());
        return a;
    }

    /** Interpole deux couleurs, en passant par ATTENTION entre VERT et CRITIQUE. */
    static int melangerCouleur(float fraction, int depart, int cible) {
        if (depart == cible) return cible;
        float t = Math.max(0f, Math.min(1f, fraction));
        if ((depart == Jetons.VERT && cible == Jetons.CRITIQUE)
                || (depart == Jetons.CRITIQUE && cible == Jetons.VERT)) {
            return t < 0.5f
                    ? (Integer) EVAL_COULEUR.evaluate(t * 2f, depart, Jetons.ATTENTION)
                    : (Integer) EVAL_COULEUR.evaluate((t - 0.5f) * 2f, Jetons.ATTENTION, cible);
        }
        return (Integer) EVAL_COULEUR.evaluate(t, depart, cible);
    }

    /** L'entrée unique et courte d'un élément nouveau (180 ms), rien en mouvement réduit. */
    static void entree(View v) {
        repos(v);
        if (!mouvement()) return;
        v.setAlpha(0f);
        v.setTranslationY(Jetons.dp(v.getContext(), 4));
        v.animate().alpha(1f).translationY(0f).setDuration(180).setInterpolator(new DecelerateInterpolator()).start();
    }

    /** Glissement doux d'une nouvelle bulle dans le fil (200 ms), rien en mouvement réduit. */
    static void glisserMessage(View v) {
        repos(v);
        if (!mouvement()) return;
        v.setAlpha(0f);
        v.setTranslationY(Jetons.dp(v.getContext(), 16));
        v.animate().alpha(1f).translationY(0f).setDuration(200).setInterpolator(new DecelerateInterpolator()).start();
    }

    static void repos(View v) {
        v.animate().cancel();
        v.setAlpha(1f);
        v.setTranslationX(0f);
        v.setTranslationY(0f);
    }

    // ---------------------------------------------------------------- formats

    static String heure(long ms) {
        return FORMAT_HEURE.get().format(new Date(ms));
    }

    /** 07:04, hier 07:04, ou jeu. 26/11 07:04. */
    static String jour(long ms) {
        Calendar c = CAL_MSG.get(), h = CAL_COURANT.get();
        c.setTimeInMillis(ms);
        h.setTimeInMillis(System.currentTimeMillis());
        String hm = heure(ms);
        if (memeJour(c, h)) return hm;
        h.add(Calendar.DAY_OF_YEAR, -1);
        if (memeJour(c, h)) return "hier " + hm;
        return String.format(Locale.FRANCE, "%s %02d/%02d %s", JOURS[c.get(Calendar.DAY_OF_WEEK)],
                c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.MONTH) + 1, hm);
    }

    /** Aujourd'hui, Hier, ou jeu. 26/11 (avec l'année si elle diffère). */
    static String jourSansHeure(long ms) {
        Calendar c = CAL_MSG.get(), h = CAL_COURANT.get();
        c.setTimeInMillis(ms);
        h.setTimeInMillis(System.currentTimeMillis());
        if (memeJour(c, h)) return "Aujourd'hui";
        int annee = h.get(Calendar.YEAR);
        h.add(Calendar.DAY_OF_YEAR, -1);
        if (memeJour(c, h)) return "Hier";
        if (c.get(Calendar.YEAR) != annee) {
            return String.format(Locale.FRANCE, "%s %02d/%02d/%04d", JOURS[c.get(Calendar.DAY_OF_WEEK)],
                    c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.MONTH) + 1, c.get(Calendar.YEAR));
        }
        return String.format(Locale.FRANCE, "%s %02d/%02d", JOURS[c.get(Calendar.DAY_OF_WEEK)],
                c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.MONTH) + 1);
    }

    /** jeudi 28 novembre */
    static String date(long ms) {
        return FORMAT_DATE.get().format(new Date(ms));
    }

    /** jeudi 28 novembre 2026 à 14:32:08 */
    static String datePrecise(long ms) {
        return FORMAT_PRECISE.get().format(new Date(ms));
    }

    /** Même calcul que l'application HTML (application.py) : à l'instant, il y a 12 min, il y a 2 h 5 min. */
    static String depuis(long ms) {
        long s = Math.max(0, (System.currentTimeMillis() - ms) / 1000), m = Math.round(s / 60.0);
        if (s < 90) return "à l'instant";
        if (m < 60) return "il y a " + m + " min";
        if (m < 1440) return "il y a " + m / 60 + " h" + (m % 60 != 0 ? " " + m % 60 + " min" : "");
        return "il y a " + m / 1440 + " j";
    }

    static String duree(long secondes) {
        return String.format(Locale.FRANCE, "%d:%02d", secondes / 60, secondes % 60);
    }

    static String taille(long octets) {
        if (octets < 1024) return octets + (octets > 1 ? " octets" : " octet");
        if (octets < 1024 * 1024) return Math.round(octets / 1024.0) + " ko";
        return String.format(Locale.FRANCE, "%.1f Mo", octets / 1048576.0);
    }

    private static boolean memeJour(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }
}
