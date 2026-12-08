package dev.dshgeek.probe;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

public final class CredentialStore {
    private static final String ALIAS = "dev.dshgeek.probe.deepseek.aes";
    private static final String STORE = "AndroidKeyStore", CIPHER = "AES/GCM/NoPadding", ENTRY = "encrypted";

    private CredentialStore() {}

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("deepseek_credentials", Context.MODE_PRIVATE);
    }

    private static KeyStore store() throws Exception {
        KeyStore ks = KeyStore.getInstance(STORE);
        ks.load(null);
        return ks;
    }

    public static synchronized void save(Context context, String value) {
        if (value == null || !value.matches("[!-~]{1,512}")) throw new IllegalArgumentException("密钥无效。");
        byte[] plain = value.getBytes(StandardCharsets.US_ASCII);
        try {
            KeyStore ks = store();
            SecretKey key = (SecretKey)ks.getKey(ALIAS, null);
            if (key == null) {
                KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE);
                generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                        .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setRandomizedEncryptionRequired(true).build());
                key = generator.generateKey();
            }
            Cipher cipher = Cipher.getInstance(CIPHER);
            cipher.init(Cipher.ENCRYPT_MODE, key); // Keystore supplies a fresh random IV on every save.
            byte[] iv = cipher.getIV(), encrypted = cipher.doFinal(plain);
            if (iv.length != 12 || encrypted.length != plain.length + 16) throw new GeneralSecurityException();
            byte[] blob = ByteBuffer.allocate(iv.length + encrypted.length).put(iv).put(encrypted).array();
            if (!prefs(context).edit().putString(ENTRY, Base64.encodeToString(blob, Base64.NO_WRAP)).commit()) {
                // A failed disk commit can still update SharedPreferences' in-memory cache.
                ks.deleteEntry(ALIAS);
                throw new GeneralSecurityException();
            }
        } catch (Exception e) {
            throw new IllegalStateException("无法安全保存密钥。");
        } finally { Arrays.fill(plain, (byte)0); }
    }

    public static synchronized String load(Context context) {
        byte[] plain = null;
        try {
            String encoded = prefs(context).getString(ENTRY, null);
            if (encoded == null) return null;
            if (encoded.length() > 720) throw new GeneralSecurityException();
            byte[] blob = Base64.decode(encoded, Base64.NO_WRAP);
            if (blob.length <= 28 || blob.length > 540) throw new GeneralSecurityException();
            Cipher cipher = Cipher.getInstance(CIPHER);
            cipher.init(Cipher.DECRYPT_MODE, store().getKey(ALIAS, null), new GCMParameterSpec(128, blob, 0, 12));
            plain = cipher.doFinal(blob, 12, blob.length - 12);
            for (byte b : plain) if (b < 33 || b > 126) throw new GeneralSecurityException();
            return new String(plain, StandardCharsets.US_ASCII);
        } catch (Exception e) {
            throw new IllegalStateException("无法解密已保存的密钥，请清除后重新输入。");
        } finally { if (plain != null) Arrays.fill(plain, (byte)0); }
    }

    public static synchronized boolean has(Context context) {
        return prefs(context).contains(ENTRY);
    }

    public static synchronized void forget(Context context) {
        try {
            try { store().deleteEntry(ALIAS); }
            finally {
                if (!prefs(context).edit().remove(ENTRY).commit()) throw new GeneralSecurityException();
            }
        } catch (Exception e) {
            throw new IllegalStateException("无法确认已清除密钥，请重试。");
        }
    }
}
