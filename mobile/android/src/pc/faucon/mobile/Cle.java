package pc.faucon.mobile;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.security.GeneralSecurityException;
import java.security.Key;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * La clé de session : 32 octets tirés au hasard, qui chiffrent le magasin WhatsApp du cœur (files/wa). Ils sont gardés
 * dans no_backup/cle-session.bin (IV puis chiffré), chiffrés en AES-256-GCM par une clé de l'AndroidKeyStore
 * (alias « faucon-session », sans authentification de l'utilisateur), qui ne sort jamais du téléphone.
 * Si cette clé est perdue (restauration, effacement des identifiants), la session ne se relit plus : elle est
 * effacée, une clé neuve est tirée, et l'écran d'appairage le dit (perdue).
 */
final class Cle {
    private static final String ALIAS = "faucon-session";
    private static final String MAGASIN = "AndroidKeyStore";
    private static final String CHIFFRE = "AES/GCM/NoPadding";
    private static final int IV = 12;

    private final Context c;
    /** Vrai si une session existante a dû être effacée faute de pouvoir relire sa clé. */
    boolean perdue;

    Cle(Context c) {
        this.c = c;
    }

    /** La clé en hexadécimal (64 caractères). Bloquant (Keystore, disque) : jamais sur le fil principal. */
    String hex() throws GeneralSecurityException, IOException {
        File fichier = new File(c.getNoBackupFilesDir(), "cle-session.bin");
        File session = new File(c.getFilesDir(), "wa");
        KeyStore ks = KeyStore.getInstance(MAGASIN);
        ks.load(null);
        if (fichier.isFile()) {
            try {
                return hex(dechiffrer(ks, lire(fichier)));
            } catch (GeneralSecurityException | IOException e) {
                perdue = session.exists();
            }
        } else {
            perdue = session.exists();   // une session sans sa clé ne se relit pas
        }
        effacer(session);
        if (ks.containsAlias(ALIAS)) ks.deleteEntry(ALIAS);
        byte[] cle = new byte[32];
        new SecureRandom().nextBytes(cle);
        Cipher ci = Cipher.getInstance(CHIFFRE);
        ci.init(Cipher.ENCRYPT_MODE, cleDuMagasin());   // l'IV est tiré par le Keystore
        byte[] iv = ci.getIV(), chiffre = ci.doFinal(cle);
        if (iv.length != IV) throw new GeneralSecurityException("IV inattendu");
        File provisoire = new File(fichier.getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(provisoire)) {
            out.write(iv);
            out.write(chiffre);
            out.getFD().sync();
        }
        if (!provisoire.renameTo(fichier)) throw new IOException("clé de session non écrite");
        return hex(cle);
    }

    private static byte[] dechiffrer(KeyStore ks, byte[] tout) throws GeneralSecurityException {
        Key k = ks.getKey(ALIAS, null);
        if (!(k instanceof SecretKey) || tout.length <= IV) throw new GeneralSecurityException("clé de session illisible");
        Cipher ci = Cipher.getInstance(CHIFFRE);
        ci.init(Cipher.DECRYPT_MODE, k, new GCMParameterSpec(128, tout, 0, IV));
        byte[] cle = ci.doFinal(tout, IV, tout.length - IV);
        if (cle.length != 32) throw new GeneralSecurityException("clé de session illisible");
        return cle;
    }

    private static SecretKey cleDuMagasin() throws GeneralSecurityException {
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, MAGASIN);
        g.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setUserAuthenticationRequired(false)
                .build());
        return g.generateKey();
    }

    private static byte[] lire(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[256];
            int n;
            while ((n = in.read(b)) > 0) {
                out.write(b, 0, n);
                if (out.size() > 4096) throw new IOException("clé de session illisible");
            }
            return out.toByteArray();
        }
    }

    private static String hex(byte[] b) {
        char[] h = new char[b.length * 2];
        String chiffres = "0123456789abcdef";
        for (int i = 0; i < b.length; i++) {
            h[2 * i] = chiffres.charAt((b[i] >> 4) & 0xf);
            h[2 * i + 1] = chiffres.charAt(b[i] & 0xf);
        }
        Arrays.fill(b, (byte) 0);
        return new String(h);
    }

    /** Efface un dossier et son contenu, sans jamais suivre un lien symbolique hors de lui. */
    static void effacer(File f) {
        if (!Files.isSymbolicLink(f.toPath())) {
            File[] enfants = f.listFiles();
            if (enfants != null) for (File e : enfants) effacer(e);
        }
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }
}
