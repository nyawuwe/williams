package pc.faucon.mobile;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

/**
 * Williams en boule, centré, en lévitation lente et endormi (yeux fermés) : affiché avant même que la WebView
 * existe, donc indépendant du moteur 3D de la page. L'image (drawable/williams_boule) est une capture, prise avec
 * le vrai moteur de rendu de la page (Personnage.js), de Williams dans sa forme compacte (yeux fermés) : le même
 * dessin que celui qu'il prend déjà dans la page quand un panneau s'ouvre, pas une imitation. Seule la lévitation
 * et la respiration sont animées ici, par ObjectAnimator sur une image fixe : rien à redessiner image par image.
 * « Réduire les animations » (ValueAnimator.areAnimatorsEnabled(), à partir de l'API 26) : immobile, endormi quand même.
 * 3.0.10 : l'étoile du front et le halo, comme sur l'icône (essais/generer_boule.py). L'image fait HALO fois le
 * diamètre de la boule : elle déborde de son cadre, qui ne la coupe pas, et la boule garde sa taille.
 */
final class VueBoule {
    private VueBoule() {}

    private static final float HALO = 2.3f;   // essais/generer_boule.py, COTE

    static View construire(Context c) {
        float dp = c.getResources().getDisplayMetrics().density;
        float rayon = 84 * dp;

        ImageView boule = new ImageView(c);
        boule.setImageResource(R.drawable.williams_boule);
        boule.setScaleType(ImageView.ScaleType.FIT_CENTER);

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

        FrameLayout.LayoutParams lpBoule = new FrameLayout.LayoutParams((int) (rayon * 2 * HALO), (int) (rayon * 2 * HALO), Gravity.CENTER);
        FrameLayout cadre = new FrameLayout(c);
        cadre.setClipChildren(false);
        cadre.setClipToPadding(false);
        cadre.addView(boule, lpBoule);
        return cadre;
    }
}
