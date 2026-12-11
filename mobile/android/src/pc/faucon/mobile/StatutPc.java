package pc.faucon.mobile;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Traduit la réponse de /api/status, lue en direct par la passerelle, dans la forme du relevé
 * (compagnon/releve.py, nettoyer()) que VuePc sait afficher, plus ce qu'il faut pour agir : la clé de chaque
 * groupe (« cle »), le numéro de chaque onglet (« id ») et les actions brutes de chaque piste (« actions_direct »).
 * Les statistiques, la file et le nettoyage viennent d'autres routes : ils manquent ici, et VuePc les saute.
 */
final class StatutPc {
    private StatutPc() {}

    static JSONObject releve(JSONObject st, double maintenant) throws JSONException {
        JSONObject snap = o(st, "snapshot"), mem = o(snap, "memory");
        List<JSONObject> groupes = objets(snap.optJSONArray("groups"));
        Double total = num(mem, "total"), occupee = num(mem, "used");
        JSONObject memoire = new JSONObject();
        put(memoire, "totale", total);
        put(memoire, "occupee", occupee);
        put(memoire, "disponible", num(mem, "available"));
        put(memoire, "charge", total != null && total > 0 && occupee != null ? occupee / total * 100 : num(mem, "load"));
        put(memoire, "reservee", num(mem, "commit"));
        put(memoire, "limite", num(mem, "commit_limit"));
        put(memoire, "reservee_pic", num(mem, "commit_peak"));
        put(memoire, "cache", num(mem, "cache"));
        put(memoire, "noyau_pagine", num(mem, "kernel_paged"));
        put(memoire, "noyau_non_pagine", num(mem, "kernel_nonpaged"));
        put(memoire, "windows", num(snap, "kernel_other"));
        put(memoire, "processus", num(mem, "processes"));
        put(memoire, "threads", num(mem, "threads"));

        JSONArray conseils = new JSONArray();
        String niveau = "ok", mot = "Tout va bien";
        boolean attention = false;
        for (JSONObject a : objets(st.optJSONArray("advice"))) {
            String niv = a.optString("level", "conseil");
            if (!"critique".equals(niv) && !"attention".equals(niv)) niv = "conseil";
            JSONObject k = new JSONObject().put("niveau", niv).put("sujet", txt(a.opt("topic"), 20))
                    .put("titre", txt(a.opt("title"), 160)).put("texte", txt(a.opt("body"), 600));
            JSONArray libelles = new JSONArray(), brutes = new JSONArray();
            for (JSONObject x : objets(a.optJSONArray("actions"))) {
                String libelle = txt(x.opt("label"), 40);
                if (libelle.isEmpty()) continue;
                libelles.put(libelle);
                JSONObject b = new JSONObject().put("libelle", libelle).put("kind", txt(x.opt("kind"), 30));
                if (x.has("key")) b.put("key", txt(x.opt("key"), 300));
                if (x.has("cmd")) b.put("cmd", txt(x.opt("cmd"), 30));
                brutes.put(b);
            }
            k.put("actions", libelles).put("actions_direct", brutes);
            conseils.put(k);
            if ("critique".equals(niv) && !"critique".equals(niveau)) {   // le premier conseil critique donne le mot
                niveau = "critique";
                String sujet = k.optString("sujet");
                mot = "ram".equals(sujet) ? "Mémoire saturée" : "disque".equals(sujet) ? "Disque presque plein"
                        : "materiel".equals(sujet) ? "Matériel en alerte" : "Alerte critique";
            }
            attention |= "attention".equals(niv);
        }
        if (!"critique".equals(niveau) && attention) {
            niveau = "attention";
            mot = "À surveiller";
        }

        JSONObject f = snap.optJSONObject("forecast");
        Object prevision = JSONObject.NULL;
        if (f != null && num(f, "eta_s") != null) {
            JSONObject pv = new JSONObject().put("cible", "reservee".equals(f.optString("target")) ? "reservee" : "ram");
            put(pv, "dans_s", num(f, "eta_s"));
            put(pv, "pente_mo_min", num(f, "slope_mb_min"));
            put(pv, "fenetre_s", num(f, "window_s"));
            JSONArray coupables = new JSONArray();
            for (JSONObject c : premiers(objets(f.optJSONArray("culprits")), 3)) {
                JSONObject x = new JSONObject().put("nom", txt(c.opt("label"), 80));
                put(x, "hausse", num(c, "growth"));
                coupables.put(x);
            }
            prevision = pv.put("coupables", coupables);
        }

        JSONObject p = new JSONObject().put("format", 1).put("source", "direct");
        Double releve = num(snap, "time");
        p.put("releve", releve != null ? releve : maintenant);
        p.put("etat", new JSONObject().put("niveau", niveau).put("mot", mot));
        p.put("memoire", memoire);
        put(p, "processeur", num(snap, "cpu"));
        put(p, "allume_depuis", num(snap, "uptime"));
        JSONObject cpuTop = null;
        for (JSONObject g : groupes) {
            Double c = num(g, "cpu");
            if (c != null && (cpuTop == null || c > num(cpuTop, "cpu"))) cpuTop = g;
        }
        if (cpuTop != null && num(cpuTop, "cpu") >= 5) {
            JSONObject x = new JSONObject().put("nom", txt(cpuTop.opt("label"), 80));
            put(x, "cpu", num(cpuTop, "cpu"));
            p.put("processeur_surtout", x);
        }
        JSONObject cpt = o(snap, "counters"), compteurs = new JSONObject();
        put(compteurs, "pages_s", num(cpt, "pages_sec"));
        put(compteurs, "defauts_durs_s", num(cpt, "hard_faults_sec"));
        put(compteurs, "disque_inactif", num(cpt, "disk_idle"));
        p.put("compteurs", compteurs);
        put(p, "debordement", num(snap, "ram_pressure"));
        p.put("prevision", prevision);

        JSONArray gs = new JSONArray();
        for (JSONObject g : premiers(groupes, 15)) gs.put(groupe(g));
        p.put("groupes", gs).put("nb_groupes", groupes.size()).put("conseils", conseils);

        JSONObject hw = o(st, "hardware"), materiel = new JSONObject();
        String modele = txt(hw.opt("model"), 80);
        materiel.put("modele", modele.isEmpty() ? JSONObject.NULL : modele);
        JSONArray barrettes = new JSONArray();
        for (JSONObject m : objets(hw.optJSONArray("modules"))) {
            JSONObject x = new JSONObject();
            put(x, "capacite", num(m, "cap"));
            put(x, "vitesse", num(m, "speed"));
            x.put("fabricant", txt(m.opt("maker"), 40)).put("reference", txt(m.opt("part"), 40))
                    .put("type", ddr(m.optInt("type", -1))).put("format", m.optInt("form", -1) == 12 ? "SO-DIMM"
                    : m.optInt("form", -1) == 8 ? "DIMM" : "");
            barrettes.put(x);
        }
        materiel.put("barrettes", barrettes);
        put(materiel, "emplacements", num(hw, "slots"));
        put(materiel, "max_go", num(hw, "max_gb"));
        JSONArray echange = new JSONArray();
        for (JSONObject pf : objets(hw.optJSONArray("pagefile"))) {
            String nom = pf.optString("name", "");
            JSONObject x = new JSONObject().put("lecteur", nom.matches("^[A-Za-z]:.*") ? nom.substring(0, 2) : "");
            put(x, "alloue_mo", num(pf, "alloc_mb"));
            put(x, "utilise_mo", num(pf, "used_mb"));
            put(x, "pic_mo", num(pf, "peak_mb"));
            echange.put(x);
        }
        p.put("materiel", materiel.put("echange", echange));
        p.put("sante", sante(st.optJSONObject("materiel")));

        JSONObject dk = o(st, "disk"), disques = new JSONObject();
        JSONArray lecteurs = new JSONArray();
        for (JSONObject d : objets(dk.optJSONArray("drives"))) {
            JSONObject x = new JSONObject().put("lettre", txt(d.opt("letter"), 4)).put("nom", txt(d.opt("label"), 40))
                    .put("fs", txt(d.opt("fs"), 10));
            put(x, "total", num(d, "total"));
            put(x, "utilise", num(d, "used"));
            put(x, "libre", num(d, "free"));
            lecteurs.put(x);
        }
        JSONArray systeme = new JSONArray();
        for (JSONObject x : objets(dk.optJSONArray("system_files"))) {
            String nom = x.optString("name", "");
            JSONObject y = new JSONObject().put("nom", txt(nom.substring(Math.max(nom.lastIndexOf('\\'), nom.lastIndexOf('/')) + 1), 120));
            put(y, "taille", num(x, "size"));
            systeme.put(y);
        }
        JSONObject rb = o(dk, "recycle_bin"), corbeille = new JSONObject();
        put(corbeille, "taille", num(rb, "size"));
        put(corbeille, "elements", num(rb, "items"));
        disques.put("lecteurs", lecteurs).put("fichiers_systeme", systeme).put("corbeille", corbeille)
                .put("analyse_en_cours", o(dk, "progress").optBoolean("running", false));
        put(disques, "analyse_date", num(st, "scan_time"));
        p.put("disques", disques);
        p.put("edge", edge(st, groupes));
        p.put("indisponibles", new JSONArray());
        return p;
    }

    /** Un groupe de snapshot.groups dans la forme du relevé, avec sa clé et s'il peut être arrêté. */
    static JSONObject groupe(JSONObject g) throws JSONException {
        JSONObject x = new JSONObject().put("cle", txt(g.opt("key"), 300)).put("nom", txt(g.opt("label"), 80))
                .put("categorie", categorie(g.optString("category", "")))
                .put("arretable", g.optBoolean("stoppable", false));
        String projet = txt(g.opt("project"), 60);
        x.put("projet", projet.isEmpty() ? JSONObject.NULL : projet);
        put(x, "privee", num(g, "private"));
        put(x, "ram", num(g, "ws"));
        put(x, "cpu", num(g, "cpu"));
        put(x, "processus", num(g, "count"));
        String icone = g.optString("icon", "");
        x.put("icone", icone.matches("[0-9a-f]{16}") ? icone : JSONObject.NULL);
        return x;
    }

    /** Le groupe de clé cle dans la réponse brute de /api/status (tous les groupes, pas seulement les 15 premiers). */
    static JSONObject groupe(JSONObject st, String cle) throws JSONException {
        for (JSONObject g : objets(o(st, "snapshot").optJSONArray("groups"))) {
            if (cle != null && cle.equals(g.optString("key"))) return groupe(g);
        }
        return null;
    }

    private static Object sante(JSONObject mat) throws JSONException {
        if (mat == null) return JSONObject.NULL;
        JSONObject s = new JSONObject();
        JSONObject b = o(mat, "battery");
        if (b.optBoolean("present", false)) {
            JSONObject x = new JSONObject().put("en_charge", b.optBoolean("charging", false))
                    .put("branchee", b.optBoolean("plugged", false)).put("modele", txt(b.opt("name"), 40))
                    .put("fabricant", txt(b.opt("manufacturer"), 40));
            put(x, "charge", num(b, "charge_pct"));
            put(x, "usure", num(b, "wear_pct"));
            put(x, "cycles", num(b, "cycles"));
            put(x, "autonomie_min", num(b, "runtime_min"));
            put(x, "capacite_mwh", num(b, "full_mwh"));
            put(x, "origine_mwh", num(b, "design_mwh"));
            String note = txt(b.opt("note"), 300);
            s.put("batterie", x.put("note", note.isEmpty() ? JSONObject.NULL : note));
        } else {
            s.put("batterie", JSONObject.NULL);
        }
        JSONArray gpu = new JSONArray();
        for (JSONObject g : objets(mat.optJSONArray("gpu"))) {
            String nom = txt(g.opt("name"), 80);
            JSONObject x = new JSONObject().put("nom", nom.isEmpty() ? "Carte graphique" : nom)
                    .put("en_veille", g.optBoolean("asleep", false));
            put(x, "charge", num(g, "util_pct"));
            put(x, "memoire_mo", num(g, "mem_used_mb"));
            put(x, "memoire_totale_mo", num(g, "mem_total_mb"));
            put(x, "temperature", num(g, "temp_c"));
            put(x, "puissance_w", num(g, "power_w"));
            put(x, "puissance_max_w", num(g, "power_limit_w"));
            JSONArray par = new JSONArray();
            for (JSONObject u : objets(g.optJSONArray("processes"))) {
                if (u.optBoolean("system", false) || par.length() >= 4) continue;
                par.put(txt(u.has("label") ? u.opt("label") : u.opt("name"), 60));
            }
            gpu.put(x.put("utilisee_par", par));
        }
        JSONArray disques = new JSONArray();
        for (JSONObject d : objets(mat.optJSONArray("disks"))) {
            String nom = txt(d.opt("name"), 80), note = txt(d.opt("note"), 300);
            String type = (txt(d.opt("media"), 20) + " " + txt(d.opt("bus"), 20)).trim();
            JSONObject x = new JSONObject().put("nom", nom.isEmpty() ? "Disque" : nom).put("type", type)
                    .put("etat", txt(d.opt("health"), 40)).put("note", note.isEmpty() ? JSONObject.NULL : note);
            put(x, "taille", num(d, "size"));
            put(x, "usure", num(d, "wear_pct"));
            put(x, "temperature", num(d, "temp_c"));
            put(x, "heures", num(d, "power_on_hours"));
            put(x, "ecrits_to", num(d, "written_tb"));
            put(x, "reserve", num(d, "spare_pct"));
            put(x, "erreurs", num(d, "media_errors"));
            disques.put(x);
        }
        s.put("gpu", gpu).put("disques", disques);
        put(s, "cpu_temperature", num(mat, "cpu_temp_c"));
        String src = txt(mat.opt("cpu_temp_source"), 120), note = txt(mat.opt("cpu_temp_note"), 400);
        s.put("cpu_source", src.isEmpty() ? JSONObject.NULL : src).put("cpu_note", note.isEmpty() ? JSONObject.NULL : note);
        put(s, "mesure", num(mat, "updated"));
        return s;
    }

    /** Edge : mémoire du groupe msedge et 60 onglets triés comme le relevé, avec leur numéro pour agir. */
    private static Object edge(JSONObject st, List<JSONObject> groupes) throws JSONException {
        JSONObject c = st.optJSONObject("chrome");
        JSONObject g = null;
        for (JSONObject x : groupes) if ("msedge".equals(x.optString("key"))) g = x;
        if (c == null && g == null) return JSONObject.NULL;
        JSONObject e = new JSONObject().put("relie", c != null && c.optBoolean("connected", false))
                .put("memoire_activee", c != null && c.optBoolean("memory_enabled", false));
        put(e, "synchro", c != null ? num(c, "last_sync") : null);
        put(e, "memoire_privee", g != null ? num(g, "private") : null);
        put(e, "memoire_ram", g != null ? num(g, "ws") : null);
        put(e, "processus", g != null ? num(g, "count") : null);
        List<JSONObject> onglets = new ArrayList<>();
        int charges = 0, nonCharges = 0;
        for (JSONObject t : objets(c != null ? c.optJSONArray("tabs") : null)) {
            boolean decharge = "unloaded".equals(t.optString("status"))
                    || (t.optString("status", "").isEmpty() && t.optBoolean("discarded", false));
            if (decharge) nonCharges++;
            else charges++;
            JSONObject x = new JSONObject().put("titre", txt(t.opt("title"), 160)).put("origin", txt(t.opt("origin"), 200))
                    .put("status", decharge ? "unloaded" : "complete").put("active", t.optBoolean("active", false))
                    .put("audible", t.optBoolean("audible", false)).put("pinned", t.optBoolean("pinned", false))
                    .put("discarded", t.optBoolean("discarded", false));
            put(x, "heap_mb", num(t, "heap_mb"));
            put(x, "lastAccessed", num(t, "lastAccessed"));
            put(x, "id", num(t, "id"));
            onglets.add(x);
        }
        Collections.sort(onglets, (a, b) -> {
            int ra = rang(a), rb = rang(b);
            if (ra != rb) return Integer.compare(ra, rb);
            int t = Double.compare(a.optDouble("heap_mb", 0), b.optDouble("heap_mb", 0));
            if (t != 0) return -t;
            boolean na = !a.has("lastAccessed") || a.isNull("lastAccessed"), nb = !b.has("lastAccessed") || b.isNull("lastAccessed");
            if (na != nb) return na ? 1 : -1;
            return -Double.compare(a.optDouble("lastAccessed", 0), b.optDouble("lastAccessed", 0));
        });
        JSONArray liste = new JSONArray();
        for (JSONObject x : premiers(onglets, 60)) liste.put(x);
        return e.put("nb_onglets", onglets.size()).put("charges", charges).put("non_charges", nonCharges).put("onglets", liste);
    }

    private static int rang(JSONObject o) {
        boolean tas = o.has("heap_mb") && !o.isNull("heap_mb");
        return "unloaded".equals(o.optString("status")) ? (tas ? 2 : 3) : (tas ? 0 : 1);
    }

    private static String categorie(String c) {
        switch (c) {
            case "navigateur": return "navigateur";
            case "app": return "application";
            case "script": return "traitement";
            case "serveur": return "serveur";
            case "service": return "service Windows";
            case "systeme": return "Windows";
            case "session": return "session";
            default: return txt(c, 30);
        }
    }

    private static String ddr(int t) {
        switch (t) {
            case 20: return "DDR";
            case 21: return "DDR2";
            case 24: return "DDR3";
            case 26: return "DDR4";
            case 34: return "DDR5";
            case 35: return "LPDDR5";
            default: return "";
        }
    }

    // ------------------------------------------------------------------ outils

    private static JSONObject o(JSONObject parent, String k) {
        JSONObject x = parent != null ? parent.optJSONObject(k) : null;
        return x != null ? x : new JSONObject();
    }

    // ---------------------------------------------------------------- statistiques (releve.py : _jour, _periode, ...)

    private static final String[] RESUME = {"observed", "first", "last", "ram_avg_pct", "ram_peak", "ram_peak_pct",
            "ram_peak_ts", "total", "above90", "paging", "commit_peak", "commit_peak_pct", "cpu_avg", "cpu_peak",
            "cpu_peak_ts", "disk_first", "disk_last", "alerts", "starts"};

    static JSONObject resumeStats(JSONObject s) throws JSONException {
        JSONObject out = new JSONObject();
        Double obs = num(s, "observed");
        if (obs == null || obs == 0) return out.put("observed", 0);
        for (String k : RESUME) put(out, k, num(s, k));
        return out;
    }

    private static JSONObject serie(JSONObject d) throws JSONException {
        JSONObject s = d.optJSONObject("series"), out = new JSONObject();
        for (String k : new String[]{"t", "ram", "ram_max", "total"}) {
            JSONArray a = s != null ? s.optJSONArray(k) : null, v = new JSONArray();
            for (int i = 0; a != null && i < a.length(); i++) {
                Double x = num(a.opt(i));
                v.put(x != null ? (Object) x : JSONObject.NULL);
            }
            out.put(k, v);
        }
        return out;
    }

    private static JSONObject appli(JSONObject a) throws JSONException {
        String projet = txt(a.opt("project"), 60), icone = a.optString("icon", "");
        JSONObject x = new JSONObject().put("nom", txt(a.opt("label"), 80))
                .put("projet", projet.isEmpty() ? JSONObject.NULL : projet)
                .put("icone", a.opt("icon") instanceof String && icone.matches("[0-9a-f]{16}") ? icone : JSONObject.NULL);
        put(x, "moyenne", num(a, "avg"));
        put(x, "moyenne_active", num(a, "avg_running"));
        put(x, "pic", num(a, "peak"));
        put(x, "cpu", num(a, "cpu_avg"));
        put(x, "presence", num(a, "presence"));
        return x;
    }

    private static JSONArray applis(JSONArray a, int n) throws JSONException {
        JSONArray out = new JSONArray();
        for (int i = 0; a != null && i < Math.min(n, a.length()); i++) {
            JSONObject x = a.optJSONObject(i);
            if (x != null) out.put(appli(x));
        }
        return out;
    }

    private static Double ou(Double v, double defaut) {
        return v == null || v == 0 ? defaut : v;
    }

    /** /api/stats/range : la période et sa série, au format du relevé. */
    static JSONObject periode(JSONObject d) throws JSONException {
        JSONObject p = new JSONObject();
        put(p, "debut", num(d, "from"));
        put(p, "fin", num(d, "to"));
        put(p, "pas", ou(num(d, "bucket"), 600));
        p.put("serie", serie(d)).put("resume", resumeStats(d.optJSONObject("summary")));
        return p.put("applis", applis(d.optJSONArray("top_apps"), 15));
    }

    /** /api/stats/day : la journée, ses heures, ses pics et ses constats. */
    static JSONObject jour(JSONObject d) throws JSONException {
        JSONObject j = periode(d);
        put(j, "pas", ou(num(d, "bucket"), 300));
        JSONArray heures = new JSONArray();
        for (JSONObject h : objets(d.optJSONArray("hours"))) {
            JSONObject x = new JSONObject().put("h", h.optInt("h", 0));
            put(x, "mesure", num(h, "observed"));
            put(x, "ram", num(h, "ram_pct"));
            put(x, "pointe", num(h, "ram_peak_pct"));
            put(x, "cpu", num(h, "cpu"));
            put(x, "cpu_max", num(h, "cpu_max"));
            put(x, "saturee", num(h, "above90"));
            put(x, "echanges", num(h, "paging"));
            JSONArray as = new JSONArray();
            for (JSONObject a : premiers(objets(h.optJSONArray("apps")), 3)) {
                JSONObject y = new JSONObject().put("nom", txt(a.opt("label"), 80));
                put(y, "moyenne", num(a, "avg"));
                as.put(y);
            }
            heures.put(x.put("applis", as));
        }
        JSONArray pics = new JSONArray();
        for (JSONObject x : objets(d.optJSONArray("peaks"))) {
            JSONObject y = new JSONObject().put("de", x.optInt("from", 0)).put("a", x.optInt("to", 0));
            put(y, "ram", num(x, "ram_pct"));
            put(y, "pointe", num(x, "ram_peak_pct"));
            put(y, "saturee", num(x, "above90"));
            pics.put(y);
        }
        JSONArray constats = new JSONArray();
        for (JSONObject a : objets(d.optJSONArray("advice"))) {
            String niv = a.optString("level", "conseil");
            if (!Arrays.asList("critique", "attention", "conseil", "ok").contains(niv)) niv = "conseil";
            constats.put(new JSONObject().put("niveau", niv).put("sujet", txt(a.opt("topic"), 20))
                    .put("titre", txt(a.opt("title"), 160)).put("texte", txt(a.opt("body"), 600)));
        }
        return j.put("heures", heures).put("pics", pics).put("constats", constats);
    }

    /** /api/stats/calendrier : une case par jour. */
    static JSONObject calendrier(JSONObject d) throws JSONException {
        JSONArray jours = new JSONArray();
        for (JSONObject j : objets(d.optJSONArray("days"))) {
            Object date = j.opt("date");
            if (!(date instanceof String) || !((String) date).matches("\\d{4}-\\d{2}-\\d{2}")) continue;
            JSONObject x = new JSONObject().put("date", txt(date, 10)).put("mesure", ou0(num(j, "observed")));
            put(x, "ram", num(j, "ram_pct"));
            put(x, "pointe", num(j, "peak_pct"));
            jours.put(x.put("saturee", ou0(num(j, "above90"))).put("alertes", ou0(num(j, "alerts"))));
        }
        return new JSONObject().put("jours", jours);
    }

    private static double ou0(Double v) {
        return v != null ? v : 0;
    }

    /** /api/stats/bilan : les 7 derniers jours en phrases, comparés aux 7 d'avant. */
    static JSONObject bilan(JSONObject d) throws JSONException {
        JSONObject b = new JSONObject();
        put(b, "debut", num(d, "from"));
        put(b, "fin", num(d, "to"));
        b.put("observe", ou0(num(d.optJSONObject("summary"), "observed")))
                .put("precedente", ou0(num(d.optJSONObject("previous"), "observed")));
        JSONArray lignes = new JSONArray(), l = d.optJSONArray("lines");
        for (int i = 0; l != null && i < l.length(); i++) if (l.opt(i) instanceof String) lignes.put(txt(l.opt(i), 300));
        return b.put("lignes", lignes).put("applis", applis(d.optJSONArray("top_apps"), 5));
    }

    // ---------------------------------------------------------------- export CSV (stats.js, exportCsv)

    /** Cellule comme sur le PC : nombre au dixième, virgule décimale ; texte entre guillemets ; vide si absent. */
    static String cellule(Object v) {
        if (v == null || v == JSONObject.NULL) return "";
        if (v instanceof Number && !(v instanceof Boolean)) {
            double d = ((Number) v).doubleValue();
            if (Double.isNaN(d) || Double.isInfinite(d)) return "";
            double r = Math.round(d * 10) / 10.0;
            String s = r == Math.rint(r) ? String.valueOf((long) r) : String.valueOf(r);
            return s.replace('.', ',');
        }
        return "\"" + String.valueOf(v).replace("\"", "\"\"") + "\"";
    }

    private static Object diviser(JSONArray a, int i, double par) {
        Object v = a != null ? a.opt(i) : null;
        return v instanceof Number && !(v instanceof Boolean) ? ((Number) v).doubleValue() / par : null;
    }

    /** Le CSV de /api/stats/day ou /api/stats/range, tel que l'exporte Faucon PC (Excel en français). */
    static String csv(JSONObject d, java.util.TimeZone zone) {
        StringBuilder b = new StringBuilder("\uFEFF");
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("dd/MM/yyyy HH:mm:ss", java.util.Locale.FRANCE);
        f.setTimeZone(zone);
        ligne(b, "Début", "RAM occupée (Go)", "RAM pointe (Go)", "Mémoire réservée (Go)", "Processeur (%)",
                "Échanges disque (pages/s)");
        JSONObject s = d.optJSONObject("series");
        JSONArray t = s != null ? s.optJSONArray("t") : null;
        for (int i = 0; t != null && i < t.length(); i++) {
            Object ts = t.opt(i);
            ligne(b, ts instanceof Number ? f.format(new java.util.Date((long) (((Number) ts).doubleValue() * 1000))) : null,
                    diviser(s.optJSONArray("ram"), i, 1024), diviser(s.optJSONArray("ram_max"), i, 1024),
                    diviser(s.optJSONArray("cm"), i, 1024), diviser(s.optJSONArray("cpu"), i, 1),
                    diviser(s.optJSONArray("pg"), i, 1));
        }
        b.append("\r\n");
        ligne(b, "Application", "Projet", "Moyenne quand active (Go)", "Pic (Go)", "Processeur moyen (%)", "Présence (%)");
        for (JSONObject a : objets(d.optJSONArray("top_apps"))) {
            ligne(b, txt(a.opt("label"), 200), txt(a.opt("project"), 200), div(num(a, "avg_running")), div(num(a, "peak")),
                    num(a, "cpu_avg"), num(a, "presence"));
        }
        return b.substring(0, b.length() - 2);   // pas de fin de ligne après la dernière, comme join("\r\n")
    }

    private static Double div(Double v) {
        return v != null ? v / 1024 : null;
    }

    private static void ligne(StringBuilder b, Object... cellules) {
        for (int i = 0; i < cellules.length; i++) b.append(i > 0 ? ";" : "").append(cellule(cellules[i]));
        b.append("\r\n");
    }

    static List<JSONObject> objets(JSONArray a) {
        List<JSONObject> l = new ArrayList<>();
        if (a == null) return l;
        for (int i = 0; i < a.length(); i++) {
            JSONObject x = a.optJSONObject(i);
            if (x != null) l.add(x);
        }
        return l;
    }

    private static <T> List<T> premiers(List<T> l, int n) {
        return l.size() > n ? l.subList(0, n) : l;
    }

    /** Un nombre fini, ou null (absent, nul, texte, booléen). */
    static Double num(JSONObject o, String k) {
        return num(o != null ? o.opt(k) : null);
    }

    static Double num(Object v) {
        if (!(v instanceof Number) || v instanceof Boolean) return null;
        double d = ((Number) v).doubleValue();
        return Double.isNaN(d) || Double.isInfinite(d) ? null : d;
    }

    private static void put(JSONObject o, String k, Double v) throws JSONException {
        o.put(k, v != null ? (Object) v : JSONObject.NULL);
    }

    /** Texte venu de Faucon : sans caractère de contrôle ni tiret cadratin, borné. */
    static String txt(Object v, int limite) {
        if (v == null || v == JSONObject.NULL || v instanceof JSONObject || v instanceof JSONArray) return "";
        String s = String.valueOf(v).replaceAll("[\\p{Cntrl}\\u200B-\\u200F\\u2028-\\u202E\\u2060-\\u2069\\uFEFF]", " ")
                .replace('\u2014', ',').trim();
        return s.length() > limite ? s.substring(0, limite) : s;
    }
}
