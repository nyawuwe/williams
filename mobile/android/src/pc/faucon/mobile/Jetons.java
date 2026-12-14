package pc.faucon.mobile;

import android.content.Context;
import android.util.TypedValue;

/**
 * Jetons de la direction Faucon, communs à tous les écrans : blanc primaire, vert #0f6e56 seul accent,
 * encres neutres, grille de 4 dp, polices système en 400 et 500 (sans-serif, sans-serif-medium).
 * Contrastes sur blanc : ENCRE 17:1, ENCRE2 8,6:1, DISCRET 5,0:1, VERT 6,2:1, OCRE 6,2:1.
 * ATTENTION (4,0:1) et OK ne servent qu'aux points, jauges et traits, jamais à un texte.
 */
final class Jetons {
    private Jetons() {}

    static final int PAGE = 0xffffffff;
    static final int SURFACE = 0xfff4f5f4;      // fonds de carte, bulles des agents
    static final int ENCRE = 0xff17191c;        // texte principal
    static final int ENCRE2 = 0xff4a4d52;       // texte secondaire
    static final int DISCRET = 0xff6b6f75;      // heures, légendes
    static final int FILET = 0x1417191c;        // séparateurs, contours
    static final int VERT = 0xff0f6e56;         // seul accent : action principale, lien, sélection
    static final int BOULE = 0xffb8485f;        // 3.0.11 : teinte des notifications, le halo de Williams (240 120 140) assombri, 5,1:1
    static final int VERT_DOUX = 0xffe6f2ed;    // bulles de Kevin
    static final int OCRE = 0xff8a560e;         // donnée ancienne (texte)
    static final int OK = 0xff1f8a4c;
    static final int ATTENTION = 0xffa86a12;
    static final int CRITIQUE = 0xffc23a36;     // 4,9:1 : admis en texte court

    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    static float sp(Context c, float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, c.getResources().getDisplayMetrics());
    }

    /** Couleur d'un niveau de Faucon (« ok », « attention », « critique »). */
    static int niveau(String n) {
        if ("critique".equals(n)) return CRITIQUE;
        if ("attention".equals(n)) return ATTENTION;
        return OK;
    }
}
