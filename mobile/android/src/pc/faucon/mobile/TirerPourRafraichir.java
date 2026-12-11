package pc.faucon.mobile;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Conteneur de tirage vers le bas pour rafraîchir l'onglet PC : enveloppe le ScrollView, révèle le bandeau du
 * faucon au sommet avec frein élastique, bascule au seuil et déclenche l'action au relâchement.
 */
final class TirerPourRafraichir extends FrameLayout {
    private final ScrollView defile;
    private final Runnable surRafraichir;
    private final LinearLayout bandeau;
    private final ImageView icone;
    private final TextView libelle;
    private final int touchSlop, seuil, maxTire;

    private int pointerId = MotionEvent.INVALID_POINTER_ID;
    private float debutX, debutY, dernierDx, dernierDy, offset;
    private boolean tirage, ignoreGeste, pret;
    private ValueAnimator retour;

    TirerPourRafraichir(Context c, ScrollView defile, Runnable surRafraichir) {
        super(c);
        this.defile = defile;
        this.surRafraichir = surRafraichir;
        touchSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        seuil = Jetons.dp(c, 64);
        maxTire = Jetons.dp(c, 96);

        bandeau = new LinearLayout(c);
        bandeau.setOrientation(LinearLayout.HORIZONTAL);
        bandeau.setGravity(Gravity.CENTER);
        bandeau.setAlpha(0f);
        bandeau.setVisibility(INVISIBLE);
        bandeau.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);

        icone = new ImageView(c);
        icone.setImageResource(R.drawable.logo);
        icone.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams li = new LinearLayout.LayoutParams(Jetons.dp(c, 28), Jetons.dp(c, 28));
        li.setMarginEnd(Jetons.dp(c, 8));
        bandeau.addView(icone, li);

        libelle = Vues.texte(c, 13, Jetons.ENCRE2);
        libelle.setText("Tirer pour rafraîchir");
        bandeau.addView(libelle);

        addView(bandeau, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Jetons.dp(c, 56), Gravity.TOP));
        defile.setBackgroundColor(Jetons.PAGE);
        addView(defile, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    @Override
    protected void onDetachedFromWindow() {
        annulerRetour();
        reinitialiserToucher();
        super.onDetachedFromWindow();
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP) {
            reinitialiserToucher();
            return false;
        }
        if (action != MotionEvent.ACTION_DOWN) {
            if (tirage) return true;
            if (ignoreGeste) return false;
        }

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                annulerRetour();
                reinitialiserToucher();
                if (defile.getScrollY() > 0) {
                    ignoreGeste = true;
                    return false;
                }
                pointerId = ev.getPointerId(0);
                debutX = ev.getX();
                debutY = ev.getY();
                break;

            case MotionEvent.ACTION_MOVE: {
                if (pointerId == MotionEvent.INVALID_POINTER_ID) return false;
                int idx = ev.findPointerIndex(pointerId);
                if (idx < 0) return false;
                if (defile.getScrollY() > 0) {
                    ignoreGeste = true;
                    return false;
                }
                float dx = ev.getX(idx) - debutX;
                float dy = ev.getY(idx) - debutY;
                if (Math.abs(dx) > touchSlop && Math.abs(dx) >= Math.abs(dy)) {
                    ignoreGeste = true;
                    return false;
                }
                if (peutDemarrerTirage(dx, dy)) {
                    demarrerTirage(dx, dy);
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

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                annulerRetour();
                reinitialiserToucher();
                if (defile.getScrollY() > 0) {
                    ignoreGeste = true;
                    return false;
                }
                pointerId = ev.getPointerId(0);
                debutX = ev.getX();
                debutY = ev.getY();
                return true;

            case MotionEvent.ACTION_POINTER_DOWN: {
                int idx = ev.getActionIndex();
                if (pointerId == MotionEvent.INVALID_POINTER_ID && idx >= 0) {
                    pointerId = ev.getPointerId(idx);
                    debutX = ev.getX(idx) - (tirage ? dernierDx : 0f);
                    debutY = ev.getY(idx) - (tirage ? dernierDy : 0f);
                }
                return true;
            }

            case MotionEvent.ACTION_MOVE: {
                if (pointerId == MotionEvent.INVALID_POINTER_ID) return tirage;
                int idx = ev.findPointerIndex(pointerId);
                if (idx < 0) return tirage;
                float dx = ev.getX(idx) - debutX;
                float dy = ev.getY(idx) - debutY;
                if (!tirage) {
                    if (defile.getScrollY() > 0) {
                        ignoreGeste = true;
                        return false;
                    }
                    if (Math.abs(dx) > touchSlop && Math.abs(dx) >= Math.abs(dy)) {
                        ignoreGeste = true;
                        return false;
                    }
                    if (peutDemarrerTirage(dx, dy)) {
                        demarrerTirage(dx, dy);
                    }
                    return true;
                }
                dernierDx = dx;
                dernierDy = dy;
                appliquerOffset(calculerOffset(dy), true);
                return true;
            }

            case MotionEvent.ACTION_POINTER_UP:
                gererPointeurLeve(ev);
                return true;

            case MotionEvent.ACTION_UP:
                terminerTirage(true);
                return true;

            case MotionEvent.ACTION_CANCEL:
                terminerTirage(false);
                return true;

            default:
                return super.onTouchEvent(ev);
        }
    }

    private boolean peutDemarrerTirage(float dx, float dy) {
        return defile.getScrollY() == 0 && dy > touchSlop && Math.abs(dy) > Math.abs(dx) * 1.25f;
    }

    private void demarrerTirage(float dx, float dy) {
        tirage = true;
        dernierDx = dx;
        dernierDy = dy;
        ViewParent parent = getParent();
        if (parent != null) parent.requestDisallowInterceptTouchEvent(true);
        appliquerOffset(calculerOffset(dy), true);
    }

    private float calculerOffset(float dy) {
        return Math.max(0f, Math.min(maxTire, dy * 0.45f));
    }

    private void appliquerOffset(float valeur, boolean haptique) {
        offset = valeur;
        defile.setTranslationY(offset);
        if (offset <= 0f) {
            bandeau.setAlpha(0f);
            bandeau.setVisibility(INVISIBLE);
            icone.setRotation(0f);
            icone.setScaleX(1f);
            icone.setScaleY(1f);
            if (pret) {
                pret = false;
                libelle.setText("Tirer pour rafraîchir");
            }
            return;
        }
        if (bandeau.getVisibility() != VISIBLE) bandeau.setVisibility(VISIBLE);
        float progression = Math.min(1f, offset / seuil);
        bandeau.setAlpha(progression);
        if (Vues.mouvement()) {
            icone.setRotation(progression * 12f);
            float echelle = 0.9f + 0.1f * progression;
            icone.setScaleX(echelle);
            icone.setScaleY(echelle);
        }
        if (haptique) {
            boolean nouveauPret = offset >= seuil;
            if (nouveauPret != pret) {
                pret = nouveauPret;
                libelle.setText(pret ? "Relâcher pour rafraîchir" : "Tirer pour rafraîchir");
                if (pret) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
        }
    }

    private void terminerTirage(boolean declencher) {
        boolean lancer = declencher && tirage && offset >= seuil;
        float depart = offset;
        reinitialiserToucher();
        ramener(depart);
        if (lancer && surRafraichir != null) {
            surRafraichir.run();
        }
    }

    private void ramener(float depart) {
        annulerRetour();
        if (depart <= 0f || !Vues.mouvement()) {
            appliquerOffset(0f, false);
            return;
        }
        ValueAnimator anim = ValueAnimator.ofFloat(depart, 0f);
        anim.setDuration(200);
        anim.setInterpolator(new DecelerateInterpolator());
        anim.addUpdateListener(a -> {
            if (retour == a) appliquerOffset((float) a.getAnimatedValue(), false);
        });
        anim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (retour == animation) {
                    retour = null;
                    appliquerOffset(0f, false);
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
        if (offset > 0f) {
            appliquerOffset(0f, false);
        }
    }

    private void gererPointeurLeve(MotionEvent ev) {
        int indexLeve = ev.getActionIndex();
        if (ev.getPointerId(indexLeve) != pointerId) return;
        int nouvelIndex = indexLeve == 0 ? 1 : 0;
        if (nouvelIndex < ev.getPointerCount()) {
            pointerId = ev.getPointerId(nouvelIndex);
            debutX = ev.getX(nouvelIndex) - (tirage ? dernierDx : 0f);
            debutY = ev.getY(nouvelIndex) - (tirage ? dernierDy : 0f);
        } else {
            pointerId = MotionEvent.INVALID_POINTER_ID;
        }
    }

    private void reinitialiserToucher() {
        tirage = false;
        ignoreGeste = false;
        pointerId = MotionEvent.INVALID_POINTER_ID;
        dernierDx = 0f;
        dernierDy = 0f;
    }
}
