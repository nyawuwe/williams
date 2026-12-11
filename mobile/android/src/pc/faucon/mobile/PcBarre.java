package pc.faucon.mobile;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Barre proportionnelle aux bouts arrondis : piste neutre, part remplie dans la couleur donnée. Sans dégradé. */
final class PcBarre extends View {
    private final float partDepart, part;
    private final int couleurDepart, couleurCible, hauteur;
    private final boolean doitAnimer;
    private final Paint piste = new Paint(Paint.ANTI_ALIAS_FLAG), plein = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF cadre = new RectF();
    private float partCourante;
    private int couleurCourante;
    private ValueAnimator anim;
    private boolean animee;

    /** @param part de 0 à 1 (bornée ; NaN vaut 0) */
    PcBarre(Context c, double part, int couleur, int hauteurDp) {
        this(c, 0, couleur, part, couleur, hauteurDp, true);
    }

    /**
     * @param partDepart    fraction de départ (0 à 1)
     * @param couleurDepart couleur de départ
     * @param part          fraction cible (0 à 1 ; NaN vaut 0)
     * @param couleur       couleur cible
     * @param animer        vrai pour animer en 240 ms si le mouvement n'est pas réduit
     */
    PcBarre(Context c, double partDepart, int couleurDepart, double part, int couleur, int hauteurDp, boolean animer) {
        super(c);
        this.partDepart = bornes(partDepart);
        this.part = bornes(part);
        this.couleurDepart = couleurDepart;
        this.couleurCible = couleur;
        hauteur = Jetons.dp(c, hauteurDp);
        piste.setColor(Jetons.FILET);
        doitAnimer = animer && Vues.mouvement()
                && (Math.abs(this.part - this.partDepart) > 0.002f || couleurDepart != couleur);
        if (doitAnimer) {
            partCourante = this.partDepart;
            couleurCourante = couleurDepart;
        } else {
            partCourante = this.part;
            couleurCourante = couleurCible;
        }
        plein.setColor(couleurCourante);
    }

    private static float bornes(double v) {
        return v > 0 ? (float) Math.min(v, 1) : 0f;
    }

    private void demarrerAnimation() {
        final ValueAnimator a = Vues.progression(240);
        a.addUpdateListener(an -> {
            if (anim != a) return;
            float f = (float) an.getAnimatedValue();
            partCourante = partDepart + (part - partDepart) * f;
            couleurCourante = Vues.melangerCouleur(f, couleurDepart, couleurCible);
            plein.setColor(couleurCourante);
            invalidate();
        });
        a.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator an) {
                if (anim != a) return;
                anim = null;
                partCourante = part;
                couleurCourante = couleurCible;
                plein.setColor(couleurCible);
                invalidate();
            }
        });
        anim = a;
        a.start();
    }

    private void arreterAnimation() {
        if (anim != null) {
            ValueAnimator a = anim;
            anim = null;
            a.cancel();
        }
        partCourante = part;
        couleurCourante = couleurCible;
        plein.setColor(couleurCible);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (doitAnimer && !animee) {
            animee = true;
            demarrerAnimation();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        arreterAnimation();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onMeasure(int largeur, int haut) {
        setMeasuredDimension(getDefaultSize(getSuggestedMinimumWidth(), largeur), hauteur);
    }

    @Override
    protected void onDraw(Canvas k) {
        float rayon = hauteur / 2f, l = getWidth();
        cadre.set(0, 0, l, hauteur);
        k.drawRoundRect(cadre, rayon, rayon, piste);
        if (partCourante <= 0) return;
        cadre.right = Math.max(hauteur, l * partCourante);
        k.drawRoundRect(cadre, rayon, rayon, plein);
    }
}
