package pc.faucon.mobile;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewParent;

/**
 * Cadran de la mémoire, repris du relevé HTML : 240 degrés gradués, repères d'alerte de 85 à 90 % et de 90 à
 * 100 %, aiguille, triangle de la pointe du jour, et au centre le pourcentage, « mémoire occupée » et le détail
 * en Go. Dessiné au Canvas, sans dégradé ni ombre ; la géométrie suit celle du SVG (rayon 146) mise à l'échelle,
 * les textes restent en sp. À chaque mise à jour, l'aiguille et l'arc se remplissent depuis la valeur précédente
 * et la couleur vire en douceur au franchissement de 85 % et 90 %. Interactif au toucher pour lire la valeur exacte
 * et la pointe du jour. La description d'accessibilité est posée par VuePc.
 */
final class PcCadran extends View {
    private static final float DEPART = 150f, COURSE = 2.4f;  // degrés : 0 % en bas à gauche, 100 % en bas à droite

    private final float depart, valeur, pointe;
    private final String chiffreFinal, detail;
    private final int couleurDepart, couleurCible, touchSlop;
    private final boolean doitAnimer;
    private final Paint trait = new Paint(Paint.ANTI_ALIAS_FLAG), plein = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grand, unite, legende, petit, bulleEnc, bulleVert, bulleSec;
    private final Path chemin = new Path();
    private final RectF ovale = new RectF(), bulleRect = new RectF();
    private float valeurCourante;
    private String chiffreCourant;
    private int couleurCourante;
    private ValueAnimator anim;
    private boolean animee;
    private boolean actif, glisseHorizontal;
    private int pointerId = MotionEvent.INVALID_POINTER_ID;
    private float downX, downY;

    /** @param charge mémoire occupée en %, @param pointe pointe du jour en % (NaN : pas de triangle) */
    PcCadran(Context c, double charge, double pointe, String detail) {
        this(c, 0, charge, pointe, detail, true);
    }

    /**
     * @param chargeDepart valeur de départ en % (pour animer depuis le relevé précédent)
     * @param charge       mémoire occupée en %
     * @param pointe       pointe du jour en % (NaN : pas de triangle)
     * @param animer       vrai pour remplir le cadran en 260 ms (si le mouvement n'est pas réduit)
     */
    PcCadran(Context c, double chargeDepart, double charge, double pointe, String detail, boolean animer) {
        super(c);
        depart = bornes(chargeDepart);
        valeur = bornes(charge);
        this.pointe = PcTexte.ok(pointe) ? bornes(pointe) : Float.NaN;
        chiffreFinal = PcTexte.nombre(valeur);
        this.detail = detail != null ? detail : "";
        couleurDepart = couleurSeuil(depart);
        couleurCible = couleurSeuil(valeur);
        doitAnimer = animer && Vues.mouvement() && (Math.abs(valeur - depart) > 0.05f || couleurDepart != couleurCible);
        if (doitAnimer) {
            valeurCourante = depart;
            chiffreCourant = PcTexte.nombre(depart);
            couleurCourante = couleurDepart;
        } else {
            valeurCourante = valeur;
            chiffreCourant = chiffreFinal;
            couleurCourante = couleurCible;
        }
        touchSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        trait.setStyle(Paint.Style.STROKE);
        grand = pinceau(c, 40, Jetons.ENCRE, "sans-serif-medium", Paint.Align.LEFT);
        unite = pinceau(c, 20, Jetons.ENCRE2, "sans-serif", Paint.Align.LEFT);
        legende = pinceau(c, 13, Jetons.ENCRE2, "sans-serif", Paint.Align.CENTER);
        petit = pinceau(c, 13, Jetons.DISCRET, "sans-serif", Paint.Align.CENTER);
        bulleEnc = pinceau(c, 13, Jetons.ENCRE, "sans-serif-medium", Paint.Align.LEFT);
        bulleVert = pinceau(c, 13, Jetons.VERT, "sans-serif-medium", Paint.Align.LEFT);
        bulleSec = pinceau(c, 13, Jetons.ENCRE2, "sans-serif", Paint.Align.LEFT);
    }

    private static float bornes(double pct) {
        return PcTexte.ok(pct) ? (float) Math.max(0, Math.min(100, pct)) : 0f;
    }

    static int couleurSeuil(double pct) {
        return pct >= 90 ? Jetons.CRITIQUE : pct >= 85 ? Jetons.ATTENTION : Jetons.VERT;
    }

    private void demarrerAnimation() {
        final ValueAnimator a = Vues.progression(260);
        a.addUpdateListener(an -> {
            if (anim != a) return;
            float f = (float) an.getAnimatedValue();
            valeurCourante = depart + (valeur - depart) * f;
            chiffreCourant = PcTexte.nombre(valeurCourante);
            couleurCourante = Vues.melangerCouleur(f, couleurDepart, couleurCible);
            invalidate();
        });
        a.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator an) {
                if (anim != a) return;
                anim = null;
                valeurCourante = valeur;
                chiffreCourant = chiffreFinal;
                couleurCourante = couleurCible;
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
        valeurCourante = valeur;
        chiffreCourant = chiffreFinal;
        couleurCourante = couleurCible;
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

    private static Paint pinceau(Context c, float sp, int couleur, String famille, Paint.Align alignement) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTextSize(Jetons.sp(c, sp));
        p.setColor(couleur);
        p.setTypeface(Typeface.create(famille, Typeface.NORMAL));
        p.setTextAlign(alignement);
        p.setFontFeatureSettings("tnum");
        return p;
    }

    private int dp(float v) {
        return Jetons.dp(getContext(), v);
    }

    private float rayon(int largeur) {
        return Math.max(dp(40), Math.min(largeur, dp(280)) / 2f - dp(2));
    }

    /** Lignes de base du chiffre, de la légende et du détail, sous le moyeu ; elles suivent la taille du texte. */
    private float[] lignes(float cy, float r) {
        float chiffreY = cy + r * 0.44f;
        float legendeY = chiffreY + grand.descent() + dp(4) - legende.ascent();
        float detailY = legendeY + legende.descent() + dp(2) - petit.ascent();
        return new float[] {chiffreY, legendeY, detailY};
    }

    @Override
    protected void onMeasure(int largeur, int haut) {
        int l = getDefaultSize(dp(280), largeur);
        float r = rayon(l), cy = r + dp(2);
        float bas = lignes(cy, r)[2] + petit.descent();
        setMeasuredDimension(l, (int) Math.ceil(Math.max(cy + r, bas)) + dp(4));
    }

    private void arc(Canvas k, float cx, float cy, float r, float de, float a, int teinte, float epaisseur, Paint.Cap bout) {
        ovale.set(cx - r, cy - r, cx + r, cy + r);
        trait.setColor(teinte);
        trait.setStrokeWidth(epaisseur);
        trait.setStrokeCap(bout);
        k.drawArc(ovale, DEPART + COURSE * de, COURSE * (a - de), false, trait);
    }

    @Override
    protected void onDraw(Canvas k) {
        float r = rayon(getWidth()), cx = getWidth() / 2f, cy = r + dp(2), u = r / 146f;
        float v = valeurCourante;

        plein.setColor(Jetons.SURFACE);
        k.drawCircle(cx, cy, r, plein);
        trait.setColor(PcCourbe.alpha(Jetons.ENCRE, 0x24));
        trait.setStrokeWidth(Math.max(1, dp(1)));
        k.drawCircle(cx, cy, 142.5f * u, trait);

        arc(k, cx, cy, 126 * u, 0, 100, PcCourbe.alpha(Jetons.ENCRE, 0x1a), 4 * u, Paint.Cap.ROUND);
        if (v >= 0.5f) arc(k, cx, cy, 126 * u, 0, v, couleurCourante, 4 * u, Paint.Cap.ROUND);
        arc(k, cx, cy, 116 * u, 85, 90, Jetons.ATTENTION, 6 * u, Paint.Cap.BUTT);
        arc(k, cx, cy, 116 * u, 90, 100, Jetons.CRITIQUE, 6 * u, Paint.Cap.BUTT);

        trait.setStrokeCap(Paint.Cap.BUTT);
        for (int g = 0; g <= 100; g += 2) {
            boolean majeur = g % 10 == 0;
            double a = Math.toRadians(DEPART + COURSE * g);
            float cos = (float) Math.cos(a), sin = (float) Math.sin(a), ri = (majeur ? 96 : 103) * u, ro = 110 * u;
            trait.setColor(majeur ? Jetons.ENCRE2 : PcCourbe.alpha(Jetons.ENCRE, 0x52));
            trait.setStrokeWidth((majeur ? 1.5f : 1f) * u);
            k.drawLine(cx + ri * cos, cy + ri * sin, cx + ro * cos, cy + ro * sin, trait);
        }
        float milieu = -(petit.ascent() + petit.descent()) / 2;
        for (int g = 0; g <= 100; g += 20) {
            double a = Math.toRadians(DEPART + COURSE * g);
            k.drawText(String.valueOf(g), cx + 83 * u * (float) Math.cos(a), cy + 83 * u * (float) Math.sin(a) + milieu, petit);
        }

        if (!Float.isNaN(pointe)) {  // triangle pointé vers le centre, à l'extérieur de la piste
            k.save();
            k.rotate(DEPART + COURSE * pointe, cx, cy);
            chemin.reset();
            if (actif) {
                plein.setColor(Jetons.VERT);
                chemin.moveTo(cx + 129 * u, cy);
                chemin.lineTo(cx + 140.5f * u, cy - 6f * u);
                chemin.lineTo(cx + 140.5f * u, cy + 6f * u);
            } else {
                plein.setColor(Jetons.ENCRE);
                chemin.moveTo(cx + 131 * u, cy);
                chemin.lineTo(cx + 139 * u, cy - 4.5f * u);
                chemin.lineTo(cx + 139 * u, cy + 4.5f * u);
            }
            chemin.close();
            k.drawPath(chemin, plein);
            k.restore();
        }
        plein.setColor(Jetons.ENCRE);
        k.save();
        k.rotate(DEPART + COURSE * v, cx, cy);
        chemin.reset();
        chemin.moveTo(cx - 20 * u, cy - 2.4f * u);
        chemin.lineTo(cx + 104 * u, cy - 0.9f * u);
        chemin.lineTo(cx + 111 * u, cy);
        chemin.lineTo(cx + 104 * u, cy + 0.9f * u);
        chemin.lineTo(cx - 20 * u, cy + 2.4f * u);
        chemin.close();
        k.drawPath(chemin, plein);
        k.restore();
        k.drawCircle(cx, cy, 7 * u, plein);
        plein.setColor(Jetons.PAGE);
        k.drawCircle(cx, cy, 2.5f * u, plein);

        float[] y = lignes(cy, r);
        float lc = grand.measureText(chiffreCourant), lu = unite.measureText("%"), x = cx - (lc + dp(4) + lu) / 2;
        k.drawText(chiffreCourant, x, y[0], grand);
        k.drawText("%", x + lc + dp(4), y[0], unite);
        k.drawText("mémoire occupée", cx, y[1], legende);
        if (!detail.isEmpty()) k.drawText(detail, cx, y[2], petit);
        if (actif) dessinerBulle(k, cx, y);
    }

    /** Info-bulle discrète affichant la valeur exacte à 1 décimale et la pointe du jour éventuelle. */
    private void dessinerBulle(Canvas k, float cx, float[] y) {
        String sVal = PcTexte.nombre(valeur, 1) + PcTexte.NB + "%";
        boolean avecPointe = !Float.isNaN(pointe);
        String sep = " \u00b7 ";
        String sPointe = avecPointe ? "pointe " + PcTexte.nombre(pointe, 1) + PcTexte.NB + "%" : "";

        float wVal = bulleEnc.measureText(sVal);
        float wSep = avecPointe ? bulleSec.measureText(sep) : 0f;
        float wPointe = avecPointe ? bulleVert.measureText(sPointe) : 0f;
        float w = wVal + wSep + wPointe;

        float padX = dp(10), padY = dp(5);
        float boxW = w + 2 * padX;
        float boxH = (bulleEnc.descent() - bulleEnc.ascent()) + 2 * padY;
        float l = getWidth();
        float gx = Math.max(dp(2), Math.min(l - boxW - dp(2), cx - boxW / 2f));
        if (boxW > l - dp(4)) gx = Math.max(0, (l - boxW) / 2f);
        float centreY = (y[1] + legende.ascent() + y[2] + petit.descent()) / 2f;
        float gy = Math.max(dp(2), Math.min(getHeight() - boxH - dp(2), centreY - boxH / 2f));

        bulleRect.set(gx, gy, gx + boxW, gy + boxH);
        plein.setColor(Jetons.PAGE);
        k.drawRoundRect(bulleRect, dp(6), dp(6), plein);
        trait.setColor(Jetons.FILET);
        trait.setStrokeWidth(Math.max(1, dp(1)));
        k.drawRoundRect(bulleRect, dp(6), dp(6), trait);

        float tx = gx + padX;
        float ty = gy + padY - bulleEnc.ascent();
        k.drawText(sVal, tx, ty, bulleEnc);
        if (avecPointe) {
            tx += wVal;
            k.drawText(sep, tx, ty, bulleSec);
            tx += wSep;
            k.drawText(sPointe, tx, ty, bulleVert);
        }
    }

    private void desactiver() {
        if (actif) {
            actif = false;
            invalidate();
        }
        pointerId = MotionEvent.INVALID_POINTER_ID;
        ViewParent parent = getParent();
        if (parent != null) parent.requestDisallowInterceptTouchEvent(false);
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                pointerId = ev.getPointerId(0);
                downX = ev.getX();
                downY = ev.getY();
                glisseHorizontal = false;
                actif = true;
                ViewParent parent = getParent();
                if (parent != null) parent.requestDisallowInterceptTouchEvent(true);
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                int p = ev.findPointerIndex(pointerId);
                if (p < 0) return false;
                float dx = ev.getX(p) - downX, dy = ev.getY(p) - downY;
                if (!glisseHorizontal) {
                    // Laisse le ScrollView reprendre la main sur un geste nettement vertical
                    if (Math.abs(dy) > touchSlop && Math.abs(dy) > Math.abs(dx) * 1.25f) {
                        desactiver();
                        return false;
                    }
                    if (Math.abs(dx) > touchSlop) glisseHorizontal = true;
                }
                return true;
            }
            case MotionEvent.ACTION_POINTER_UP: {
                if (ev.getPointerId(ev.getActionIndex()) == pointerId) desactiver();
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                desactiver();
                return true;
            }
            default:
                return super.onTouchEvent(ev);
        }
    }
}
