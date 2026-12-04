import com.android.apksig.ApkVerifier;

import java.io.File;
import java.security.cert.X509Certificate;
import java.util.List;

/**
 * Verify — 用 apksig 的 ApkVerifier 校验 APK 签名（v1 + v2）。
 *
 * 用法:
 *   java -cp build/signer:apksig.jar Verify <apk> [minSdk=24]
 * 退出码: 0 = 通过；1 = 验证失败。
 */
public final class Verify {
    public static void main(String[] args) throws Exception {
        if (args.length < 1) {
            System.err.println("usage: Verify <apk> [minSdk]");
            System.exit(2);
        }
        File apk = new File(args[0]);
        int minSdk = args.length > 1 ? Integer.parseInt(args[1]) : 24;
        if (!apk.isFile()) {
            System.err.println("Verify: APK not found: " + apk);
            System.exit(2);
        }

        ApkVerifier.Result result = verify(apk, minSdk);
        // apksig 在 minCheckedPlatformVersion >= 24 时不会校验 v1（v1 只对 <24 有意义）。
        // 任务要求 v1+v2 都开，所以额外用 platform 21 校验一次 v1 是否存在且有效。
        ApkVerifier.Result v1Check = minSdk < 24 ? result : verify(apk, 21);
        boolean v1Verified = result.isVerifiedUsingV1Scheme() || v1Check.isVerifiedUsingV1Scheme();

        List<X509Certificate> certs = result.getSignerCertificates();
        System.out.println("Verify: apk=" + apk);
        System.out.println("Verify: minSdk=" + minSdk);
        System.out.println("Verify: verified=" + result.isVerified());
        System.out.println("Verify: v1=" + v1Verified + " (v1 scheme checked at platform " +
                           (minSdk < 24 ? minSdk : 21) + ")");
        System.out.println("Verify: v2=" + result.isVerifiedUsingV2Scheme());
        System.out.println("Verify: v3=" + result.isVerifiedUsingV3Scheme());
        System.out.println("Verify: signerCount=" + certs.size());
        for (X509Certificate c : certs) {
            System.out.println("Verify: signer=" + c.getSubjectX500Principal().getName());
        }
        for (Object e : result.getErrors()) {
            System.out.println("Verify: error=" + e);
        }
        for (Object w : result.getWarnings()) {
            System.out.println("Verify: warning=" + w);
        }

        boolean ok = result.isVerified()
                && result.isVerifiedUsingV2Scheme()
                && v1Verified
                && certs.size() > 0;
        System.out.println("Verify: result=" + (ok ? "PASS" : "FAIL"));
        if (!ok) System.exit(1);
    }

    private static ApkVerifier.Result verify(File apk, int minSdk) throws Exception {
        return new ApkVerifier.Builder(apk)
                .setMinCheckedPlatformVersion(minSdk)
                .build()
                .verify();
    }
}
