package pc.faucon.mobile;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

/**
 * Williams en boule, centré, en lévitation lente et endormi (yeux fermés) : affiché avant même que la WebView
 * existe, donc indépendant du moteur 3D de la page. Des formes natives (GradientDrawable) animées par
 * ObjectAnimator, pas un dessin personnalisé image par image : plus simple, et sans rien à refaire soi-même que la
 * plate-forme fait déjà. « Réduire les animations » (ValueAnimator.areAnimatorsEnabled(), à partir de l'API 26) :
 * immobile, endormi quand même.
 */
final class VueBoule {
    private VueBoule() {}

    static View construire(Context c) {
        float dp = c.getResources().getDisplayMetrics().density;
        float rayon = 84 * dp;

        FrameLayout boule = new FrameLayout(c);
        GradientDrawable fond = new GradientDrawable();
        fond.setShape(GradientDrawable.OVAL);
        fond.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        fond.setGradientRadius(rayon * 1.3f);
        fond.setGradientCenter(0.35f, 0.3f);
        fond.setColors(new int[]{0xfff0788c, 0xfffaa050});   // rose et orangé de Williams (--a1, --a2 de index.html)
        boule.setBackground(fond);

        GradientDrawable formeOeil = new GradientDrawable();
        formeOeil.setShape(GradientDrawable.RECTANGLE);
        formeOeil.setCornerRadius(2 * dp);
        formeOeil.setColor(0xffffffff);   // yeux blancs, fermés
        int lOeil = (int) (18 * dp), hOeil = (int) (3 * dp), ecart = (int) (26 * dp);
        for (int signe : new int[]{-1, 1}) {
            View oeil = new View(c);
            oeil.setBackground(formeOeil.getConstantState().newDrawable().mutate());
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(lOeil, hOeil);
            lp.gravity = Gravity.CENTER;
            lp.leftMargin = signe * ecart;
            lp.topMargin = (int) (-4 * dp);
            boule.addView(oeil, lp);
        }

        if (ValueAnimator.areAnimatorsEnabled()) {
            ObjectAnimator flotte = ObjectAnimator.ofFloat(boule, View.TRANSLATION_Y, -rayon * 0.16f, rayon * 0.16f);
            flotte.setDuration(2600);
            flotte.setRepeatMode(ObjectAnimator.REVERSE);
            flotte.setRepeatCount(ObjectAnimator.INFINITE);
            flotte.setInterpolator(android.view.animation.AnimationUtils.loadInterpolator(c, android.R.anim.linear_interpolator));
            ObjectAnimator respireX = ObjectAnimator.ofFloat(boule, View.SCALE_X, 1f, 1.025f);
            ObjectAnimator respireY = ObjectAnimator.ofFloat(boule, View.SCALE_Y, 1f, 1.025f);
            for (ObjectAnimator a : new ObjectAnimator[]{respireX, respireY}) {
                a.setDuration(5200);
                a.setRepeatMode(ObjectAnimator.REVERSE);
                a.setRepeatCount(ObjectAnimator.INFINITE);
            }
            boule.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View v) { flotte.start(); respireX.start(); respireY.start(); }
                @Override public void onViewDetachedFromWindow(View v) { flotte.cancel(); respireX.cancel(); respireY.cancel(); }
            });
        }

        FrameLayout.LayoutParams lpBoule = new FrameLayout.LayoutParams((int) (rayon * 2), (int) (rayon * 2), Gravity.CENTER);
        FrameLayout cadre = new FrameLayout(c);
        cadre.setClipChildren(false);
        cadre.setClipToPadding(false);
        cadre.addView(boule, lpBoule);
        return cadre;
    }
}
