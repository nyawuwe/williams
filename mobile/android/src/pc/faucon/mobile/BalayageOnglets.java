package pc.faucon.mobile;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;

/**
 * Conteneur à deux pages (Conversation à 0, PC à 1) avec balayage horizontal suivant le doigt et calage animé.
 * Ignore la zone des filtres horizontaux et laisse passer le défilement vertical des listes.
 */
final class BalayageOnglets extends FrameLayout {
    interface Ecouteur {
        void surProgression(float progression);
        void surPage(int page);
    }

    private final View pageConversation, pagePc;
    private final int touchSlop, minFling, maxFling;
    private final int[] locExclue = new int[2];

    private View vueExclue;
    private Ecouteur ecouteur;
    private int page;
    private float progression;
    private ValueAnimator calage;

    private VelocityTracker vel;
    private int pointerId = MotionEvent.INVALID_POINTER_ID;
    private float debutX, debutY, dernierX;
    private boolean glissement, ignoreGeste;

    BalayageOnglets(Context c, View pageConversation, View pagePc) {
        super(c);
        this.pageConversation = pageConversation;
        this.pagePc = pagePc;
        ViewConfiguration cfg = ViewConfiguration.get(c);
        touchSlop = cfg.getScaledTouchSlop();
        minFling = cfg.getScaledMinimumFlingVelocity();
        maxFling = cfg.getScaledMaximumFlingVelocity();

        addView(pageConversation, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        addView(pagePc, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        terminerCalage(0);
    }

    void definirEcouteur(Ecouteur ecouteur) {
        this.ecouteur = ecouteur;
    }

    void definirZoneExclue(View vue) {
        this.vueExclue = vue;
    }

    float progression() {
        return progression;
    }

    void allerA(int cible, boolean animer) {
        int normalise = cible == 1 ? 1 : 0;
        reinitialiserGeste();
        calerVers(normalise, animer);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        appliquerPositions();
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        appliquerPositions();
    }

    @Override
    protected void onDetachedFromWindow() {
        annulerCalage();
        reinitialiserGeste();
        super.onDetachedFromWindow();
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP) {
            reinitialiserGeste();
            return false;
        }
        if (action != MotionEvent.ACTION_DOWN) {
            if (glissement) return true;
            if (ignoreGeste) return false;
        }

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                reinitialiserGeste();
                if (dansZoneExclue(ev)) {
                    ignoreGeste = true;
                    return false;
                }
                pointerId = ev.getPointerId(0);
                debutX = dernierX = ev.getX();
                debutY = ev.getY();
                ajouterMouvement(ev);
                break;

            case MotionEvent.ACTION_POINTER_DOWN:
                ajouterMouvement(ev);
                break;

            case MotionEvent.ACTION_MOVE: {
                if (pointerId == MotionEvent.INVALID_POINTER_ID) return false;
                int idx = ev.findPointerIndex(pointerId);
                if (idx < 0) return false;
                ajouterMouvement(ev);
                float x = ev.getX(idx);
                float y = ev.getY(idx);
                float dx = x - debutX;
                float dy = y - debutY;
                if (Math.abs(dy) > touchSlop && Math.abs(dy) > Math.abs(dx) * 1.25f) {
                    ignoreGeste = true;
                    return false;
                }
                if (peutDemarrerGlissement(dx, dy)) {
                    demarrerGlissement(x);
                    return true;
                }
                break;
            }

            case MotionEvent.ACTION_POINTER_UP:
                gererPointeurLeve(ev);
                break;

            default:
                break;
        }
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (ignoreGeste) return false;
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN && ev.getEdgeFlags() != 0) return false;

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                if (dansZoneExclue(ev)) {
                    ignoreGeste = true;
                    return false;
                }
                pointerId = ev.getPointerId(0);
                debutX = dernierX = ev.getX();
                debutY = ev.getY();
                ajouterMouvement(ev);
                if (calageEnCours()) {
                    demarrerGlissement(debutX);
                }
                return true;

            case MotionEvent.ACTION_MOVE: {
                if (pointerId == MotionEvent.INVALID_POINTER_ID) return true;
                int idx = ev.findPointerIndex(pointerId);
                if (idx < 0) return true;
                ajouterMouvement(ev);
                float x = ev.getX(idx);
                float y = ev.getY(idx);
                if (!glissement) {
                    float dx = x - debutX;
                    float dy = y - debutY;
                    if (Math.abs(dy) > touchSlop && Math.abs(dy) > Math.abs(dx) * 1.25f) {
                        ignoreGeste = true;
                        return false;
                    }
                    if (peutDemarrerGlissement(dx, dy)) {
                        demarrerGlissement(x);
                    }
                    return true;
                }
                float deltaX = x - dernierX;
                dernierX = x;
                int largeur = getWidth();
                if (largeur > 0) {
                    definirProgression(borner(progression - deltaX / largeur, 0f, 1f));
                }
                return true;
            }

            case MotionEvent.ACTION_POINTER_DOWN: {
                int idx = ev.getActionIndex();
                if (pointerId == MotionEvent.INVALID_POINTER_ID && idx >= 0) {
                    pointerId = ev.getPointerId(idx);
                    debutX = dernierX = ev.getX(idx);
                    debutY = ev.getY(idx);
                }
                ajouterMouvement(ev);
                return true;
            }

            case MotionEvent.ACTION_POINTER_UP:
                gererPointeurLeve(ev);
                ajouterMouvement(ev);
                return true;

            case MotionEvent.ACTION_UP: {
                if (glissement) {
                    ajouterMouvement(ev);
                    float vx = 0f;
                    if (vel != null && pointerId != MotionEvent.INVALID_POINTER_ID) {
                        vel.computeCurrentVelocity(1000, maxFling);
                        vx = vel.getXVelocity(pointerId);
                    }
                    int cible = deciderCible(vx);
                    reinitialiserGeste();
                    calerVers(cible, true);
                } else {
                    reinitialiserGeste();
                }
                return true;
            }

            case MotionEvent.ACTION_CANCEL:
                if (glissement) {
                    int cible = deciderCible(0f);
                    reinitialiserGeste();
                    calerVers(cible, true);
                } else {
                    reinitialiserGeste();
                }
                return true;

            default:
                return super.onTouchEvent(ev);
        }
    }

    private boolean dansZoneExclue(MotionEvent ev) {
        if (vueExclue == null || !vueExclue.isShown()) return false;
        vueExclue.getLocationOnScreen(locExclue);
        float x = ev.getRawX();
        float y = ev.getRawY();
        return x >= locExclue[0] && x <= locExclue[0] + vueExclue.getWidth()
                && y >= locExclue[1] && y <= locExclue[1] + vueExclue.getHeight();
    }

    private boolean peutDemarrerGlissement(float dx, float dy) {
        boolean dirOk = calageEnCours() || (page == 0 ? dx < 0f : dx > 0f);
        return dirOk && Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.25f;
    }

    private void demarrerGlissement(float x) {
        annulerCalage();
        glissement = true;
        dernierX = x;
        assurerPagesVisibles();
        appliquerPositions();
        ViewParent parent = getParent();
        if (parent != null) parent.requestDisallowInterceptTouchEvent(true);
    }

    private void gererPointeurLeve(MotionEvent ev) {
        int indexLeve = ev.getActionIndex();
        if (ev.getPointerId(indexLeve) != pointerId) return;
        int nouvelIndex = indexLeve == 0 ? 1 : 0;
        if (nouvelIndex < ev.getPointerCount()) {
            pointerId = ev.getPointerId(nouvelIndex);
            debutX = dernierX = ev.getX(nouvelIndex);
            debutY = ev.getY(nouvelIndex);
        } else {
            pointerId = MotionEvent.INVALID_POINTER_ID;
        }
    }

    private void ajouterMouvement(MotionEvent ev) {
        if (vel == null) vel = VelocityTracker.obtain();
        vel.addMovement(ev);
    }

    private void reinitialiserGeste() {
        glissement = false;
        ignoreGeste = false;
        pointerId = MotionEvent.INVALID_POINTER_ID;
        if (vel != null) {
            vel.recycle();
            vel = null;
        }
    }

    private int deciderCible(float vx) {
        if (Math.abs(vx) > minFling) return vx < 0f ? 1 : 0;
        return (page == 0 ? progression >= 0.35f : progression > 0.65f) ? 1 : 0;
    }

    private void calerVers(int cible, boolean animer) {
        annulerCalage();
        float dist = Math.abs(cible - progression);
        if (!animer || !Vues.mouvement() || getWidth() <= 0 || dist == 0f) {
            terminerCalage(cible);
            return;
        }
        long duree = Math.round(180f + 60f * dist);
        ValueAnimator anim = ValueAnimator.ofFloat(progression, (float) cible);
        anim.setDuration(duree);
        anim.setInterpolator(new DecelerateInterpolator());
        anim.addUpdateListener(a -> {
            if (calage == a) definirProgression((float) a.getAnimatedValue());
        });
        anim.addListener(new AnimatorListenerAdapter() {
            private boolean annule;

            @Override
            public void onAnimationCancel(Animator animation) {
                annule = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (calage == animation) {
                    calage = null;
                    if (!annule) terminerCalage(cible);
                }
            }
        });
        calage = anim;
        assurerPagesVisibles();
        appliquerPositions();
        anim.start();
    }

    private boolean calageEnCours() {
        return calage != null && calage.isRunning();
    }

    private void annulerCalage() {
        if (calage != null) {
            ValueAnimator a = calage;
            calage = null;
            a.cancel();
        }
    }

    private void definirProgression(float p) {
        progression = p;
        assurerPagesVisibles();
        appliquerPositions();
        if (ecouteur != null) ecouteur.surProgression(progression);
    }

    private void terminerCalage(int cible) {
        page = cible;
        progression = cible;
        pageConversation.setVisibility(cible == 0 ? VISIBLE : GONE);
        pagePc.setVisibility(cible == 1 ? VISIBLE : GONE);
        pageConversation.setTranslationX(0f);
        pagePc.setTranslationX(0f);
        if (ecouteur != null) {
            ecouteur.surProgression(progression);
            ecouteur.surPage(page);
        }
    }

    private void assurerPagesVisibles() {
        if (pageConversation.getVisibility() != VISIBLE) pageConversation.setVisibility(VISIBLE);
        if (pagePc.getVisibility() != VISIBLE) pagePc.setVisibility(VISIBLE);
    }

    private void appliquerPositions() {
        if (!glissement && !calageEnCours() && (progression == 0f || progression == 1f)) {
            pageConversation.setTranslationX(0f);
            pagePc.setTranslationX(0f);
            return;
        }
        int largeur = getWidth();
        if (largeur <= 0) return;
        pageConversation.setTranslationX(-progression * largeur);
        pagePc.setTranslationX((1f - progression) * largeur);
    }

    private static float borner(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }
}
