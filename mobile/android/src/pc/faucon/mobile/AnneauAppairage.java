package pc.faucon.mobile;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.os.Build;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;

/**
 * Cadre circulaire d'appairage : affiche le compte à rebours autour du code,
 * puis une coche animée quand la liaison avec WhatsApp réussit.
 */
final class AnneauAppairage extends FrameLayout {
    private static final int DIAMETRE_DP = 216;
    private static final long SEUIL_ATTENTION_MS = 25_000L;
    private static final long DUREE_PALIER_MS = 250L;
    private static final long DUREE_FONDU_MS = 150L;
    private static final long DUREE_REMPLISSAGE_MS = 160L;
    private static final long DELAI_COCHE_MS = 80L;
    private static final long DUREE_COCHE_MS = 260L;
    private static final long DUREE_TOTALE_SUCCES_MS = 360L;

    private final Paint fondPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pistePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cochePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF zoneArc = new RectF();
    private final Path cheminCoche = new Path();
    private final Path cheminPartiel = new Path();
    private final PathMeasure mesureCoche = new PathMeasure();

    private float centreX, centreY, rayon;
    private float progression = 1f;
    private float cocheProgression;
    private boolean decompteInitialise;
    private boolean alerte;
    private boolean enSucces;
    private ValueAnimator animProgression;
    private ValueAnimator animCoche;
    private Runnable finSucces;

    AnneauAppairage(Context c) {
        super(c);
        setWillNotDraw(false);

        fondPaint.setStyle(Paint.Style.FILL);
        fondPaint.setColor(Jetons.PAGE);

        float epaisseurPiste = dpf(4f);
        pistePaint.setStyle(Paint.Style.STROKE);
        pistePaint.setStrokeWidth(epaisseurPiste);
        pistePaint.setColor(Jetons.FILET);

        arcPaint.setStyle(Paint.Style.STROKE);
        arcPaint.setStrokeWidth(epaisseurPiste);
        arcPaint.setStrokeCap(Paint.Cap.ROUND);
        arcPaint.setColor(Jetons.VERT);

        cochePaint.setStyle(Paint.Style.STROKE);
        cochePaint.setStrokeWidth(dpf(4.5f));
        cochePaint.setStrokeCap(Paint.Cap.ROUND);
        cochePaint.setStrokeJoin(Paint.Join.ROUND);
        cochePaint.setColor(Jetons.VERT);
    }

    private float dpf(float dp) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, getResources().getDisplayMetrics());
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int cible = Jetons.dp(getContext(), DIAMETRE_DP);
        int w = resolveSize(cible, widthMeasureSpec);
        int h = resolveSize(cible, heightMeasureSpec);
        int cote = Math.min(w, h);
        super.onMeasure(
                MeasureSpec.makeMeasureSpec(cote, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(cote, MeasureSpec.EXACTLY));
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        int cote = Math.min(w, h);
        centreX = w / 2f;
        centreY = h / 2f;
        rayon = Math.max(0f, cote / 2f - dpf(4f));
        zoneArc.set(centreX - rayon, centreY - rayon, centreX + rayon, centreY + rayon);
        construireCoche();
    }

    private void construireCoche() {
        cheminCoche.reset();
        float u = rayon * 0.28f;
        cheminCoche.moveTo(centreX - u * 0.95f, centreY + u * 0.05f);
        cheminCoche.lineTo(centreX - u * 0.20f, centreY + u * 0.75f);
        cheminCoche.lineTo(centreX + u * 1.05f, centreY - u * 0.65f);
        mesureCoche.setPath(cheminCoche, false);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (rayon <= 0f) return;
        float rayonFond = rayon + pistePaint.getStrokeWidth() / 2f;
        canvas.drawCircle(centreX, centreY, rayonFond, fondPaint);
        canvas.drawCircle(centreX, centreY, rayon, pistePaint);
        if (progression > 0f) {
            arcPaint.setColor(alerte ? Jetons.ATTENTION : Jetons.VERT);
            canvas.drawArc(zoneArc, -90f, 360f * progression, false, arcPaint);
        }
        if (enSucces && cocheProgression > 0f) {
            float longueur = mesureCoche.getLength();
            if (longueur > 0f) {
                cheminPartiel.reset();
                mesureCoche.getSegment(0f, longueur * cocheProgression, cheminPartiel, true);
                canvas.drawPath(cheminPartiel, cochePaint);
            }
        }
    }

    void definirDecompte(long resteMs, long totalMs) {
        if (enSucces) return;
        float cible = totalMs > 0 ? Math.max(0f, Math.min(1f, (float) resteMs / totalMs)) : 0f;
        alerte = resteMs > 0 && resteMs < SEUIL_ATTENTION_MS;
        if (!decompteInitialise || !Vues.mouvement()) {
            annulerAnimProgression();
            progression = cible;
            decompteInitialise = true;
            invalidate();
            return;
        }
        if (Math.abs(progression - cible) < 0.0005f) {
            invalidate();
            return;
        }
        annulerAnimProgression();
        animProgression = ValueAnimator.ofFloat(progression, cible);
        animProgression.setDuration(DUREE_PALIER_MS);
        animProgression.setInterpolator(new DecelerateInterpolator());
        animProgression.addUpdateListener(a -> {
            progression = (float) a.getAnimatedValue();
            invalidate();
        });
        animProgression.start();
    }

    void reinitialiser() {
        annulerAnimations();
        progression = 1f;
        cocheProgression = 0f;
        decompteInitialise = false;
        alerte = false;
        enSucces = false;
        restaurerEnfants();
        invalidate();
    }

    boolean estEnSucces() {
        return enSucces;
    }

    void montrerSucces(Runnable apres) {
        if (enSucces) return;
        enSucces = true;
        annulerAnimations();
        if (!Vues.mouvement()) {
            progression = 1f;
            alerte = false;
            cocheProgression = 1f;
            invalidate();
            if (apres != null) apres.run();
            return;
        }
        performHapticFeedback(Build.VERSION.SDK_INT >= 30
                ? HapticFeedbackConstants.CONFIRM
                : HapticFeedbackConstants.VIRTUAL_KEY);

        alerte = false;
        cocheProgression = 0f;

        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            v.animate().cancel();
            v.animate()
                    .alpha(0f)
                    .setDuration(DUREE_FONDU_MS)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
        }

        animProgression = ValueAnimator.ofFloat(progression, 1f);
        animProgression.setDuration(DUREE_REMPLISSAGE_MS);
        animProgression.setInterpolator(new DecelerateInterpolator());
        animProgression.addUpdateListener(a -> {
            progression = (float) a.getAnimatedValue();
            invalidate();
        });
        animProgression.start();

        animCoche = ValueAnimator.ofFloat(0f, 1f);
        animCoche.setStartDelay(DELAI_COCHE_MS);
        animCoche.setDuration(DUREE_COCHE_MS);
        animCoche.setInterpolator(new DecelerateInterpolator());
        animCoche.addUpdateListener(a -> {
            cocheProgression = (float) a.getAnimatedValue();
            invalidate();
        });
        animCoche.start();

        if (apres != null) {
            finSucces = () -> {
                finSucces = null;
                apres.run();
            };
            postDelayed(finSucces, DUREE_TOTALE_SUCCES_MS);
        }
    }

    private void restaurerEnfants() {
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            v.animate().cancel();
            v.setAlpha(1f);
        }
    }

    private void annulerAnimProgression() {
        if (animProgression != null) {
            animProgression.cancel();
            animProgression = null;
        }
    }

    private void annulerAnimations() {
        annulerAnimProgression();
        if (animCoche != null) {
            animCoche.cancel();
            animCoche = null;
        }
        if (finSucces != null) {
            removeCallbacks(finSucces);
            finSucces = null;
        }
        for (int i = 0; i < getChildCount(); i++) {
            getChildAt(i).animate().cancel();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        annulerAnimations();
        super.onDetachedFromWindow();
    }
}
