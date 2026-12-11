package pc.faucon.mobile;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewParent;
import android.view.animation.DecelerateInterpolator;
import android.widget.ListView;

import java.util.function.Predicate;

/**
 * Liste des messages avec glissement vers la droite pour citer un message, comme dans WhatsApp.
 */
final class ListeMessages extends ListView {
    interface SurCiter {
        void citer(Agents.Msg m);
    }

    private final Predicate<Agents.Msg> estCitable;
    private final SurCiter surCiter;
    private final int touchSlop, seuil, maxDecalage;
    private final float densite, rayonBase;
    private final Paint fondBadge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint flechePeinture = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path flechePath = new Path();

    private int pointerId = MotionEvent.INVALID_POINTER_ID;
    private float downX, downY, dernierDx, dernierDy, decalage;
    private boolean glissement, ignore, seuilAtteint;
    private View cibleVue, vueAnimee;
    private Agents.Msg cibleMsg;
    private ValueAnimator retour;

    ListeMessages(Context c, Predicate<Agents.Msg> estCitable, SurCiter surCiter) {
        super(c);
        this.estCitable = estCitable;
        this.surCiter = surCiter;
        touchSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        seuil = Jetons.dp(c, 56);
        maxDecalage = Jetons.dp(c, 84);
        densite = c.getResources().getDisplayMetrics().density;
        rayonBase = 16f * densite;

        fondBadge.setStyle(Paint.Style.FILL);
        fondBadge.setColor(Jetons.VERT_DOUX);

        flechePeinture.setStyle(Paint.Style.STROKE);
        flechePeinture.setColor(Jetons.VERT);
        flechePeinture.setStrokeWidth(1.9f);
        flechePeinture.setStrokeCap(Paint.Cap.ROUND);
        flechePeinture.setStrokeJoin(Paint.Join.ROUND);

        flechePath.moveTo(-1.5f, -5f);
        flechePath.lineTo(-6f, -1f);
        flechePath.lineTo(-1.5f, 3f);
        flechePath.moveTo(-5.5f, -1f);
        flechePath.lineTo(1.5f, -1f);
        flechePath.quadTo(6f, -1f, 6f, 5f);
    }

    @Override
    protected void onDetachedFromWindow() {
        annulerRetour();
        reinitialiser();
        super.onDetachedFromWindow();
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            debuterSuivi(ev);
            return super.onInterceptTouchEvent(ev);
        }
        if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP) {
            if (!glissement) reinitialiser();
            return super.onInterceptTouchEvent(ev);
        }
        if (glissement) return true;
        if (ignore || cibleVue == null) return super.onInterceptTouchEvent(ev);

        if (action == MotionEvent.ACTION_POINTER_UP) {
            gererPointeurLeve(ev);
            return super.onInterceptTouchEvent(ev);
        }
        if (action == MotionEvent.ACTION_MOVE) {
            int idx = ev.findPointerIndex(pointerId);
            if (idx < 0) {
                abandonner();
                return super.onInterceptTouchEvent(ev);
            }
            float dx = ev.getX(idx) - downX;
            float dy = ev.getY(idx) - downY;
            if (estGesteConcurrent(dx, dy)) {
                abandonner();
                return super.onInterceptTouchEvent(ev);
            }
            if (peutDemarrerGlissement(dx, dy)) {
                demarrerGlissement(ev, dx);
                return true;
            }
        }
        return super.onInterceptTouchEvent(ev);
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        int action = ev.getActionMasked();
        if (glissement) {
            switch (action) {
                case MotionEvent.ACTION_POINTER_DOWN: {
                    int idx = ev.getActionIndex();
                    if (pointerId == MotionEvent.INVALID_POINTER_ID && idx >= 0) {
                        pointerId = ev.getPointerId(idx);
                        downX = ev.getX(idx) - dernierDx;
                        downY = ev.getY(idx) - dernierDy;
                    }
                    return true;
                }
                case MotionEvent.ACTION_POINTER_UP:
                    gererPointeurLeve(ev);
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    if (pointerId == MotionEvent.INVALID_POINTER_ID) return true;
                    int idx = ev.findPointerIndex(pointerId);
                    if (idx < 0) return true;
                    float dx = ev.getX(idx) - downX;
                    dernierDx = dx;
                    dernierDy = ev.getY(idx) - downY;
                    appliquerDecalage(calculerDecalage(dx), true);
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    terminerGlissement(true);
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    terminerGlissement(false);
                    return true;
                default:
                    return true;
            }
        }

        if (action == MotionEvent.ACTION_DOWN && pointerId == MotionEvent.INVALID_POINTER_ID && !ignore) {
            debuterSuivi(ev);
        }
        if (ignore || cibleVue == null) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) reinitialiser();
            return super.onTouchEvent(ev);
        }

        switch (action) {
            case MotionEvent.ACTION_POINTER_UP:
                gererPointeurLeve(ev);
                break;
            case MotionEvent.ACTION_MOVE: {
                int idx = ev.findPointerIndex(pointerId);
                if (idx < 0) {
                    abandonner();
                    break;
                }
                float dx = ev.getX(idx) - downX;
                float dy = ev.getY(idx) - downY;
                if (estGesteConcurrent(dx, dy)) {
                    abandonner();
                    break;
                }
                if (peutDemarrerGlissement(dx, dy)) {
                    demarrerGlissement(ev, dx);
                    return true;
                }
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                reinitialiser();
                break;
            default:
                break;
        }
        return super.onTouchEvent(ev);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        if (vueAnimee == null || decalage <= 0.5f || vueAnimee.getParent() != this) return;

        float prog = Math.min(1f, decalage / seuil);
        int alpha = Math.round(255f * prog);
        float echelle = decalage >= seuil ? 1.12f : (0.85f + 0.15f * prog);
        if (!Vues.mouvement()) echelle = decalage >= seuil ? 1.08f : 1f;

        float cx = decalage * 0.5f;
        float cy = (vueAnimee.getTop() + vueAnimee.getBottom()) * 0.5f;

        fondBadge.setAlpha(alpha);
        canvas.drawCircle(cx, cy, rayonBase * echelle, fondBadge);

        flechePeinture.setAlpha(alpha);
        canvas.save();
        canvas.translate(cx, cy);
        float facteur = densite * echelle;
        canvas.scale(facteur, facteur);
        canvas.drawPath(flechePath, flechePeinture);
        canvas.restore();
    }

    private void debuterSuivi(MotionEvent ev) {
        annulerRetour();
        reinitialiser();
        int pos = pointToPosition((int) ev.getX(), (int) ev.getY());
        if (pos == INVALID_POSITION) {
            ignore = true;
            return;
        }
        Object item = getItemAtPosition(pos);
        if (!(item instanceof Agents.Msg)) {
            ignore = true;
            return;
        }
        Agents.Msg m = (Agents.Msg) item;
        if (m.j.optBoolean("supprime", false) || (estCitable != null && !estCitable.test(m))) {
            ignore = true;
            return;
        }
        int idx = pos - getFirstVisiblePosition();
        View v = idx >= 0 && idx < getChildCount() ? getChildAt(idx) : null;
        if (v == null) {
            ignore = true;
            return;
        }
        pointerId = ev.getPointerId(0);
        downX = ev.getX();
        downY = ev.getY();
        cibleVue = v;
        cibleMsg = m;
    }

    private boolean estGesteConcurrent(float dx, float dy) {
        return (Math.abs(dy) > touchSlop && Math.abs(dy) > Math.abs(dx))
                || (dx < -touchSlop && Math.abs(dx) > Math.abs(dy));
    }

    private boolean peutDemarrerGlissement(float dx, float dy) {
        return dx > touchSlop && dx > Math.abs(dy) * 1.25f;
    }

    private void demarrerGlissement(MotionEvent ev, float dx) {
        glissement = true;
        vueAnimee = cibleVue;
        dernierDx = dx;
        dernierDy = 0f;
        ViewParent p = getParent();
        if (p != null) p.requestDisallowInterceptTouchEvent(true);
        MotionEvent annule = MotionEvent.obtain(ev);
        annule.setAction(MotionEvent.ACTION_CANCEL);
        super.onTouchEvent(annule);
        annule.recycle();
        appliquerDecalage(calculerDecalage(dx), true);
    }

    private float calculerDecalage(float dx) {
        return Math.max(0f, Math.min(maxDecalage, dx * 0.65f));
    }

    private void appliquerDecalage(float valeur, boolean haptique) {
        decalage = valeur;
        if (vueAnimee != null) vueAnimee.setTranslationX(valeur);
        invalidate();
        if (haptique) {
            boolean atteint = valeur >= seuil;
            if (atteint != seuilAtteint) {
                seuilAtteint = atteint;
                if (seuilAtteint) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
        }
    }

    private void terminerGlissement(boolean autoriserCitation) {
        boolean declencher = autoriserCitation && decalage >= seuil;
        Agents.Msg msg = cibleMsg;
        View vue = vueAnimee;
        float depart = decalage;
        reinitialiser();
        ramener(vue, depart);
        if (declencher && msg != null && surCiter != null) {
            surCiter.citer(msg);
        }
    }

    private void ramener(View vue, float depart) {
        annulerRetour();
        if (vue == null || depart <= 0f || !Vues.mouvement()) {
            if (vue != null) vue.setTranslationX(0f);
            vueAnimee = null;
            decalage = 0f;
            invalidate();
            return;
        }
        vueAnimee = vue;
        ValueAnimator anim = ValueAnimator.ofFloat(depart, 0f);
        anim.setDuration(180);
        anim.setInterpolator(new DecelerateInterpolator());
        anim.addUpdateListener(a -> {
            if (retour != a) return;
            if (vueAnimee == null || vueAnimee.getParent() != this) {
                annulerRetour();
                return;
            }
            appliquerDecalage((float) a.getAnimatedValue(), false);
        });
        anim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (retour == animation) {
                    retour = null;
                    if (vueAnimee != null) vueAnimee.setTranslationX(0f);
                    vueAnimee = null;
                    decalage = 0f;
                    invalidate();
                }
            }
        });
        retour = anim;
        anim.start();
    }

    private void annulerRetour() {
        if (retour != null) {
            ValueAnimator a = retour;
            retour = null;
            a.cancel();
        }
        if (vueAnimee != null) {
            vueAnimee.setTranslationX(0f);
            vueAnimee = null;
        }
        decalage = 0f;
        invalidate();
    }

    private void gererPointeurLeve(MotionEvent ev) {
        int indexLeve = ev.getActionIndex();
        if (ev.getPointerId(indexLeve) != pointerId) return;
        int nouvelIndex = indexLeve == 0 ? 1 : 0;
        if (nouvelIndex < ev.getPointerCount()) {
            pointerId = ev.getPointerId(nouvelIndex);
            downX = ev.getX(nouvelIndex) - (glissement ? dernierDx : 0f);
            downY = ev.getY(nouvelIndex) - (glissement ? dernierDy : 0f);
        } else {
            pointerId = MotionEvent.INVALID_POINTER_ID;
        }
    }

    private void abandonner() {
        ignore = true;
        cibleVue = null;
        cibleMsg = null;
    }

    private void reinitialiser() {
        glissement = false;
        ignore = false;
        seuilAtteint = false;
        pointerId = MotionEvent.INVALID_POINTER_ID;
        dernierDx = 0f;
        dernierDy = 0f;
        cibleVue = null;
        cibleMsg = null;
    }
}
