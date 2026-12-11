package pc.faucon.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.AdapterView;
import android.widget.HorizontalScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.function.IntConsumer;

/**
 * Panneaux plein écran de la liaison directe, ouverts depuis l'onglet PC : Traitements (la file de Faucon),
 * Nettoyage guidé, Statistiques et Réglages du PC. Chacun ne sonde le PC que tant qu'il est ouvert et que Faucon est
 * à l'écran ; son état (cases cochées, journaux ouverts, jour choisi) vit hors des vues, qui sont refaites quand les
 * données changent. Toute action qui arrête ou supprime est confirmée en nommant sa cible, puis le message rendu par
 * le PC s'affiche.
 */
final class Panneaux {
    private Panneaux() {}

    static final int WC = ViewGroup.LayoutParams.WRAP_CONTENT, MP = ViewGroup.LayoutParams.MATCH_PARENT;

    /** Faucon passe à l'écran (onStart) ou le quitte (onStop) : les panneaux ouverts reprennent ou cessent de sonder. */
    static void premierPlan(boolean oui) {
        Panneau.enAvant = oui;
        for (Panneau p : new ArrayList<>(Panneau.actifs)) p.relancer();
    }

    /** Base : fenêtre plein écran, en-tête (titre, état, Fermer), corps défilant, minuterie tant qu'il est ouvert. */
    abstract static class Panneau {
        final Context c;
        final LiaisonDirecte direct;
        final Dialog fenetre;
        final LinearLayout racine, corps;
        final TextView etat;
        private final Handler h = new Handler(Looper.getMainLooper());
        private final Runnable tic = this::tic;
        private final long periode;
        boolean ouvert;
        static final List<Panneau> actifs = new ArrayList<>();
        static boolean enAvant = true;

        Panneau(Context c, LiaisonDirecte direct, String titre, long periode) {
            this.c = c;
            this.direct = direct;
            this.periode = periode;
            fenetre = new Dialog(c, android.R.style.Theme_DeviceDefault_Light_NoActionBar);
            racine = new LinearLayout(c);
            racine.setOrientation(LinearLayout.VERTICAL);
            racine.setBackgroundColor(Jetons.PAGE);
            if (Build.VERSION.SDK_INT >= 35) {   // bord à bord, comme l'activité : barres et découpe en marges
                racine.setOnApplyWindowInsetsListener((v, ins) -> {
                    Insets b = ins.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()
                            | WindowInsets.Type.ime());
                    v.setPadding(b.left, b.top, b.right, b.bottom);
                    return WindowInsets.CONSUMED;
                });
            }
            LinearLayout tete = new LinearLayout(c);
            tete.setOrientation(LinearLayout.VERTICAL);
            tete.setPadding(dp(16), dp(12), dp(16), dp(12));
            LinearLayout r = rang();
            TextView t = Vues.titre(c, 20, Jetons.ENCRE);
            t.setText(titre);
            r.addView(t, new LinearLayout.LayoutParams(0, WC, 1));
            r.addView(lien("Fermer", "Fermer " + titre, fenetre::dismiss));
            tete.addView(r);
            etat = Vues.texte(c, 13, Jetons.ENCRE2);
            Vues.interligne(etat, 4);
            tete.addView(etat);
            racine.addView(tete);
            View filet = new View(c);
            filet.setBackgroundColor(Jetons.FILET);
            racine.addView(filet, new LinearLayout.LayoutParams(MP, Math.max(1, dp(1))));
            ScrollView defile = new ScrollView(c);
            corps = new LinearLayout(c);
            corps.setOrientation(LinearLayout.VERTICAL);
            corps.setPadding(dp(16), dp(12), dp(16), dp(24));
            defile.addView(corps);
            racine.addView(defile, new LinearLayout.LayoutParams(MP, 0, 1));
            fenetre.setContentView(racine);
            fenetre.setOnDismissListener(d -> {
                ouvert = false;
                actifs.remove(this);
                h.removeCallbacksAndMessages(null);
            });
        }

        void ouvrir() {
            ouvert = true;
            actifs.add(this);
            fenetre.show();
            Vues.entree(corps);
            h.post(tic);
        }

        private void relancer() {
            h.removeCallbacks(tic);
            if (ouvert && enAvant) h.post(tic);
        }

        private void tic() {
            h.removeCallbacks(tic);
            if (!ouvert || !enAvant) return;
            charger();
            if (periode > 0) h.postDelayed(tic, periode);
        }

        /** Relecture rapprochée, après une action. */
        void bientot() {
            h.removeCallbacks(tic);
            if (ouvert) h.postDelayed(tic, 800);
        }

        abstract void charger();

        // ------------------------------------------------------------ outils partagés

        int dp(float v) {
            return Jetons.dp(c, v);
        }

        LinearLayout rang() {
            LinearLayout r = new LinearLayout(c);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setGravity(Gravity.CENTER_VERTICAL);
            return r;
        }

        LinearLayout pile() {
            LinearLayout p = new LinearLayout(c);
            p.setOrientation(LinearLayout.VERTICAL);
            return p;
        }

        TextView texte(CharSequence s, float sp, int couleur, boolean gras) {
            TextView t = gras ? Vues.titre(c, sp, couleur) : Vues.texte(c, sp, couleur);
            t.setText(s);
            return t;
        }

        void ajouter(LinearLayout parent, View v, int hautDp) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MP, WC);
            lp.topMargin = dp(hautDp);
            parent.addView(v, lp);
        }

        Button lien(String libelle, String description, Runnable geste) {
            Button b = Vues.lien(c, libelle);
            b.setContentDescription(description);
            b.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                geste.run();
            });
            return b;
        }

        Button bouton(String libelle, boolean principal, Runnable geste) {
            Button b = Vues.bouton(c, libelle, principal);
            b.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                geste.run();
            });
            return b;
        }

        View boutons(List<Button> liste) {
            LinearLayout r = rang();
            for (Button b : liste) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WC, WC);
                lp.setMarginEnd(dp(4));
                r.addView(b, lp);
            }
            return r;
        }

        View filet() {
            View f = new View(c);
            f.setBackgroundColor(Jetons.FILET);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MP, Math.max(1, dp(1)));
            lp.topMargin = dp(12);
            f.setLayoutParams(lp);
            return f;
        }

        void confirmer(String titre, String texte, String oui, Runnable geste) {
            new AlertDialog.Builder(c).setTitle(titre).setMessage(texte)
                    .setPositiveButton(oui, (d, k) -> geste.run())
                    .setNegativeButton("Annuler", null)
                    .show();
        }

        /** Le message rendu par le PC, sinon ce que dit le code de retour ; puis relecture rapprochée. */
        void resultat(int code, JSONObject r, String siRien) {
            String m = StatutPc.txt(r.opt("message"), 300);
            if (m.isEmpty()) {
                if (code == 200) m = r.optBoolean("ok", false) ? siRien : "Le PC n'a rien fait.";
                else if (code == 0) m = "Le PC ne répond pas : " + Lien.quelleErreur(r) + ".";
                else m = "Le PC refuse (" + code + ") : " + Lien.quelleErreur(r) + ".";
            }
            Vues.dire(c, m);
            bientot();
        }

        /** Une lecture qui échoue : dite dans l'état, l'affichage précédent reste. */
        boolean echec(int code, JSONObject r) {
            if (code == 200 && !r.has("erreur")) return false;
            etat.setText(code == 0 ? "Le PC ne répond pas : " + Lien.quelleErreur(r) + "."
                    : "Le PC refuse (" + code + ") : " + Lien.quelleErreur(r) + ".");
            etat.setTextColor(Jetons.OCRE);
            return true;
        }

        static String quand(double s) {
            return s > 0 ? new SimpleDateFormat("dd/MM HH:mm", Locale.FRANCE).format(new Date((long) (s * 1000))) : "";
        }
    }

    // ================================================================ Traitements

    static final class Traitements extends Panneau {
        private static final String[][] ETATS = {
                {"attente", "En attente"}, {"en_cours", "En cours"}, {"termine", "Terminé"}, {"echec", "Échec"},
                {"annule", "Annulé"}};
        private final Set<String> journaux = new HashSet<>();
        private final Map<String, TextView> boites = new HashMap<>();
        private final LinearLayout liste, ajout;
        private final SeekBar ram;
        private final TextView ramTexte;
        private final NumberPicker nuitDe, nuitA;
        private final EditText commande, dossier, nom;
        private final Spinner mode;
        private String signature = "";
        private boolean reglagesLus;

        Traitements(Context c, LiaisonDirecte direct) {
            super(c, direct, "Traitements", 3_000);
            etat.setText("Lecture de la file...");
            liste = pile();
            corps.addView(liste);

            // ajout : seulement si la passerelle l'autorise (passerelle.json, ajouter_traitement)
            ajout = pile();
            ajout.setVisibility(View.GONE);
            ajouter(ajout, filet(), 0);
            ajouter(ajout, texte("Ajouter un traitement", 17, Jetons.ENCRE, true), 16);
            commande = champ("Commande à lancer sur le PC", true);
            dossier = champ("Dossier de travail (facultatif)", false);
            nom = champ("Nom (facultatif)", false);
            mode = new Spinner(c);
            mode.setAdapter(new ArrayAdapter<>(c, android.R.layout.simple_spinner_dropdown_item,
                    new String[]{"Dès que la mémoire le permet", "La nuit"}));   // les deux modes de Faucon
            ajouter(ajout, commande, 8);
            ajouter(ajout, dossier, 8);
            ajouter(ajout, nom, 8);
            ajouter(ajout, mode, 8);
            ajouter(ajout, boutons(java.util.Collections.singletonList(bouton("Ajouter à la file", true, this::ajouterTraitement))), 8);
            corps.addView(ajout);

            // réglages de la file
            LinearLayout reglages = pile();
            ajouter(reglages, filet(), 0);
            ajouter(reglages, texte("Réglages de la file", 17, Jetons.ENCRE, true), 16);
            ramTexte = texte("", 14, Jetons.ENCRE2, false);
            ajouter(reglages, ramTexte, 8);
            ram = new SeekBar(c);
            ram.setMax(65);   // 30 à 95 %
            ram.setContentDescription("Seuil de mémoire pour démarrer un traitement");
            ram.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar s, int p, boolean u) {
                    ramTexte.setText("Démarrer un traitement si la mémoire est sous " + (30 + p) + " %");
                }

                @Override
                public void onStartTrackingTouch(SeekBar s) {
                }

                @Override
                public void onStopTrackingTouch(SeekBar s) {
                }
            });
            ajouter(reglages, ram, 4);
            nuitDe = heure("Début de la nuit");
            nuitA = heure("Fin de la nuit");
            LinearLayout nuit = rang();
            nuit.addView(texte("Nuit de ", 14, Jetons.ENCRE2, false));
            nuit.addView(nuitDe);
            nuit.addView(texte(" h à ", 14, Jetons.ENCRE2, false));
            nuit.addView(nuitA);
            nuit.addView(texte(" h", 14, Jetons.ENCRE2, false));
            ajouter(reglages, nuit, 8);
            ajouter(reglages, boutons(java.util.Collections.singletonList(bouton("Enregistrer les réglages", false, this::enregistrer))), 8);
            corps.addView(reglages);

            direct.appeler("GET", "/etat", null, (code, r) -> {
                boolean permis = code == 200 && r.optBoolean("ajouter_traitement", false);
                ajout.setVisibility(permis ? View.VISIBLE : View.GONE);
            });
        }

        private EditText champ(String indice, boolean plusieursLignes) {
            EditText e = new EditText(c);
            e.setHint(indice);
            e.setTextSize(15);
            e.setTextColor(Jetons.ENCRE);
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                    | (plusieursLignes ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
            return e;
        }

        private NumberPicker heure(String description) {
            NumberPicker p = new NumberPicker(c);
            p.setMinValue(0);
            p.setMaxValue(23);
            p.setContentDescription(description);
            return p;
        }

        @Override
        void charger() {
            direct.appeler("GET", "/api/file", null, (code, r) -> {
                if (!ouvert || echec(code, r)) return;
                afficher(r);
            });
            for (String id : new ArrayList<>(journaux)) journal(id);
        }

        private void afficher(JSONObject d) {
            JSONObject s = d.optJSONObject("settings");
            if (s != null && !reglagesLus) {
                reglagesLus = true;
                ram.setProgress(Math.max(0, Math.min(65, s.optInt("ram_max_pct", 75) - 30)));
                ramTexte.setText("Démarrer un traitement si la mémoire est sous " + (30 + ram.getProgress()) + " %");
                nuitDe.setValue(Math.floorMod(s.optInt("night_from", 22), 24));
                nuitA.setValue(Math.floorMod(s.optInt("night_to", 7), 24));
            }
            int seuil = s != null ? s.optInt("ram_max_pct", 75) : 75;
            etat.setTextColor(Jetons.ENCRE2);
            etat.setText("Mémoire " + PcTexte.nombre(d.optDouble("ram_pct", 0)) + " % · "
                    + (d.optBoolean("can_start_now", false) ? "la mémoire permet de lancer un traitement"
                    : "trop chargée pour démarrer (seuil " + seuil + " %)")
                    + (d.optBoolean("night_now", false) ? " · c'est la nuit" : ""));

            List<JSONObject> tous = StatutPc.objets(d.optJSONArray("jobs")), jobs = new ArrayList<>();
            for (JSONObject j : tous) if ("en_cours".equals(j.optString("status"))) jobs.add(j);
            for (JSONObject j : tous) if ("attente".equals(j.optString("status"))) jobs.add(j);
            for (int i = tous.size() - 1; i >= 0; i--) {
                String st = tous.get(i).optString("status");
                if (!"en_cours".equals(st) && !"attente".equals(st)) jobs.add(tous.get(i));
            }
            String sig = jobs.toString() + journaux;
            if (sig.equals(signature)) return;
            signature = sig;
            liste.removeAllViews();
            boites.clear();
            if (jobs.isEmpty()) {
                ajouter(liste, texte("La file est vide.", 15, Jetons.ENCRE2, false), 0);
                return;
            }
            for (JSONObject j : jobs) liste.addView(ligne(j));
            for (String id : journaux) journal(id);
        }

        private static String libelle(String st) {
            for (String[] e : ETATS) if (e[0].equals(st)) return e[1];
            return st;
        }

        private static int couleur(String st) {
            switch (st) {
                case "en_cours": return Jetons.VERT;
                case "termine": return Jetons.OK;
                case "echec": return Jetons.CRITIQUE;
                default: return Jetons.DISCRET;
            }
        }

        static String nomDe(JSONObject j) {
            String n = StatutPc.txt(j.opt("name"), 120);
            String id = j.optString("id", "");
            return n.isEmpty() || "Traitement sans nom".equals(n) ? "Traitement sans nom (" + id + ")" : n;
        }

        private View ligne(JSONObject j) {
            final String id = j.optString("id", ""), st = j.optString("status", ""), nom = nomDe(j);
            LinearLayout l = pile();
            l.setPadding(0, dp(12), 0, dp(4));
            TextView statut = texte(libelle(st), 13, couleur(st), true);
            l.addView(statut);
            ajouter(l, texte(nom, 15, Jetons.ENCRE, true), 2);
            double cree = j.optDouble("created", 0), debut = j.optDouble("started", 0), fin = j.optDouble("ended", 0);
            String meta;
            if ("en_cours".equals(st)) {
                meta = "démarré le " + quand(debut) + " · depuis " + Vues.duree((long) (System.currentTimeMillis() / 1000.0 - debut));
            } else if ("attente".equals(st)) {
                String m = j.optString("mode", "asap");
                meta = "ajouté le " + quand(cree) + " · " + ("nuit".equals(m) ? "attend la nuit"
                        : "force".equals(m) ? "va démarrer dès que la file est libre" : "attend que la mémoire le permette");
            } else {
                meta = fin > 0 ? libelle(st).toLowerCase(Locale.FRANCE) + " le " + quand(fin)
                        + (debut > 0 ? " · durée " + Vues.duree((long) (fin - debut)) : "") : "";
            }
            String detail = StatutPc.txt(j.opt("detail"), 200);
            if (!detail.isEmpty()) meta += (meta.isEmpty() ? "" : " · ") + detail;
            if (!meta.isEmpty()) ajouter(l, texte(meta, 13, Jetons.DISCRET, false), 2);

            List<Button> bs = new ArrayList<>();
            switch (st) {
                case "attente":
                    bs.add(lien("Lancer maintenant", "Lancer maintenant " + nom, () -> agir(id, "lancer_maintenant")));
                    bs.add(lien("Monter", "Monter " + nom + " dans la file", () -> agir(id, "monter")));
                    bs.add(lien("Descendre", "Descendre " + nom + " dans la file", () -> agir(id, "descendre")));
                    bs.add(lien("Annuler", "Annuler " + nom, () -> confirmer("Annuler « " + nom + " » ?",
                            "Il sort de la file d'attente sans avoir été lancé.", "Annuler le traitement",
                            () -> agir(id, "annuler"))));
                    break;
                case "en_cours":
                    bs.add(lien("Arrêter", "Arrêter " + nom, () -> confirmer("Arrêter « " + nom + " » ?",
                            "Il s'interrompt tout de suite sur le PC ; ce qu'il n'a pas encore enregistré sera perdu.",
                            "Arrêter", () -> agir(id, "arreter"))));
                    break;
                case "annule":
                    bs.add(lien("Remettre en file", "Remettre " + nom + " en file", () -> agir(id, "relancer")));
                    break;
                case "termine":
                case "echec":
                    bs.add(lien("Relancer", "Relancer " + nom, () -> agir(id, "relancer")));
                    break;
                default:
                    break;
            }
            if (!"attente".equals(st)) {
                boolean ouvertJ = journaux.contains(id);
                bs.add(lien(ouvertJ ? "Masquer le journal" : "Journal", "Journal de " + nom, () -> {
                    if (!journaux.remove(id)) journaux.add(id);
                    signature = "";
                    charger();
                }));
            }
            if (!bs.isEmpty()) {
                android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(c);
                hs.setHorizontalScrollBarEnabled(false);
                hs.addView(boutons(bs));
                ajouter(l, hs, 4);
            }
            if (journaux.contains(id)) {
                TextView boite = texte("Lecture du journal...", 12, Jetons.ENCRE, false);
                boite.setTypeface(Typeface.MONOSPACE);
                boite.setTextIsSelectable(true);
                boite.setBackgroundColor(Jetons.SURFACE);
                boite.setPadding(dp(8), dp(8), dp(8), dp(8));
                boites.put(id, boite);
                ajouter(l, boite, 4);
            }
            ajouter(l, filet(), 8);
            return l;
        }

        private void journal(String id) {
            if (!id.matches("[0-9a-f]{8}")) return;
            direct.appeler("GET", "/api/file/journal?id=" + id, null, (code, r) -> {
                TextView b = boites.get(id);
                if (b == null) return;
                if (code != 200 || r.has("erreur")) {
                    b.setText("Journal indisponible.");
                    return;
                }
                String t = r.optString("log", "");
                if (t.length() > 20_000) t = t.substring(t.length() - 20_000);   // la fin, la plus utile
                b.setText(t.isEmpty() ? "(journal vide pour l'instant)" : t);
            });
        }

        private void agir(String id, String action) {
            JSONObject corps = new JSONObject();
            try {
                corps.put("id", id).put("action", action);
            } catch (JSONException e) {
                return;
            }
            direct.appeler("POST", "/api/file/action", corps, (code, r) -> {
                signature = "";
                resultat(code, r, "C'est fait.");
            });
        }

        private void enregistrer() {
            JSONObject corps = new JSONObject();
            try {
                corps.put("ram_max_pct", 30 + ram.getProgress()).put("night_from", nuitDe.getValue())
                        .put("night_to", nuitA.getValue());
            } catch (JSONException e) {
                return;
            }
            direct.appeler("POST", "/api/file/reglages", corps, (code, r) -> {
                reglagesLus = false;
                resultat(code, r, "Réglages de la file enregistrés.");
            });
        }

        private void ajouterTraitement() {
            final String cmd = commande.getText().toString().trim();
            if (cmd.isEmpty()) {
                Vues.dire(c, "Indique la commande à lancer.");
                return;
            }
            final String dos = dossier.getText().toString().trim(), n = nom.getText().toString().trim();
            final int k = Math.max(0, mode.getSelectedItemPosition());
            final String m = k == 1 ? "nuit" : "asap";
            confirmer("Ajouter « " + (n.isEmpty() ? cmd : n) + " » à la file du PC ?",
                    "Faucon lancera cette commande sur le PC :\n" + cmd + "\n\nDossier : "
                            + (dos.isEmpty() ? "ton dossier personnel" : dos) + "\nQuand : "
                            + (k == 1 ? "la nuit" : "dès que la mémoire le permet"), "Ajouter", () -> {
                        JSONObject corps = new JSONObject();
                        try {
                            corps.put("command", cmd).put("mode", m);
                            if (!dos.isEmpty()) corps.put("cwd", dos);
                            if (!n.isEmpty()) corps.put("name", n);
                        } catch (JSONException e) {
                            return;
                        }
                        direct.appeler("POST", "/api/file/ajouter", corps, (code, r) -> {
                            if (code == 200 && r.optBoolean("ok", false)) {
                                commande.setText("");
                                nom.setText("");
                            }
                            signature = "";
                            resultat(code, r, "Ajouté à la file.");
                        });
                    });
        }
    }

    // ================================================================ Nettoyage

    static final class Nettoyage extends Panneau {
        private static final String[][] CATS = {
                {"regen", "Dossiers de projets régénérables", "node_modules, .next, target : ils se recréent avec npm"
                        + " install ou cargo build. Coche ceux des projets inactifs."},
                {"big", "Gros fichiers anciens", "500 Mo et plus, pas modifiés depuis 3 mois. Vérifie avant de"
                        + " supprimer (archives, vidéos, sauvegardes)."},
                {"dupes", "Doublons", "Fichiers identiques au contenu près. Faucon garde le plus ancien et propose les copies."},
                {"installers", "Installateurs déjà téléchargés", "Fichiers .exe, .msi, .iso de plus d'un mois dans"
                        + " Téléchargements."}};
        private final Map<String, Long> choix = new LinkedHashMap<>();
        private final Set<String> ouverts = new HashSet<>(Arrays.asList("regen", "big"));
        private final Map<String, CheckBox> cases = new HashMap<>();
        private final LinearLayout groupes;
        private final Button analyser;
        private final View barre;
        private final TextView selection;
        private JSONObject donnees;
        private String signature = "";
        private boolean relire = true;

        Nettoyage(Context c, LiaisonDirecte direct) {
            super(c, direct, "Nettoyage", 2_500);
            etat.setText("Lecture de la dernière analyse...");
            analyser = bouton("Analyser maintenant", true, this::analyser);
            corps.addView(boutons(java.util.Collections.singletonList(analyser)));
            groupes = pile();
            corps.addView(groupes);

            LinearLayout b = new LinearLayout(c);
            b.setOrientation(LinearLayout.VERTICAL);
            b.setBackgroundColor(Jetons.SURFACE);
            b.setPadding(dp(16), dp(8), dp(16), dp(8));
            selection = texte("", 14, Jetons.ENCRE, true);
            b.addView(selection);
            List<Button> bs = new ArrayList<>();
            bs.add(bouton("Envoyer à la corbeille", true, this::envoyer));
            bs.add(lien("Tout décocher", "Tout décocher", () -> {
                choix.clear();
                synchroniser();
            }));
            b.addView(boutons(bs));
            barre = b;
            barre.setVisibility(View.GONE);
            racine.addView(barre);
        }

        @Override
        void charger() {
            if (donnees != null && !relire && !enCours()) return;   // rien ne change sans analyse en cours
            direct.appeler("GET", "/api/nettoyage", null, (code, r) -> {
                if (!ouvert || echec(code, r)) return;
                relire = false;
                donnees = r;
                afficher();
            });
        }

        private boolean enCours() {
            JSONObject p = donnees != null ? donnees.optJSONObject("progress") : null;
            return p != null && p.optBoolean("running", false);
        }

        private JSONObject resultat() {
            return donnees != null ? donnees.optJSONObject("result") : null;
        }

        /** Les éléments d'une catégorie ; les doublons à plat, une ligne par copie. */
        private List<JSONObject> elements(String cat) {
            List<JSONObject> l = new ArrayList<>();
            JSONObject r = resultat();
            if (r == null) return l;
            if (!"dupes".equals(cat)) return StatutPc.objets(r.optJSONArray(cat));
            for (JSONObject d : StatutPc.objets(r.optJSONArray("dupes"))) {
                JSONArray copies = d.optJSONArray("copies");
                for (int i = 0; copies != null && i < copies.length(); i++) {
                    try {
                        l.add(new JSONObject().put("path", copies.optString(i)).put("size", d.optLong("size"))
                                .put("keep", d.optString("keep")));
                    } catch (JSONException e) {
                        // clés non nulles : n'arrive pas
                    }
                }
            }
            return l;
        }

        private void afficher() {
            JSONObject p = donnees.optJSONObject("progress"), r = resultat();
            boolean cours = enCours();
            etat.setTextColor(Jetons.ENCRE2);
            etat.setText(cours ? "Analyse en cours... " + PcTexte.nombre(p.optDouble("files", 0)) + " fichiers"
                    : r != null ? "Analysé le " + quand(r.optDouble("time", 0)) : "Pas encore analysé");
            Vues.activer(analyser, !cours);
            analyser.setText(r != null ? "Analyser à nouveau" : "Analyser maintenant");
            String sig = (r != null ? r.optDouble("time", 0) : 0) + " " + cours + " " + ouverts;
            if (!sig.equals(signature)) {
                signature = sig;
                Set<String> presents = new HashSet<>();   // une coche qui n'est plus dans l'analyse tombe
                for (String[] cat : CATS) for (JSONObject x : elements(cat[0])) presents.add(x.optString("path"));
                for (Iterator<String> it = choix.keySet().iterator(); it.hasNext(); ) {
                    if (!presents.contains(it.next())) it.remove();
                }
                groupes.removeAllViews();
                cases.clear();
                if (r == null) {
                    if (!cours) {
                        ajouter(groupes, texte("Lance la première analyse : elle parcourt Documents, Bureau,"
                                + " Téléchargements, Vidéos, Images et Musique en arrière-plan (2 à 5 minutes), sans"
                                + " ralentir le PC.", 15, Jetons.ENCRE2, false), 16);
                    }
                } else {
                    for (String[] cat : CATS) groupes.addView(groupe(cat));
                }
            }
            synchroniser();
        }

        private View groupe(String[] cat) {
            final String cle = cat[0];
            List<JSONObject> liste = elements(cle);
            long total = 0;
            for (JSONObject x : liste) total += x.optLong("size", 0);
            LinearLayout g = pile();
            ajouter(g, filet(), 8);
            LinearLayout tete = rang();
            boolean ouvert = ouverts.contains(cle);
            TextView titre = texte((ouvert ? "▾ " : "▸ ") + cat[1], 16, Jetons.ENCRE, true);
            titre.setOnClickListener(v -> {
                if (!ouverts.remove(cle)) ouverts.add(cle);
                signature = "";
                afficher();
            });
            titre.setContentDescription(cat[1] + (ouvert ? ", ouvert" : ", fermé"));
            tete.addView(titre, new LinearLayout.LayoutParams(0, WC, 1));
            tete.addView(texte(liste.size() + " · " + Vues.taille(total), 13, Jetons.DISCRET, false));
            ajouter(g, tete, 12);
            ajouter(g, texte(cat[2], 13, Jetons.ENCRE2, false), 4);
            if (!liste.isEmpty()) {
                ajouter(g, boutons(java.util.Collections.singletonList(lien("Tout cocher", "Tout cocher : " + cat[1], () -> {
                    boolean saute = false;
                    for (JSONObject x : elements(cle)) {
                        if ("regen".equals(cle) && x.has("idle_days") && !x.isNull("idle_days") && x.optInt("idle_days") <= 7) {
                            saute = true;
                            continue;
                        }
                        choix.put(x.optString("path"), x.optLong("size", 0));
                    }
                    ouverts.add(cle);
                    signature = "";
                    afficher();
                    if (saute) Vues.dire(c, "Les projets utilisés cette semaine n'ont pas été cochés.");
                }))), 4);
            }
            if (ouvert) {
                if (liste.isEmpty()) ajouter(g, texte("Rien à signaler.", 14, Jetons.DISCRET, false), 4);
                for (JSONObject x : liste) g.addView(ligne(cle, x));
            }
            return g;
        }

        private static String age(int j) {
            return j < 1 ? "aujourd'hui" : j < 60 ? j + " j" : j < 730 ? Math.round(j / 30.0) + " mois"
                    : PcTexte.nombre(j / 365.0, 1) + " ans";
        }

        private View ligne(String cat, JSONObject x) {
            final String chemin = x.optString("path", "");
            final long taille = x.optLong("size", 0);
            int i = chemin.lastIndexOf('\\');
            String nom = i >= 0 ? chemin.substring(i + 1) : chemin, dossier = i > 0 ? chemin.substring(0, i) : "";
            String meta;
            String titre = nom;
            switch (cat) {
                case "regen": {
                    titre = StatutPc.txt(x.opt("project"), 80) + " › " + nom;
                    boolean inconnu = !x.has("idle_days") || x.isNull("idle_days");
                    int j = x.optInt("idle_days", 0);
                    meta = (inconnu ? "" : j <= 7 ? "utilisé il y a " + age(j) : "inactif depuis " + age(j))
                            + " · se régénère avec " + StatutPc.txt(x.opt("regen"), 40);
                    break;
                }
                case "dupes":
                    meta = dossier + " · copie de " + x.optString("keep");
                    break;
                default:
                    meta = dossier + " · modifié il y a " + age(x.optInt("age_days", 0));
                    break;
            }
            LinearLayout r = rang();
            r.setPadding(0, dp(8), 0, dp(8));
            CheckBox cb = new CheckBox(c);
            cb.setChecked(choix.containsKey(chemin));
            cb.setContentDescription(titre);
            cb.setOnCheckedChangeListener((b, oui) -> {
                if (oui) choix.put(chemin, taille);
                else choix.remove(chemin);
                synchroniser();
            });
            cases.put(chemin, cb);
            r.addView(cb);
            LinearLayout col = pile();
            col.addView(texte(titre, 14, Jetons.ENCRE, true));
            col.addView(texte(meta, 12, Jetons.DISCRET, false));
            r.addView(col, new LinearLayout.LayoutParams(0, WC, 1));
            TextView t = texte(Vues.taille(taille), 13, Jetons.ENCRE, false);
            t.setPadding(dp(8), 0, 0, 0);
            r.addView(t);
            r.setOnClickListener(v -> cb.toggle());
            return r;
        }

        private long totalChoisi() {
            long t = 0;
            for (long v : choix.values()) t += v;
            return t;
        }

        private void synchroniser() {
            for (Map.Entry<String, CheckBox> e : cases.entrySet()) {
                boolean oui = choix.containsKey(e.getKey());
                if (e.getValue().isChecked() != oui) e.getValue().setChecked(oui);
            }
            int n = choix.size();
            selection.setText(n + (n > 1 ? " éléments sélectionnés" : " élément sélectionné") + " · " + Vues.taille(totalChoisi()));
            if ((n > 0) != (barre.getVisibility() == View.VISIBLE)) {
                barre.setVisibility(n > 0 ? View.VISIBLE : View.GONE);
                if (n > 0) Vues.entree(barre);
            }
        }

        private void analyser() {
            direct.appeler("POST", "/api/nettoyage/analyser", new JSONObject(), (code, r) -> {
                relire = true;
                resultat(code, r, "Analyse lancée en arrière-plan.");
            });
        }

        private void envoyer() {
            final int n = choix.size();
            if (n == 0) return;
            final List<String> chemins = new ArrayList<>(choix.keySet());
            confirmer("Envoyer " + n + (n > 1 ? " éléments" : " élément") + " à la corbeille du PC ?",
                    Vues.taille(totalChoisi()) + " au total. Ils restent récupérables dans la corbeille tant que tu"
                            + " ne la vides pas.", "Envoyer à la corbeille", () -> {
                        JSONObject corps = new JSONObject();
                        try {
                            corps.put("paths", new JSONArray(chemins));
                        } catch (JSONException e) {
                            return;
                        }
                        direct.appeler("POST", "/api/nettoyage/supprimer", corps, (code, r) -> {
                            if (code == 200 && r.optBoolean("ok", false)) choix.clear();
                            relire = true;
                            signature = "";
                            resultat(code, r, "Envoyé à la corbeille.");
                        });
                    });
        }
    }

    // ================================================================ Statistiques

    /** Code de demande d'ACTION_CREATE_DOCUMENT ; le retour passe par Principal.onActivityResult. */
    static final int EXPORT_CSV = 0x4653;
    private static byte[] csvEnAttente;

    /** Retour d'ACTION_CREATE_DOCUMENT : écrit le CSV préparé à l'adresse choisie, sans permission de stockage. */
    static void exporter(Activity a, int resultat, Intent donnees) {
        final byte[] octets = csvEnAttente;
        csvEnAttente = null;
        if (resultat != Activity.RESULT_OK || donnees == null || donnees.getData() == null || octets == null) return;
        final Uri adresse = donnees.getData();
        final Context app = a.getApplicationContext();
        new Thread(() -> {
            boolean ok;
            try (OutputStream o = app.getContentResolver().openOutputStream(adresse, "w")) {
                if (o == null) throw new IOException("pas de flux");
                o.write(octets);
                ok = true;
            } catch (IOException | SecurityException e) {
                ok = false;
            }
            final boolean fait = ok;
            new Handler(Looper.getMainLooper()).post(() ->
                    Vues.dire(app, fait ? "Fichier CSV enregistré." : "Le fichier n'a pas pu être enregistré."));
        }).start();
    }

    static String encoder(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8").replace("+", "%20").replace("*", "%2A");
        } catch (java.io.UnsupportedEncodingException e) {
            return "";
        }
    }

    static final class Stats extends Panneau {
        private static final long[] DUREES = {3600, 6 * 3600, 86400, 7 * 86400, 30 * 86400};
        private static final String[] NOMS = {"1 h", "6 h", "24 h", "7 jours", "30 jours"};
        private static final String[] MOIS = {"janv.", "févr.", "mars", "avr.", "mai", "juin", "juil.", "août",
                "sept.", "oct.", "nov.", "déc."};
        private boolean modeJour = true, relire = true, animer = true;
        private String jour = LocalDate.now().toString(), appli, comparee = "";
        private int duree = 2, demande, demandeAppli;
        private long de, a;
        private JSONObject donnees, calendrier, bilan, histA, histB;
        private final Button pJour, pPeriode, lendemain;
        private final List<Button> pDurees = new ArrayList<>();
        private final View navJour, choixDuree;
        private final TextView titreJour;
        private final LinearLayout contenu;
        private LinearLayout blocHistorique;

        Stats(Context c, LiaisonDirecte direct) {
            super(c, direct, "Statistiques", 60_000);
            etat.setText("Lecture des statistiques...");
            LinearLayout modes = rang();
            pJour = Vues.pastille(c, "Journée");
            pPeriode = Vues.pastille(c, "Période");
            pJour.setOnClickListener(v -> mode(true));
            pPeriode.setOnClickListener(v -> mode(false));
            modes.addView(pJour);
            modes.addView(pPeriode);
            modes.addView(new View(c), new LinearLayout.LayoutParams(0, 1, 1));
            modes.addView(lien("Exporter en CSV", "Exporter ces statistiques en CSV", this::exporterCsv));
            corps.addView(modes);

            LinearLayout nav = rang();
            nav.addView(lien("‹ Veille", "Jour précédent", () -> decaler(-1)));
            titreJour = texte("", 15, Jetons.ENCRE, true);
            titreJour.setGravity(Gravity.CENTER);
            nav.addView(titreJour, new LinearLayout.LayoutParams(0, WC, 1));
            lendemain = lien("Lendemain ›", "Jour suivant", () -> decaler(1));
            nav.addView(lendemain);
            navJour = nav;
            ajouter(corps, nav, 4);

            LinearLayout ds = rang();
            for (int i = 0; i < NOMS.length; i++) {
                final int k = i;
                Button b = Vues.pastille(c, NOMS[i]);
                b.setContentDescription("Période de " + NOMS[i]);
                b.setOnClickListener(v -> {
                    duree = k;
                    nouvelleLecture();
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WC, WC);
                lp.setMarginEnd(dp(4));
                ds.addView(b, lp);
                pDurees.add(b);
            }
            HorizontalScrollView hs = new HorizontalScrollView(c);
            hs.setHorizontalScrollBarEnabled(false);
            hs.addView(ds);
            choixDuree = hs;
            ajouter(corps, hs, 4);

            contenu = pile();
            ajouter(corps, contenu, 12);
            majChoix();
        }

        private void mode(boolean j) {
            if (modeJour == j) return;
            modeJour = j;
            nouvelleLecture();
        }

        private void decaler(int n) {
            LocalDate d = LocalDate.parse(jour).plusDays(n);
            if (d.isAfter(LocalDate.now())) return;
            jour = d.toString();
            nouvelleLecture();
        }

        private void nouvelleLecture() {
            relire = true;
            animer = true;
            majChoix();
            etat.setTextColor(Jetons.ENCRE2);
            etat.setText("Lecture des statistiques...");
            charger();
        }

        private static long minuit(LocalDate d) {
            return d.atStartOfDay(ZoneId.systemDefault()).toEpochSecond();
        }

        private void majChoix() {
            Vues.choisir(pJour, modeJour);
            Vues.choisir(pPeriode, !modeJour);
            navJour.setVisibility(modeJour ? View.VISIBLE : View.GONE);
            choixDuree.setVisibility(modeJour ? View.GONE : View.VISIBLE);
            for (int i = 0; i < pDurees.size(); i++) Vues.choisir(pDurees.get(i), i == duree);
            LocalDate d = LocalDate.parse(jour);
            titreJour.setText(d.equals(LocalDate.now()) ? "Aujourd'hui" : PcTexte.jourLong(minuit(d)));
            Vues.activer(lendemain, d.isBefore(LocalDate.now()));
        }

        @Override
        void charger() {
            boolean vivant = !modeJour || jour.equals(LocalDate.now().toString());
            if (!relire && !vivant) return;   // une journée passée ne change plus
            relire = false;
            final int g = ++demande;
            if (modeJour) {
                LocalDate d = LocalDate.parse(jour);
                de = minuit(d);
                a = minuit(d.plusDays(1));
            } else {
                a = System.currentTimeMillis() / 1000;
                de = a - DUREES[duree];
            }
            String chemin = modeJour ? "/api/stats/day?date=" + jour : "/api/stats/range?from=" + de + "&to=" + a;
            direct.appeler("GET", chemin, null, (code, r) -> {
                if (g != demande || !ouvert) return;
                if (echec(code, r)) {
                    relire = true;
                    return;
                }
                donnees = r;
                choisirAppli();
                if (modeJour) {
                    calendrier = bilan = null;
                    historiques(true);
                    return;
                }
                direct.appeler("GET", "/api/stats/calendrier?jours=35", null, (c2, r2) -> {
                    if (g != demande || !ouvert) return;
                    calendrier = c2 == 200 && !r2.has("erreur") ? r2 : null;
                    direct.appeler("GET", "/api/stats/bilan", null, (c3, r3) -> {
                        if (g != demande || !ouvert) return;
                        bilan = c3 == 200 && !r3.has("erreur") ? r3 : null;
                        historiques(true);
                    });
                });
            });
        }

        /** L'application suivie : la précédente si elle est encore là, sinon la plus gourmande de la période. */
        private void choisirAppli() {
            List<String> cles = new ArrayList<>();
            for (JSONObject x : StatutPc.objets(donnees.optJSONArray("apps"))) cles.add(x.optString("key"));
            if (appli == null || !cles.contains(appli)) {
                JSONObject top = donnees.optJSONArray("top_apps") != null ? donnees.optJSONArray("top_apps").optJSONObject(0) : null;
                appli = top != null && cles.contains(top.optString("key")) ? top.optString("key")
                        : cles.isEmpty() ? null : cles.get(0);
            }
            if (!cles.contains(comparee)) comparee = "";
        }

        private String cheminAppli(String cle) {
            return "/api/stats/app?key=" + encoder(cle) + "&from=" + de + "&to=" + a;
        }

        /** Historique de l'application suivie et de la comparée, puis affichage (tout, ou le seul historique). */
        private void historiques(final boolean tout) {
            final int h = ++demandeAppli;
            histA = histB = null;
            if (appli == null) {
                afficher(tout);
                return;
            }
            direct.appeler("GET", cheminAppli(appli), null, (c1, r1) -> {
                if (h != demandeAppli || !ouvert) return;
                histA = c1 == 200 && !r1.has("erreur") ? r1 : null;
                if (comparee.isEmpty() || comparee.equals(appli)) {
                    afficher(tout);
                    return;
                }
                direct.appeler("GET", cheminAppli(comparee), null, (c2, r2) -> {
                    if (h != demandeAppli || !ouvert) return;
                    histB = c2 == 200 && !r2.has("erreur") ? r2 : null;
                    afficher(tout);
                });
            });
        }

        private void placer(View v) {
            if (v != null) ajouter(contenu, v, contenu.getChildCount() > 0 ? 32 : 0);
        }

        private void afficher(boolean tout) {
            if (tout) {
                contenu.removeAllViews();
                etat.setTextColor(Jetons.ENCRE2);
                etat.setText(modeJour ? (jour.equals(LocalDate.now().toString()) ? "Relevé à "
                        + PcTexte.heure(System.currentTimeMillis() / 1000.0) : "Journée terminée")
                        : "Du " + quand(de) + " au " + quand(a));
                try {
                    View principale;
                    if (modeJour) {
                        JSONObject j = StatutPc.jour(donnees);
                        JSONObject p = new JSONObject().put("stats", new JSONObject().put("jour", j))
                                .put("premiere_mesure", donnees.opt("first_ts"));
                        principale = VuePc.journee(c, p, de, animer);
                        placer(principale != null ? principale : vide());
                        if (principale != null) placer(heureParHeure(j));
                    } else {
                        principale = VuePc.periode(c, StatutPc.periode(donnees), "Période",
                                NOMS[duree] + " jusqu'à maintenant", animer);
                        placer(principale != null ? principale : vide());
                        if (calendrier != null) placer(vueCalendrier(StatutPc.calendrier(calendrier)));
                        if (bilan != null) {
                            JSONObject p = new JSONObject().put("stats", new JSONObject()
                                    .put("j7", new JSONObject().put("resume", StatutPc.resumeStats(bilan.optJSONObject("summary"))))
                                    .put("bilan", StatutPc.bilan(bilan)));
                            placer(VuePc.semaine(c, p, animer));
                        }
                    }
                } catch (JSONException e) {
                    // clés non nulles : n'arrive pas
                }
                blocHistorique = pile();
                placer(blocHistorique);
            }
            remplirHistorique();
            animer = false;
        }

        private View vide() {
            LinearLayout s = pile();
            s.addView(texte("Pas encore de mesures " + (modeJour ? "pour cette journée" : "sur cette période"), 17,
                    Jetons.ENCRE, true));
            Double premier = StatutPc.num(donnees, "first_ts");
            ajouter(s, texte(premier != null ? "Faucon enregistre une mesure par minute depuis le "
                    + PcTexte.jourLong(premier) + " à " + PcTexte.heure(premier) + ". Les statistiques se remplissent tant"
                    + " que le PC est allumé." : "Faucon vient de commencer à enregistrer : les premières courbes"
                    + " apparaissent après quelques minutes.", 14, Jetons.ENCRE2, false), 4);
            return s;
        }

        private static String joindre(String... morceaux) {
            StringBuilder b = new StringBuilder();
            for (String m : morceaux) if (m != null && !m.isEmpty()) b.append(b.length() > 0 ? " · " : "").append(m);
            return b.toString();
        }

        private View heureParHeure(JSONObject j) {
            List<JSONObject> heures = StatutPc.objets(j.optJSONArray("heures"));
            if (heures.isEmpty()) return null;
            LinearLayout s = pile();
            s.addView(texte("Heure par heure", 17, Jetons.ENCRE, true));
            ajouter(s, texte("RAM moyenne de chaque heure ; la barre passe à l'orange à 85 % et au rouge à 90 %.", 13,
                    Jetons.ENCRE2, false), 4);
            for (JSONObject h : heures) {
                Double ram = StatutPc.num(h, "ram"), pointe = StatutPc.num(h, "pointe"), cpu = StatutPc.num(h, "cpu");
                Double sat = StatutPc.num(h, "saturee");
                List<String> noms = new ArrayList<>();
                for (JSONObject x : StatutPc.objets(h.optJSONArray("applis"))) noms.add(StatutPc.txt(x.opt("nom"), 80));
                String ligne1 = joindre(ram != null ? "RAM " + PcTexte.pct(ram) : "",
                        pointe != null ? "pointe " + PcTexte.pct(pointe) : "",
                        cpu != null ? "processeur " + PcTexte.pct(cpu) : "",
                        sat != null && sat > 0 ? "saturée " + PcTexte.duree(sat) : "");
                LinearLayout r = rang();
                r.setGravity(Gravity.TOP);
                r.setPadding(0, dp(10), 0, 0);
                r.addView(texte(h.optInt("h") + PcTexte.NB + "h", 14, Jetons.ENCRE, true),
                        new LinearLayout.LayoutParams(dp(48), WC));
                LinearLayout col = pile();
                if (ram != null) col.addView(new PcBarre(c, ram / 100, PcCourbe.couleurSeuilRatio(ram / 100), 6),
                        new LinearLayout.LayoutParams(MP, WC));
                ajouter(col, texte(ligne1, 13, Jetons.ENCRE, false), 4);
                if (!noms.isEmpty()) col.addView(texte(String.join(", ", noms), 12, Jetons.DISCRET, false));
                r.addView(col, new LinearLayout.LayoutParams(0, WC, 1));
                r.setContentDescription(h.optInt("h") + " heures : " + ligne1 + (noms.isEmpty() ? "" : ", " + String.join(", ", noms)));
                r.setFocusable(true);
                s.addView(r);
            }
            return s;
        }

        private View vueCalendrier(JSONObject cal) {
            List<JSONObject> jours = StatutPc.objets(cal.optJSONArray("jours"));
            if (jours.isEmpty()) return null;
            LinearLayout s = pile();
            s.addView(texte("Les 5 dernières semaines", 17, Jetons.ENCRE, true));
            ajouter(s, texte("Couleur selon la RAM moyenne du jour (orange à 85 %, rouge à 90 %) ; touche un jour pour"
                    + " l'ouvrir.", 13, Jetons.ENCRE2, false), 4);
            LinearLayout tete = rang();
            for (String j : new String[]{"lun.", "mar.", "mer.", "jeu.", "ven.", "sam.", "dim."}) {
                TextView t = texte(j, 12, Jetons.DISCRET, false);
                t.setGravity(Gravity.CENTER);
                t.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, WC, 1);
                lp.setMarginEnd(dp(4));
                tete.addView(t, lp);
            }
            ajouter(s, tete, 8);
            List<View> cases = new ArrayList<>();
            int decalage = LocalDate.parse(jours.get(0).optString("date")).getDayOfWeek().getValue() - 1;
            for (int i = 0; i < decalage; i++) cases.add(new View(c));
            String auj = LocalDate.now().toString();
            for (int i = 0; i < jours.size(); i++) cases.add(caseJour(jours.get(i), i == 0, auj));
            while (cases.size() % 7 != 0) cases.add(new View(c));
            LinearLayout ligne = null;
            for (int i = 0; i < cases.size(); i++) {
                if (i % 7 == 0) {
                    ligne = rang();
                    ajouter(s, ligne, 4);
                }
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(48), 1);
                lp.setMarginEnd(dp(4));
                ligne.addView(cases.get(i), lp);
            }
            return s;
        }

        private View caseJour(JSONObject j, boolean premier, String auj) {
            final String date = j.optString("date");
            LocalDate d = LocalDate.parse(date);
            Double ram = StatutPc.num(j, "ram"), sat = StatutPc.num(j, "saturee"), alertes = StatutPc.num(j, "alertes");
            Double mesure = StatutPc.num(j, "mesure");
            boolean vu = mesure != null && mesure > 0, rouge = vu && ram != null && ram >= 90;
            int fond = !vu ? Jetons.PAGE : rouge ? Jetons.CRITIQUE : ram != null && ram >= 85 ? Jetons.ATTENTION : Jetons.VERT_DOUX;
            boolean ajd = date.equals(auj);
            TextView t = texte(d.getDayOfMonth() + (premier || d.getDayOfMonth() == 1 ? "\n" + MOIS[d.getMonthValue() - 1] : ""),
                    12, rouge ? Jetons.PAGE : vu ? Jetons.ENCRE : Jetons.DISCRET, ajd);
            t.setGravity(Gravity.CENTER);
            t.setMaxLines(2);
            t.setBackground(Vues.touchable(c, fond, 8, ajd ? Jetons.ENCRE : Jetons.FILET));
            t.setContentDescription(PcTexte.jourLong(minuit(d)) + (ajd ? ", aujourd'hui" : "") + (vu
                    ? " : RAM moyenne " + PcTexte.pct(ram != null ? ram : Double.NaN)
                    + (sat != null && sat > 0 ? ", saturée " + PcTexte.duree(sat) : "")
                    + (alertes != null && alertes > 0 ? ", " + PcTexte.nombre(alertes) + (alertes > 1 ? " alertes" : " alerte") : "")
                    : " : pas de mesure"));
            t.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                modeJour = true;
                jour = date;
                nouvelleLecture();
            });
            return t;
        }

        private static String nomAppli(JSONObject x) {
            String n = StatutPc.txt(x.opt("label"), 80), p = StatutPc.txt(x.opt("project"), 60);
            return p.isEmpty() ? n : n + " · " + p;
        }

        private Spinner selecteur(List<String> noms, int choisi, String description, IntConsumer choix) {
            Spinner s = new Spinner(c);
            s.setAdapter(new ArrayAdapter<>(c, android.R.layout.simple_spinner_dropdown_item, noms));
            s.setSelection(Math.max(0, choisi), false);
            s.setContentDescription(description);
            s.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                @Override
                public void onItemSelected(AdapterView<?> parent, View v, int position, long id) {
                    choix.accept(position);
                }

                @Override
                public void onNothingSelected(AdapterView<?> parent) {
                }
            });
            return s;
        }

        private void remplirHistorique() {
            if (blocHistorique == null) return;
            blocHistorique.removeAllViews();
            List<JSONObject> apps = StatutPc.objets(donnees != null ? donnees.optJSONArray("apps") : null);
            if (apps.isEmpty() || appli == null) return;
            final List<String> cles = new ArrayList<>(), noms = new ArrayList<>();
            for (JSONObject x : apps) {
                cles.add(x.optString("key"));
                noms.add(nomAppli(x));
            }
            blocHistorique.addView(texte("Historique d'une application", 17, Jetons.ENCRE, true));
            ajouter(blocHistorique, texte("Sur la même " + (modeJour ? "journée" : "période")
                    + " ; choisis une deuxième application pour comparer.", 13, Jetons.ENCRE2, false), 4);
            ajouter(blocHistorique, selecteur(noms, cles.indexOf(appli), "Application suivie", k -> {
                if (cles.get(k).equals(appli)) return;
                appli = cles.get(k);
                historiques(false);
            }), 8);
            List<String> noms2 = new ArrayList<>();
            noms2.add("Pas de comparaison");
            noms2.addAll(noms);
            ajouter(blocHistorique, selecteur(noms2, comparee.isEmpty() ? 0 : cles.indexOf(comparee) + 1,
                    "Application comparée", k -> {
                        String cle = k == 0 ? "" : cles.get(k - 1);
                        if (cle.equals(comparee)) return;
                        comparee = cle;
                        historiques(false);
                    }), 4);
            boolean deux = histA != null && histB != null;
            double commun = deux ? Math.max(pic(histA), pic(histB)) : Double.NaN;
            if (histA != null) ajouter(blocHistorique, courbeAppli(histA, commun), 12);
            if (deux) {
                ajouter(blocHistorique, courbeAppli(histB, commun), 20);
                ajouter(blocHistorique, comparaison(histA, histB), 20);
            }
        }

        private static double pic(JSONObject d) {
            Double v = StatutPc.num(d.optJSONObject("summary"), "peak");
            return v != null ? v : 0;
        }

        private static double[] serie(JSONObject s, String cle, double par) {
            JSONArray a = s != null ? s.optJSONArray(cle) : null;
            double[] out = new double[a != null ? a.length() : 0];
            for (int i = 0; i < out.length; i++) {
                Double v = StatutPc.num(a.opt(i));
                out[i] = v != null ? v / par : Double.NaN;
            }
            return out;
        }

        /** Courbe de la mémoire d'une application (PcCourbe) ; en comparaison, échelle commune et sans point de pointe. */
        private View courbeAppli(JSONObject d, double commun) {
            LinearLayout b = pile();
            String nom = StatutPc.txt(d.opt("label"), 80);
            b.addView(texte(nom.isEmpty() ? "Application" : nom, 15, Jetons.ENCRE, true));
            JSONObject s = d.optJSONObject("summary"), se = d.optJSONObject("series");
            Double actif = StatutPc.num(s, "running");
            if (!d.optBoolean("found", false) || actif == null || actif <= 0) {
                ajouter(b, texte("Pas de mesure pour cette application sur cette période.", 13, Jetons.DISCRET, false), 4);
                return b;
            }
            double[] t = serie(se, "t", 1), moy = serie(se, "p", 1024), max = serie(se, "pmax", 1024);
            Double pas = StatutPc.num(d, "bucket"), x0 = StatutPc.num(d, "from"), x1 = StatutPc.num(d, "to");
            Double moyenne = StatutPc.num(s, "avg"), pointe = StatutPc.num(s, "peak"), pointeTs = StatutPc.num(s, "peak_ts");
            Double cpu = StatutPc.num(s, "cpu_avg");
            boolean echelle = PcTexte.ok(commun);
            if (x0 != null && x1 != null && x1 > x0) {
                PcCourbe k = new PcCourbe(c, t, moy, max, Double.NaN, pas != null && pas > 0 ? pas : 60, x0, x1,
                        echelle || pointeTs == null ? Double.NaN : pointeTs,
                        echelle ? commun / 1024 : pointe != null ? pointe / 1024 : Double.NaN, new double[0],
                        Jetons.VERT, animer);
                k.setContentDescription("Mémoire de " + nom + ", en Go" + (moyenne != null ? " : moyenne quand active "
                        + PcTexte.goMo(moyenne) : "") + (pointe != null ? ", pic " + PcTexte.goMo(pointe) : "")
                        + (echelle ? ", même échelle que l'autre application" : ""));
                ajouter(b, k, 8);
            }
            ajouter(b, texte(joindre(moyenne != null ? "moyenne quand active " + PcTexte.goMo(moyenne) : "",
                    pointe != null ? "pic " + PcTexte.goMo(pointe) + (pointeTs != null ? " à " + PcTexte.heure(pointeTs)
                            + (x1 != null && x0 != null && x1 - x0 > 86400 ? " le " + PcTexte.jourCourt(pointeTs) : "") : "") : "",
                    cpu != null ? "processeur " + PcTexte.pct(cpu) : "", "active " + PcTexte.duree(actif)),
                    13, Jetons.ENCRE2, false), 8);
            return b;
        }

        private View comparaison(JSONObject x, JSONObject y) {
            JSONObject sx = x.optJSONObject("summary"), sy = y.optJSONObject("summary");
            String[][] lignes = {
                    {"", StatutPc.txt(x.opt("label"), 40), StatutPc.txt(y.opt("label"), 40)},
                    {"Moyenne quand active", PcTexte.goMo(nb(sx, "avg")), PcTexte.goMo(nb(sy, "avg"))},
                    {"Pic", PcTexte.goMo(nb(sx, "peak")), PcTexte.goMo(nb(sy, "peak"))},
                    {"Processeur moyen", PcTexte.pct(nb(sx, "cpu_avg")), PcTexte.pct(nb(sy, "cpu_avg"))},
                    {"Temps actif", PcTexte.duree(nb(sx, "running")), PcTexte.duree(nb(sy, "running"))}};
            LinearLayout t = pile();
            t.addView(texte("Comparaison", 15, Jetons.ENCRE, true));
            for (int i = 0; i < lignes.length; i++) {
                LinearLayout r = rang();
                r.setPadding(0, dp(6), 0, dp(6));
                for (int k = 0; k < 3; k++) {
                    TextView v = texte(lignes[i][k], 13, k == 0 ? Jetons.ENCRE2 : Jetons.ENCRE, i == 0);
                    v.setMaxLines(2);
                    r.addView(v, new LinearLayout.LayoutParams(0, WC, k == 0 ? 1.2f : 1f));
                }
                if (i > 0) r.setContentDescription(lignes[i][0] + " : " + lignes[0][1] + " " + lignes[i][1] + ", "
                        + lignes[0][2] + " " + lignes[i][2]);
                ajouter(t, r, i == 0 ? 8 : 0);
                if (i == 0) t.addView(filet());
            }
            return t;
        }

        private static double nb(JSONObject o, String k) {
            Double v = StatutPc.num(o, k);
            return v != null ? v : Double.NaN;
        }

        private void exporterCsv() {
            JSONObject s = donnees != null ? donnees.optJSONObject("series") : null;
            JSONArray t = s != null ? s.optJSONArray("t") : null;
            if (t == null || t.length() == 0 || !(c instanceof Activity)) {
                Vues.dire(c, "Rien à exporter pour cette période.");
                return;
            }
            csvEnAttente = StatutPc.csv(donnees, TimeZone.getDefault()).getBytes(StandardCharsets.UTF_8);
            String nom = "faucon-" + (modeJour ? "journee-" + jour : "periode-" + LocalDate.now()) + ".csv";
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("text/csv").putExtra(Intent.EXTRA_TITLE, nom);
            try {
                ((Activity) c).startActivityForResult(i, EXPORT_CSV);
            } catch (ActivityNotFoundException e) {
                csvEnAttente = null;
                Vues.dire(c, "Aucune application ne peut enregistrer le fichier.");
            }
        }
    }

    // ================================================================ Réglages du PC

    static final class Reglages extends Panneau {
        private final Switch alertes, demarrage, fenetre, relance;
        private final TextView pause;
        private final Button suspendre, reprendre;
        private boolean pose;

        Reglages(Context c, LiaisonDirecte direct) {
            super(c, direct, "Réglages du PC", 0);
            etat.setText("Lecture des réglages...");
            corps.addView(texte("Alertes", 17, Jetons.ENCRE, true));
            alertes = interrupteur("Notifications d'alerte sur le PC", "alerts", "Alertes activées.", "Alertes désactivées.");
            ajouter(corps, alertes, 8);
            pause = texte("", 14, Jetons.ENCRE2, false);
            pause.setVisibility(View.GONE);
            ajouter(corps, pause, 4);
            LinearLayout rb = rang();
            suspendre = bouton("Suspendre les alertes 1 h", false, this::suspendre);
            reprendre = lien("Réactiver maintenant", "Réactiver les alertes du PC maintenant", this::reprendre);
            reprendre.setVisibility(View.GONE);
            Vues.activer(suspendre, false);
            rb.addView(suspendre);
            rb.addView(reprendre);
            ajouter(corps, rb, 4);
            ajouter(corps, texte("Ce téléphone te prévient aussi d'une saturation prévue, tant que les alertes du PC"
                    + " sont actives et que la connexion permanente de Faucon est allumée.", 13, Jetons.DISCRET, false), 8);

            ajouter(corps, filet(), 8);
            ajouter(corps, texte("Démarrage", 17, Jetons.ENCRE, true), 16);
            demarrage = interrupteur("Lancer Faucon au démarrage de Windows", "autostart",
                    "Faucon se lancera à chaque démarrage de Windows.", "Faucon ne se lancera plus au démarrage.");
            fenetre = interrupteur("Ouvrir la fenêtre au démarrage", "open_at_boot", "La fenêtre s'ouvrira au démarrage.",
                    "Au démarrage, Faucon veillera en arrière-plan sans ouvrir de fenêtre.");
            relance = interrupteur("Relance automatique", "watchdog",
                    "Faucon sera relancé automatiquement s'il s'arrête (sauf si tu le quittes).", "Relance automatique désactivée.");
            ajouter(corps, demarrage, 8);
            ajouter(corps, fenetre, 0);
            ajouter(corps, relance, 0);

            ajouter(corps, filet(), 8);
            ajouter(corps, texte("Seuils", 17, Jetons.ENCRE, true), 16);
            ajouter(corps, texte("Faucon PC alerte quand la mémoire réservée atteint 90 % de sa limite, ou quand il reste"
                    + " moins de 6 % de RAM libre sous forte pression, trois relevés de suite ; quand il prévoit une"
                    + " saturation dans le quart d'heure ; et quand il reste moins de 10 Go libres sur C:. Ces seuils sont"
                    + " fixés par Faucon PC : il ne permet pas de les changer.", 14, Jetons.ENCRE2, false), 8);
            ajouter(corps, texte("Le seuil de mémoire qui retient les traitements de la file, lui, se règle dans"
                    + " Traitements.", 14, Jetons.ENCRE2, false), 12);
            ajouter(corps, boutons(Collections.singletonList(lien("Ouvrir les réglages de la file",
                    "Ouvrir Traitements", () -> new Traitements(c, direct).ouvrir()))), 4);
        }

        private Switch interrupteur(String libelle, String cle, String oui, String non) {
            Switch s = new Switch(c);
            s.setText(libelle);
            s.setTextSize(15);
            s.setTextColor(Jetons.ENCRE);
            s.setMinHeight(dp(48));
            Vues.activer(s, false);
            s.setOnCheckedChangeListener((v, coche) -> {
                if (pose) return;
                String[] coupure = coche ? null : COUPURES.get(cle);
                if (coupure == null) {
                    envoyer(s, cle, coche, oui, non);
                    return;
                }
                // désactiver coupe quelque chose sur le PC : confirmé en nommant ce qui cesse
                new AlertDialog.Builder(c).setTitle(coupure[0]).setMessage(coupure[1])
                        .setPositiveButton("Désactiver", (d, k) -> envoyer(s, cle, false, oui, non))
                        .setNegativeButton("Annuler", (d, k) -> poser(s, true))
                        .setOnCancelListener(d -> poser(s, true))
                        .show();
            });
            return s;
        }

        private static final Map<String, String[]> COUPURES = new HashMap<>();

        static {
            COUPURES.put("alerts", new String[]{"Désactiver les alertes du PC ?", "Faucon ne notifiera plus le PC quand la"
                    + " mémoire ou le disque deviennent critiques, et ce téléphone ne préviendra plus d'une saturation."});
            COUPURES.put("autostart", new String[]{"Ne plus lancer Faucon au démarrage de Windows ?", "Après un"
                    + " redémarrage du PC, Faucon ne tournera plus : ce téléphone ne verra plus le PC tant que Faucon n'aura"
                    + " pas été ouvert sur le PC."});
            COUPURES.put("watchdog", new String[]{"Désactiver la relance automatique de Faucon ?", "Si Faucon s'arrête,"
                    + " il ne repartira plus tout seul : ce téléphone ne verra plus le PC tant que Faucon n'aura pas été"
                    + " rouvert sur le PC."});
        }

        private void envoyer(Switch s, String cle, boolean coche, String oui, String non) {
            JSONObject envoi = new JSONObject();
            try {
                envoi.put(cle, coche);
            } catch (JSONException e) {
                return;
            }
            Vues.activer(s, false);
            direct.appeler("POST", "/api/settings", envoi, (code, r) -> {
                Vues.activer(s, true);
                if (code == 200 && r.optBoolean("ok", false)) {
                    Vues.dire(c, coche ? oui : non);
                    JSONObject reg = r.optJSONObject("settings");
                    if (reg != null) afficherReglages(reg);
                    lirePause();
                } else {
                    poser(s, !coche);
                    resultat(code, r, "");
                }
            });
        }

        private void poser(Switch s, boolean oui) {
            pose = true;
            s.setChecked(oui);
            pose = false;
        }

        @Override
        void charger() {
            direct.appeler("GET", "/api/status", null, (code, r) -> {
                if (!ouvert || echec(code, r)) return;
                JSONObject reg = r.optJSONObject("settings");
                if (reg == null) {
                    etat.setText("Le PC n'a pas rendu ses réglages.");
                    return;
                }
                etat.setTextColor(Jetons.ENCRE2);
                etat.setText("Réglages lus à " + PcTexte.heure(System.currentTimeMillis() / 1000.0));
                afficherReglages(reg);
            });
            lirePause();
        }

        private void afficherReglages(JSONObject reg) {
            poser(alertes, reg.optBoolean("alerts", false));
            poser(demarrage, reg.optBoolean("autostart", false));
            poser(fenetre, reg.optBoolean("open_at_boot", false));
            poser(relance, reg.optBoolean("watchdog", false));
            for (Switch s : new Switch[]{alertes, demarrage, relance}) Vues.activer(s, true);
            Vues.activer(fenetre, demarrage.isChecked());   // comme sur le PC : sans lancement, pas de fenêtre
            Vues.activer(suspendre, alertes.isChecked());
        }

        private void lirePause() {
            direct.appeler("GET", "/etat", null, (code, r) -> {
                if (!ouvert || code != 200) return;
                Double jusqua = StatutPc.num(r, "alertes_suspendues_jusqua");
                pause.setVisibility(jusqua != null ? View.VISIBLE : View.GONE);
                if (jusqua != null) pause.setText("Alertes suspendues jusqu'à " + PcTexte.heure(jusqua) + ".");
                suspendre.setVisibility(jusqua != null ? View.GONE : View.VISIBLE);
                reprendre.setVisibility(jusqua != null ? View.VISIBLE : View.GONE);
            });
        }

        private void suspendre() {
            confirmer("Suspendre les alertes du PC pendant 1 h ?", "Pendant une heure, Faucon ne notifiera plus le PC"
                    + " d'une mémoire ou d'un disque critique, et ce téléphone ne préviendra plus d'une saturation. Elles"
                    + " reviennent seules au bout de l'heure.", "Suspendre", this::suspendreConfirme);
        }

        private void suspendreConfirme() {
            direct.appeler("POST", "/alertes/suspendre", new JSONObject(), (code, r) -> {
                Double jusqua = StatutPc.num(r, "jusqua");
                if (code == 200 && jusqua != null) {
                    Vues.dire(c, "Alertes du PC suspendues jusqu'à " + PcTexte.heure(jusqua) + ".");
                    bientot();
                } else {
                    resultat(code, r, "");
                }
            });
        }

        private void reprendre() {
            direct.appeler("POST", "/alertes/reprendre", new JSONObject(), (code, r) -> {
                if (code == 200 && r.optBoolean("ok", false)) {
                    Vues.dire(c, "Alertes du PC réactivées.");
                    bientot();
                } else {
                    resultat(code, r, "");
                }
            });
        }
    }
}
