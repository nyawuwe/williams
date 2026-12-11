package pc.faucon.mobile;

import org.json.JSONObject;

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.TimeZone;

/** Sortie des conversions de statistiques de StatutPc et du CSV, pour essais-pc/comparer_stats.py. */
public final class StatsSortie {
    private static JSONObject lire(String dossier, String nom) throws Exception {
        return new JSONObject(new String(Files.readAllBytes(Paths.get(dossier, nom)), StandardCharsets.UTF_8));
    }

    public static void main(String[] a) throws Exception {
        PrintStream out = new PrintStream(System.out, true, "UTF-8");
        JSONObject jour = lire(a[0], "stats_day.json"), h24 = lire(a[0], "stats_range_24h.json");
        JSONObject r = new JSONObject()
                .put("jour", StatutPc.jour(jour))
                .put("h24", StatutPc.periode(h24))
                .put("j7", StatutPc.periode(lire(a[0], "stats_range_7j.json")))
                .put("calendrier", StatutPc.calendrier(lire(a[0], "stats_calendrier.json")))
                .put("bilan", StatutPc.bilan(lire(a[0], "stats_bilan.json")))
                .put("csv_jour", StatutPc.csv(jour, TimeZone.getTimeZone("UTC")))
                .put("csv_h24", StatutPc.csv(h24, TimeZone.getTimeZone("UTC")));
        out.println(r.toString());
    }
}
