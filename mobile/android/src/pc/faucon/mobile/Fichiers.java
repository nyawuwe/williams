package pc.faucon.mobile;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Prête un document reçu à une autre application (ACTION_VIEW), en lecture seule. Ne sert que les fichiers de
 * files/wa/media, chemin canonique vérifié : rien d'autre du stockage privé ne peut en sortir. Non exporté :
 * seule l'application qui reçoit l'autorisation de lire une adresse précise peut l'ouvrir.
 */
public final class Fichiers extends ContentProvider {
    static final String AUTORITE = "pc.faucon.mobile.fichiers";

    /** content://pc.faucon.mobile.fichiers/<chemin sous media>?nom=…&type=… */
    static Uri uri(Context c, String chemin, String nom, String mime) throws IOException {
        File racine = racine(c), f = new File(chemin).getCanonicalFile();
        if (!f.getPath().startsWith(racine.getPath() + File.separator)) throw new IOException("hors du dossier des médias");
        Uri.Builder b = new Uri.Builder().scheme("content").authority(AUTORITE);
        for (String s : f.getPath().substring(racine.getPath().length() + 1).split(Pattern.quote(File.separator))) {
            b.appendPath(s);
        }
        if (nom != null && !nom.isEmpty()) b.appendQueryParameter("nom", nom);
        if (mime != null && !mime.isEmpty()) b.appendQueryParameter("type", mime);
        return b.build();
    }

    private static File racine(Context c) throws IOException {
        return new File(new File(c.getFilesDir(), "wa"), "media").getCanonicalFile();
    }

    private File fichier(Uri u) throws FileNotFoundException {
        Context c = getContext();
        if (c == null || u.getPathSegments().isEmpty()) throw new FileNotFoundException("introuvable");
        try {
            File racine = racine(c);
            File f = new File(racine, TextUtils.join(File.separator, u.getPathSegments())).getCanonicalFile();
            if (!f.getPath().startsWith(racine.getPath() + File.separator) || !f.isFile()) {
                throw new FileNotFoundException("introuvable");
            }
            return f;
        } catch (IOException e) {
            throw new FileNotFoundException("introuvable");
        }
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new SecurityException("lecture seule");
        return ParcelFileDescriptor.open(fichier(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        String t = uri.getQueryParameter("type");
        if (t != null && !t.isEmpty()) return t;
        String nom = nom(uri, null);
        int p = nom.lastIndexOf('.');
        String m = p < 0 ? null : MimeTypeMap.getSingleton().getMimeTypeFromExtension(nom.substring(p + 1).toLowerCase(Locale.ROOT));
        return m != null ? m : "application/octet-stream";
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] args, String tri) {
        File f;
        try {
            f = fichier(uri);
        } catch (FileNotFoundException e) {
            return null;
        }
        String[] demandees = projection != null ? projection : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        List<String> colonnes = new ArrayList<>();
        List<Object> valeurs = new ArrayList<>();
        for (String col : demandees) {
            if (OpenableColumns.DISPLAY_NAME.equals(col)) {
                colonnes.add(col);
                valeurs.add(nom(uri, f));
            } else if (OpenableColumns.SIZE.equals(col)) {
                colonnes.add(col);
                valeurs.add(f.length());
            }
        }
        MatrixCursor c = new MatrixCursor(colonnes.toArray(new String[0]), 1);
        c.addRow(valeurs.toArray());
        return c;
    }

    /** Le nom d'origine du document (paramètre nom), sans séparateur de chemin ; sinon celui du fichier. */
    private static String nom(Uri uri, File f) {
        String n = uri.getQueryParameter("nom");
        if (n != null) n = n.replace('/', '_').replace('\\', '_').trim();
        if (n != null && !n.isEmpty()) return n;
        String dernier = uri.getLastPathSegment();
        return f != null ? f.getName() : dernier != null ? dernier : "fichier";
    }

    @Override
    public Uri insert(Uri uri, ContentValues valeurs) {
        throw new UnsupportedOperationException("lecture seule");
    }

    @Override
    public int delete(Uri uri, String selection, String[] args) {
        throw new UnsupportedOperationException("lecture seule");
    }

    @Override
    public int update(Uri uri, ContentValues valeurs, String selection, String[] args) {
        throw new UnsupportedOperationException("lecture seule");
    }
}
