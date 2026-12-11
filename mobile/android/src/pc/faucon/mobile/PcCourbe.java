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
 * Courbe de la mémoire vive d'une journée ou d'une période, en Go : moyenne de chaque intervalle (trait vert sur une aire claire),
 * pointes (trait vert pâle), heures de pic (bandes), mémoire totale (trait du haut, nommé), pointe du jour (point
 * noir). Un trou de plus de deux pas et demi coupe le trait, comme dans le relevé HTML. Dessinée au Canvas, sans
 * dégradé ; interactive au glisser pour lire l'heure et les valeurs exactes. La description d'accessibilité est posée
 * par VuePc.
 */
final class PcCourbe extends View {
    private final double[] t, moy, max, bandes;
    private final double totale, pas, x0, x1, piT, piV, ymax;
    private final float haut, hPlot, bas;
    private final float[] xs, ys;
    private final boolean[] debut;
    private final int touchSlop, couleurDepart, couleurCible;
    private final boolean doitAnimer;
    private final Paint trait = new Paint(Paint.ANTI_ALIAS_FLAG), plein = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lib = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bulleEnc, bulleVert, bulleSec;
    private final Path chemin = new Path();
    private final RectF bulleRect = new RectF();
    private float progres;
    private int couleurCourante;
    private ValueAnimator anim;
    private boolean animee;
    private int selection = -1;
    private int pointerId = MotionEvent.INVALID_POINTER_ID;
    private float downX, downY;
    private boolean glisseHorizontal;

    /** Couleur avec une opacité de a sur 255 (aplats et traits secondaires ; jamais pour un texte). */
    static int alpha(int couleur, int a) {
        return (couleur & 0x00ffffff) | (a << 24);
    }

    static int couleurSeuilRatio(double ratio) {
        return ratio >= 0.90 ? Jetons.CRITIQUE : ratio >= 0.85 ? Jetons.ATTENTION : Jetons.VERT;
    }

    /**
     * @param t      début de chaque intervalle (secondes) ; moy et max en Go, NaN pour une mesure absente
     * @param totale mémoire totale en Go (NaN : pas de trait du haut)
     * @param x0     bornes de l'axe des heures (secondes), x1 après x0
     * @param bandes paires début, fin des heures de pic (secondes)
     */
    PcCourbe(Context c, double[] t, double[] moy, double[] max, double totale, double pas, double x0, double x1,
             double piT, double piV, double[] bandes) {
        this(c, t, moy, max, totale, pas, x0, x1, piT, piV, bandes, Jetons.VERT, true);
    }

    PcCourbe(Context c, double[] t, double[] moy, double[] max, double totale, double pas, double x0, double x1,
             double piT, double piV, double[] bandes, int couleurDepart, boolean animer) {
        super(c);
        this.t = t;
        this.moy = moy;
        this.max = max;
        this.bandes = bandes;
        this.totale = totale;
        this.pas = pas;
        this.x0 = x0;
        this.x1 = x1;
        this.piT = piT;
        this.piV = piV;
        double y = PcTexte.ok(totale) ? totale : 0;
        double maxMoy = 0;
        for (double v : moy) {
            if (v > y) y = v;
            if (PcTexte.ok(v) && v > maxMoy) maxMoy = v;
        }
        for (double v : max) if (v > y) y = v;
        if (piV > y) y = piV;
        ymax = y > 0 && PcTexte.ok(y) ? y : Double.NaN;
        double maxPoint = PcTexte.ok(piV) ? Math.max(piV, maxMoy) : maxMoy;
        double ratio = PcTexte.ok(totale) && totale > 0 ? maxPoint / totale : 0;
        this.couleurDepart = couleurDepart;
        this.couleurCible = couleurSeuilRatio(ratio);
        doitAnimer = animer && Vues.mouvement();
        if (doitAnimer) {
            progres = 0f;
            couleurCourante = couleurDepart;
        } else {
            progres = 1f;
            couleurCourante = couleurCible;
        }
        xs = new float[t.length];
        ys = new float[t.length];
        debut = new boolean[t.length];
        touchSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        trait.setStyle(Paint.Style.STROKE);
        trait.setStrokeJoin(Paint.Join.ROUND);
        trait.setStrokeCap(Paint.Cap.ROUND);
        lib.setTextSize(Jetons.sp(c, 13));
        lib.setColor(Jetons.DISCRET);
        lib.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        lib.setFontFeatureSettings("tnum");
        bulleEnc = pinceauBulle(c, Jetons.ENCRE, true);
        bulleVert = pinceauBulle(c, Jetons.VERT, true);
        bulleSec = pinceauBulle(c, Jetons.ENCRE2, false);
        float ligne = lib.descent() - lib.ascent();
        haut = (float) Math.ceil(ligne) + dp(4);
        hPlot = dp(176);
        bas = dp(8) + (float) Math.ceil(ligne);
    }

    int couleurCible() {
        return couleurCible;
    }

    private void demarrerAnimation() {
        final ValueAnimator a = Vues.progression(280);
        a.addUpdateListener(an -> {
            if (anim != a) return;
            float f = (float) an.getAnimatedValue();
            progres = f;
            couleurCourante = Vues.melangerCouleur(f, couleurDepart, couleurCible);
            invalidate();
        });
        a.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator an) {
                if (anim != a) return;
                anim = null;
                progres = 1f;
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
        progres = 1f;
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

    private static Paint pinceauBulle(Context c, int couleur, boolean medium) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTextSize(Jetons.sp(c, 12));
        p.setColor(couleur);
        p.setTypeface(Typeface.create(medium ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        p.setFontFeatureSettings("tnum");
        return p;
    }

    private int dp(float v) {
        return Jetons.dp(getContext(), v);
    }

    @Override
    protected void onMeasure(int largeur, int hauteur) {
        setMeasuredDimension(getDefaultSize(dp(320), largeur), (int) Math.ceil(haut + hPlot + bas));
    }

    private float x(double u, float largeur) {
        return (float) ((u - x0) / (x1 - x0) * largeur);
    }

    private float y(double v) {
        return haut + hPlot * (float) (1 - Math.max(0, Math.min(1, v / ymax)));
    }

    /** Points visibles d'une série ; debut[i] marque le premier point de chaque morceau. */
    private int points(double[] val, float largeur) {
        int n = 0;
        double prec = Double.NaN;
        for (int i = 0; i < t.length && i < val.length; i++) {
            if (!PcTexte.ok(t[i]) || !PcTexte.ok(val[i])) {
                prec = Double.NaN;
                continue;
            }
            double centre = t[i] + pas / 2;
            if (centre < x0 || centre > x1) continue;
            debut[n] = !PcTexte.ok(prec) || centre - prec > 2.5 * pas;
            xs[n] = x(centre, largeur);
            ys[n] = y(val[i]);
            n++;
            prec = centre;
        }
        return n;
    }

    /** Trace les morceaux avec le trait courant ; un morceau d'un seul point devient un point. */
    private void tracer(Canvas k, int n, boolean aire) {
        float sol = haut + hPlot;
        for (int i = 0; i < n; ) {
            int j = i + 1;
            while (j < n && !debut[j]) j++;
            if (j - i == 1) {
                plein.setColor(trait.getColor());
                k.drawCircle(xs[i], ys[i], trait.getStrokeWidth() * 1.5f, plein);
            } else {
                if (aire) {
                    chemin.reset();
                    chemin.moveTo(xs[i], sol);
                    for (int m = i; m < j; m++) chemin.lineTo(xs[m], ys[m]);
                    chemin.lineTo(xs[j - 1], sol);
                    chemin.close();
                    plein.setColor(alpha(couleurCourante, 0x14));
                    k.drawPath(chemin, plein);
                }
                chemin.reset();
                chemin.moveTo(xs[i], ys[i]);
                for (int m = i + 1; m < j; m++) chemin.lineTo(xs[m], ys[m]);
                k.drawPath(chemin, trait);
            }
            i = j;
        }
    }

    /** Étiquette sur un fond blanc voilé, pour rester lisible par-dessus la courbe. */
    private void etiquette(Canvas k, String s, float gauche, float ligneDeBase) {
        float w = lib.measureText(s);
        plein.setColor(alpha(Jetons.PAGE, 0xd9));
        k.drawRect(gauche - dp(2), ligneDeBase + lib.ascent(), gauche + w + dp(2), ligneDeBase + lib.descent(), plein);
        k.drawText(s, gauche, ligneDeBase, lib);
    }

    @Override
    protected void onDraw(Canvas k) {
        if (!PcTexte.ok(ymax) || !(x1 > x0)) return;
        float l = getWidth(), sol = haut + hPlot;

        plein.setColor(alpha(Jetons.ATTENTION, 0x1f));
        for (int i = 0; i + 1 < bandes.length; i += 2) {
            float a = Math.max(0, x(bandes[i], l)), b = Math.min(l, x(bandes[i + 1], l));
            if (b > a) k.drawRect(a, haut, b, sol, plein);
        }

        // graduations en Go : puissances de deux, sous la mémoire totale pour ne pas gêner son nom
        double pasGo = Math.max(1, Math.pow(2, Math.floor(Math.log(ymax / 3) / Math.log(2))));
        double plafond = (PcTexte.ok(totale) ? Math.min(totale, ymax) : ymax) * 0.88;
        trait.setStrokeWidth(Math.max(1, dp(1)));
        trait.setColor(Jetons.FILET);
        for (double v = pasGo; v < plafond; v += pasGo) k.drawLine(0, y(v), l, y(v), trait);
        trait.setColor(alpha(Jetons.ENCRE, 0x24));
        k.drawLine(0, sol, l, sol, trait);
        if (PcTexte.ok(totale)) {
            trait.setColor(Jetons.ENCRE2);
            k.drawLine(0, y(totale), l, y(totale), trait);
        }

        boolean clip = progres < 1f;
        if (clip) {
            k.save();
            k.clipRect(0, 0, l * progres, getHeight());
        }
        trait.setColor(alpha(couleurCourante, 0x66));
        tracer(k, points(max, l), false);
        trait.setColor(couleurCourante);
        trait.setStrokeWidth(dp(2));
        tracer(k, points(moy, l), true);

        if (PcTexte.ok(piT) && PcTexte.ok(piV) && piT >= x0 && piT <= x1) {
            float px = x(piT, l), py = y(piV);
            plein.setColor(Jetons.PAGE);
            k.drawCircle(px, py, dp(6), plein);
            plein.setColor(Jetons.ENCRE);
            k.drawCircle(px, py, dp(3.5f), plein);
        }
        if (clip) k.restore();

        float audessus = dp(4) + lib.descent();
        for (double v = pasGo; v < plafond; v += pasGo) etiquette(k, PcTexte.nombre(v) + PcTexte.NB + "Go", dp(2), y(v) - audessus);
        if (PcTexte.ok(totale)) {
            String s = "mémoire totale " + PcTexte.nombre(totale, 1) + PcTexte.NB + "Go";
            etiquette(k, s, l - lib.measureText(s) - dp(2), y(totale) - audessus);
        }

        double gp = PcTexte.pasGraduation(x0, x1);
        float base = sol + dp(8) - lib.ascent(), droite = -Float.MAX_VALUE;
        for (double u : PcTexte.graduations(x0, x1, gp)) {
            String s = PcTexte.graduation(u, gp, x0, x1);
            float w = lib.measureText(s), xu = x(u, l), q = xu / l;
            float g = Math.max(0, Math.min(l - w, q < 0.06f ? xu : q > 0.94f ? xu - w : xu - w / 2));
            if (s.isEmpty() || g < droite + dp(8)) continue;
            k.drawText(s, g, base, lib);
            droite = g + w;
        }

        if (selection >= 0 && selection < t.length) dessinerSelection(k, l, sol);
    }

    /** Indice valide le plus proche de l'abscisse x, ou -1 si aucun point n'est disponible. */
    private int indexProche(float x) {
        int l = getWidth();
        if (l <= 0 || !(x1 > x0)) return -1;
        double u = x0 + (Math.max(0f, Math.min(l, x)) / l) * (x1 - x0);
        int meilleur = -1;
        double distMin = Double.MAX_VALUE;
        for (int i = 0; i < t.length; i++) {
            if (!PcTexte.ok(t[i])) continue;
            boolean okMoy = i < moy.length && PcTexte.ok(moy[i]);
            boolean okMax = i < max.length && PcTexte.ok(max[i]);
            if (!okMoy && !okMax) continue;
            double centre = t[i] + pas / 2;
            if (centre < x0 || centre > x1) continue;
            double d = Math.abs(centre - u);
            if (d < distMin) {
                distMin = d;
                meilleur = i;
            }
        }
        return meilleur;
    }

    /** Repère vertical, points surlignés et étiquette de lecture pour l'indice sélectionné. */
    private void dessinerSelection(Canvas k, float l, float sol) {
        double centre = t[selection] + pas / 2;
        float cx = x(centre, l);

        trait.setColor(alpha(Jetons.ENCRE, 0x44));
        trait.setStrokeWidth(Math.max(1, dp(1)));
        k.drawLine(cx, haut, cx, sol, trait);

        boolean okMax = selection < max.length && PcTexte.ok(max[selection]);
        boolean okMoy = selection < moy.length && PcTexte.ok(moy[selection]);
        if (okMax) {
            float pyMax = y(max[selection]);
            plein.setColor(Jetons.PAGE);
            k.drawCircle(cx, pyMax, dp(4), plein);
            plein.setColor(alpha(couleurCourante, 0x88));
            k.drawCircle(cx, pyMax, dp(2.5f), plein);
        }
        if (okMoy) {
            float pyMoy = y(moy[selection]);
            plein.setColor(Jetons.PAGE);
            k.drawCircle(cx, pyMoy, dp(6), plein);
            plein.setColor(couleurCourante);
            k.drawCircle(cx, pyMoy, dp(3.5f), plein);
        }

        String h = x1 - x0 > 86400 ? PcTexte.jourCourt(centre) + " " + PcTexte.heure(centre) : PcTexte.heure(centre);
        String sep = " \u00b7 ";
        String sMoy = okMoy ? "moy. " + PcTexte.nombre(moy[selection], 1) + PcTexte.NB + "Go" : "";
        boolean avecMax = okMax && (!okMoy || Math.abs(max[selection] - moy[selection]) >= 0.05);
        String sMax = avecMax ? "max " + PcTexte.nombre(max[selection], 1) + PcTexte.NB + "Go" : "";

        float wH = bulleEnc.measureText(h);
        float wSep = bulleSec.measureText(sep);
        float w = wH;
        if (!sMoy.isEmpty()) w += wSep + bulleVert.measureText(sMoy);
        if (!sMax.isEmpty()) w += wSep + bulleSec.measureText(sMax);

        float padX = dp(8), padY = dp(3);
        float boxW = w + 2 * padX;
        float boxH = (bulleEnc.descent() - bulleEnc.ascent()) + 2 * padY;
        float gx = Math.max(dp(2), Math.min(l - boxW - dp(2), cx - boxW / 2f));
        if (boxW > l - dp(4)) gx = Math.max(0, (l - boxW) / 2f);
        float gy = dp(2);

        bulleRect.set(gx, gy, gx + boxW, gy + boxH);
        plein.setColor(Jetons.PAGE);
        k.drawRoundRect(bulleRect, dp(6), dp(6), plein);
        trait.setColor(Jetons.FILET);
        trait.setStrokeWidth(Math.max(1, dp(1)));
        k.drawRoundRect(bulleRect, dp(6), dp(6), trait);

        float tx = gx + padX;
        float ty = gy + padY - bulleEnc.ascent();
        k.drawText(h, tx, ty, bulleEnc);
        tx += wH;
        if (!sMoy.isEmpty()) {
            k.drawText(sep, tx, ty, bulleSec);
            tx += wSep;
            k.drawText(sMoy, tx, ty, bulleVert);
            tx += bulleVert.measureText(sMoy);
        }
        if (!sMax.isEmpty()) {
            k.drawText(sep, tx, ty, bulleSec);
            tx += wSep;
            k.drawText(sMax, tx, ty, bulleSec);
        }
    }

    private void reinitialiserSelection() {
        if (selection != -1) {
            selection = -1;
            invalidate();
        }
        pointerId = MotionEvent.INVALID_POINTER_ID;
        ViewParent parent = getParent();
        if (parent != null) parent.requestDisallowInterceptTouchEvent(false);
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (!PcTexte.ok(ymax) || !(x1 > x0) || getWidth() <= 0) return false;
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                pointerId = ev.getPointerId(0);
                downX = ev.getX();
                downY = ev.getY();
                glisseHorizontal = false;
                int idx = indexProche(downX);
                if (idx < 0) return false;
                selection = idx;
                ViewParent parent = getParent();
                if (parent != null) parent.requestDisallowInterceptTouchEvent(true);
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                int p = ev.findPointerIndex(pointerId);
                if (p < 0) return false;
                float x = ev.getX(p), y = ev.getY(p);
                float dx = x - downX, dy = y - downY;
                if (!glisseHorizontal) {
                    // Laisse le ScrollView reprendre la main sur un geste nettement vertical
                    if (Math.abs(dy) > touchSlop && Math.abs(dy) > Math.abs(dx) * 1.25f) {
                        reinitialiserSelection();
                        return false;
                    }
                    if (Math.abs(dx) > touchSlop) glisseHorizontal = true;
                }
                int idx = indexProche(x);
                if (idx >= 0 && idx != selection) {
                    if (selection >= 0) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    selection = idx;
                    invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_POINTER_UP: {
                if (ev.getPointerId(ev.getActionIndex()) == pointerId) reinitialiserSelection();
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                reinitialiserSelection();
                return true;
            }
            default:
                return super.onTouchEvent(ev);
        }
    }
}
