import com.android.apksig.ApkSigner;

import java.io.File;
import java.io.FileInputStream;
import java.security.Key;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.util.Collections;
import java.util.List;

/**
 * Signer — 用 apksig 的 ApkSigner 对 APK 做 v1 + v2 签名。
 *
 * 用法:
 *   java -cp build/signer:apksig.jar Signer <in.apk> <out.apk> <keystore> <alias> <storepass> [keypass] [minSdk]
 */
public final class Signer {
    public static void main(String[] args) throws Exception {
        if (args.length < 5) {
            System.err.println("usage: Signer <in.apk> <out.apk> <keystore> <alias> <storepass> [keypass] [minSdk]");
            System.exit(2);
        }
        File in = new File(args[0]);
        File out = new File(args[1]);
        File keystoreFile = new File(args[2]);
        String alias = args[3];
        char[] storePass = args[4].toCharArray();
        char[] keyPass = args.length > 5 && !args[5].isEmpty() ? args[5].toCharArray() : storePass;
        int minSdk = args.length > 6 ? Integer.parseInt(args[6]) : 24;

        if (!in.isFile()) {
            System.err.println("Signer: input APK not found: " + in);
            System.exit(2);
        }
        if (!keystoreFile.isFile()) {
            System.err.println("Signer: keystore not found: " + keystoreFile);
            System.exit(2);
        }

        KeyStore ks = loadKeyStore(keystoreFile, storePass);
        Key key = ks.getKey(alias, keyPass);
        if (!(key instanceof PrivateKey)) {
            throw new IllegalStateException("alias " + alias + " has no private key");
        }
        X509Certificate cert = (X509Certificate) ks.getCertificate(alias);
        if (cert == null) {
            throw new IllegalStateException("alias " + alias + " has no certificate");
        }

        ApkSigner.SignerConfig signerConfig = new ApkSigner.SignerConfig.Builder(
                alias, (PrivateKey) key, Collections.singletonList(cert)).build();

        ApkSigner signer = new ApkSigner.Builder(Collections.singletonList(signerConfig))
                .setInputApk(in)
                .setOutputApk(out)
                .setV1SigningEnabled(true)
                .setV2SigningEnabled(true)
                .setV3SigningEnabled(true)
                .setMinSdkVersion(minSdk)
                .build();
        signer.sign();

        System.out.println("Signer: signed " + in + " -> " + out);
        System.out.println("Signer: alias=" + alias + " minSdk=" + minSdk + " v1=true v2=true");
        System.out.println("Signer: subject=" + cert.getSubjectX500Principal().getName());
        System.out.println("Signer: certSha256=" + sha256(cert.getEncoded()));
    }

    private static KeyStore loadKeyStore(File file, char[] storePass) throws Exception {
        Exception last = null;
        for (String type : new String[]{"JKS", "PKCS12"}) {
            try (FileInputStream in = new FileInputStream(file)) {
                KeyStore ks = KeyStore.getInstance(type);
                ks.load(in, storePass);
                return ks;
            } catch (Exception e) {
                last = e;
            }
        }
        throw last;
    }

    private static String sha256(byte[] data) throws Exception {
        byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(data);
        StringBuilder sb = new StringBuilder();
        for (byte b : digest) sb.append(String.format("%02x", b));
        return sb.toString();
    }
}
