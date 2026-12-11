package pc.faucon.mobile;

import org.json.JSONObject;

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * Pour comparer_statut.py : lit une réponse /api/status enregistrée et écrit, en UTF-8, ce qu'en fait StatutPc.
 * Hors Android, org.json vient d'une implémentation de bureau (celle d'Android Studio), jamais de l'APK.
 */
final class StatutSortie {
    public static void main(String[] a) throws Exception {
        JSONObject st = new JSONObject(new String(Files.readAllBytes(Paths.get(a[0])), StandardCharsets.UTF_8));
        new PrintStream(System.out, true, "UTF-8").println(StatutPc.releve(st, Double.parseDouble(a[1])));
    }
}
