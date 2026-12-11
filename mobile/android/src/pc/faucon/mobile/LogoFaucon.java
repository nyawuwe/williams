package pc.faucon.mobile;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.DecelerateInterpolator;

/**
 * Logo vectoriel du faucon dessiné au Canvas selon l'état de la liaison : respiration calme en liaison directe
 * avec le PC, immobile quand seul WhatsApp relie le téléphone au PC, niveaux de gris hors ligne, et battement de
 * l'aile supérieure pendant un rafraîchissement.
 */
final class LogoFaucon extends View {
    enum Etat {
        DIRECT,
        ACTIF,
        HORS_LIGNE,
        RAFRAICHISSEMENT
    }

    private static final float VUE = 32f;
    private static final float MARGE = 1.1f;
    private static final float TAILLE_PAR_DEFAUT_DP = 28f;

    private static final long DUREE_SATURATION_MS = 220L;
    private static final long DUREE_RESPIRATION_MS = 280L;
    private static final long DUREE_BATTEMENT_MS = 180L;

    private static final int COULEUR_FOND = Jetons.VERT;
    private static final int COULEUR_ENCRE = 0xff14211d;
    private static final int COULEUR_IRIS = 0xffe9b949;
    private static final int COULEUR_REFLET = 0xfff4f3ef;

    private final Paint paintFond = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paintEncre = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paintIris = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paintReflet = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ColorMatrix matriceCouleur = new ColorMatrix();

    private final Path cheminCou = new Path();
    private final Path cheminAile = new Path();

    private Etat etat = Etat.ACTIF;
    private Etat etatBoucle;
    private float saturation = 1f;
    private float phase;
    private boolean attache;
    private boolean visible;
    private ValueAnimator animSaturation;
    private ValueAnimator animBoucle;

    LogoFaucon(Context c) {
        super(c);
        configurerPeinture(paintFond, COULEUR_FOND);
        configurerPeinture(paintEncre, COULEUR_ENCRE);
        configurerPeinture(paintIris, COULEUR_IRIS);
        configurerPeinture(paintReflet, COULEUR_REFLET);
        construireChemins();
        majDescription();
    }

    private static void configurerPeinture(Paint p, int couleur) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(couleur);
    }

    private void construireChemins() {
        // Cou : M10.2,21.4 c1.5,3.2 1.8,6.6 0.8,10.6 h4.6 c0.7,-3.8 0.3,-7.3 -1.3,-10.2 Z
        cheminCou.moveTo(10.2f, 21.4f);
        cheminCou.rCubicTo(1.5f, 3.2f, 1.8f, 6.6f, 0.8f, 10.6f);
        cheminCou.rLineTo(4.6f, 0f);
        cheminCou.rCubicTo(0.7f, -3.8f, 0.3f, -7.3f, -1.3f, -10.2f);
        cheminCou.close();

        // Arcade/aile : M3.4,11.8 C10.2,5.8 22,5.2 29.4,10.2 l-0.5,3.2 c-7.1,-2.9 -14.4,-2.7 -20.3,0.4 c-1.9,1 -3.6,2.2 -4.8,3.6 Z
        cheminAile.moveTo(3.4f, 11.8f);
        cheminAile.cubicTo(10.2f, 5.8f, 22f, 5.2f, 29.4f, 10.2f);
        cheminAile.rLineTo(-0.5f, 3.2f);
        cheminAile.rCubicTo(-7.1f, -2.9f, -14.4f, -2.7f, -20.3f, 0.4f);
        cheminAile.rCubicTo(-1.9f, 1f, -3.6f, 2.2f, -4.8f, 3.6f);
        cheminAile.close();
    }

    void definirEtat(Etat nouvelEtat) {
        if (nouvelEtat == null || nouvelEtat == etat) return;
        etat = nouvelEtat;
        majDescription();
        appliquerSaturation(true);
        majBoucle();
        invalidate();
    }

    private void majDescription() {
        switch (etat) {
            case DIRECT:
                setContentDescription("Liaison directe avec le PC");
                break;
            case ACTIF:
                setContentDescription("Liaison par WhatsApp seulement");
                break;
            case HORS_LIGNE:
                setContentDescription("Hors ligne");
                break;
            case RAFRAICHISSEMENT:
                setContentDescription("Rafraîchissement en cours");
                break;
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int defaut = Jetons.dp(getContext(), TAILLE_PAR_DEFAUT_DP);
        setMeasuredDimension(resolveSize(defaut, widthMeasureSpec), resolveSize(defaut, heightMeasureSpec));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attache = true;
        visible = isShown();
        appliquerSaturation(false);
        majBoucle();
    }

    @Override
    public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        visible = isVisible;
        if (!isVisible) {
            annulerSaturation();
            definirSaturation(etat == Etat.HORS_LIGNE ? 0f : 1f);
        }
        majBoucle();
    }

    @Override
    protected void onDetachedFromWindow() {
        attache = false;
        visible = false;
        annulerSaturation();
        annulerBoucle();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float echelle = Math.min(w, h) / (VUE + 2f * MARGE);
        canvas.save();
        canvas.translate((w - VUE * echelle) / 2f, (h - VUE * echelle) / 2f);
        canvas.scale(echelle, echelle);

        float t = Vues.mouvement() ? phase : 0f;
        if (etat == Etat.DIRECT && animBoucle != null) {
            float grandissement = 0.97f + 0.06f * t;
            canvas.scale(grandissement, grandissement, VUE / 2f, VUE / 2f);
        } else if (etat == Etat.RAFRAICHISSEMENT && animBoucle != null) {
            canvas.translate(0f, -0.9f * t);
        }

        // 1. Fond arrondi 0..32, rayon 9
        canvas.drawRoundRect(0f, 0f, VUE, VUE, 9f, 9f, paintFond);

        // 2. Cou
        canvas.drawPath(cheminCou, paintEncre);

        // 3 et 4. Iris et pupille (légère respiration en mode actif)
        float rayonIris = 8.2f;
        float rayonPupille = 6.1f;
        if (etat == Etat.DIRECT && animBoucle != null) {
            rayonIris *= 1f + 0.025f * t;
            rayonPupille *= 1f + 0.045f * t;
        }
        canvas.drawCircle(16.4f, 15.8f, rayonIris, paintIris);
        canvas.drawCircle(16.4f, 15.8f, rayonPupille, paintEncre);

        // 5. Reflet
        canvas.drawCircle(18.9f, 13.2f, 1.8f, paintReflet);

        // 6. Arcade / aile supérieure (battement autour du pivot 16.4, 10.5 en rafraîchissement)
        if (etat == Etat.RAFRAICHISSEMENT && animBoucle != null) {
            canvas.save();
            canvas.translate(16.4f, 10.5f - 0.7f * t);
            canvas.rotate(7f * t);
            canvas.scale(1f + 0.05f * t, 1f - 0.12f * t);
            canvas.translate(-16.4f, -10.5f);
            canvas.drawPath(cheminAile, paintEncre);
            canvas.restore();
        } else {
            canvas.drawPath(cheminAile, paintEncre);
        }

        canvas.restore();
    }

    private void appliquerSaturation(boolean animer) {
        float cible = (etat == Etat.HORS_LIGNE) ? 0f : 1f;
        if (!animer || !attache || !visible || !Vues.mouvement()) {
            annulerSaturation();
            definirSaturation(cible);
            return;
        }
        if (Math.abs(saturation - cible) < 0.001f) {
            annulerSaturation();
            definirSaturation(cible);
            return;
        }
        annulerSaturation();
        ValueAnimator a = ValueAnimator.ofFloat(saturation, cible);
        a.setDuration(DUREE_SATURATION_MS);
        a.setInterpolator(new DecelerateInterpolator());
        a.addUpdateListener(anim -> {
            if (animSaturation != anim) return;
            definirSaturation((float) anim.getAnimatedValue());
        });
        animSaturation = a;
        a.start();
    }

    private void definirSaturation(float s) {
        float borne = Math.max(0f, Math.min(1f, s));
        if (Math.abs(borne - saturation) < 0.0005f) return;
        saturation = borne;
        ColorMatrixColorFilter filtre = null;
        if (saturation < 0.999f) {
            matriceCouleur.setSaturation(saturation);
            filtre = new ColorMatrixColorFilter(matriceCouleur);
        }
        paintFond.setColorFilter(filtre);
        paintEncre.setColorFilter(filtre);
        paintIris.setColorFilter(filtre);
        paintReflet.setColorFilter(filtre);
        invalidate();
    }

    private void majBoucle() {
        boolean doitTourner = attache && visible && Vues.mouvement()
                && (etat == Etat.DIRECT || etat == Etat.RAFRAICHISSEMENT);
        if (!doitTourner) {
            annulerBoucle();
            return;
        }
        if (animBoucle != null && etatBoucle == etat) return;
        annulerBoucle();
        etatBoucle = etat;
        long duree = (etat == Etat.RAFRAICHISSEMENT) ? DUREE_BATTEMENT_MS : DUREE_RESPIRATION_MS;
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(duree);
        a.setRepeatMode(ValueAnimator.REVERSE);
        a.setRepeatCount(ValueAnimator.INFINITE);
        a.setInterpolator(new AccelerateDecelerateInterpolator());
        a.addUpdateListener(anim -> {
            if (animBoucle != anim) return;
            phase = (float) anim.getAnimatedValue();
            invalidate();
        });
        animBoucle = a;
        a.start();
    }

    private void annulerSaturation() {
        if (animSaturation != null) {
            ValueAnimator a = animSaturation;
            animSaturation = null;
            a.cancel();
        }
    }

    private void annulerBoucle() {
        if (animBoucle != null) {
            ValueAnimator a = animBoucle;
            animBoucle = null;
            a.cancel();
        }
        etatBoucle = null;
        if (phase != 0f) {
            phase = 0f;
            invalidate();
        }
    }
}
