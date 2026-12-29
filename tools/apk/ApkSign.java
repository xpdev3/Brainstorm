import com.android.apksig.ApkSigner;
import com.android.apksig.ApkVerifier;

import java.io.File;
import java.io.FileInputStream;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;

/**
 * Signing and verification front-end for the APK build, wrapping the {@code apksig} library that
 * ships inside the Android build tools.
 *
 * <pre>
 * java ApkSign sign   keystore.jks storepass alias keypass unsigned.apk signed.apk
 * java ApkSign verify signed.apk
 * </pre>
 */
public final class ApkSign {

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            System.out.println("usage: ApkSign sign|verify ...");
            System.exit(2);
        }
        if ("sign".equals(args[0])) {
            sign(args);
        } else if ("verify".equals(args[0])) {
            verify(args);
        } else {
            System.out.println("unknown command: " + args[0]);
            System.exit(2);
        }
    }

    private static void sign(String[] args) throws Exception {
        if (args.length != 7) {
            System.out.println("usage: ApkSign sign keystore storepass alias keypass in.apk out.apk");
            System.exit(2);
        }
        KeyStore keyStore = KeyStore.getInstance("PKCS12");
        FileInputStream in = new FileInputStream(args[1]);
        try {
            keyStore.load(in, args[2].toCharArray());
        } finally {
            in.close();
        }
        PrivateKey key = (PrivateKey) keyStore.getKey(args[3], args[4].toCharArray());
        Certificate[] chain = keyStore.getCertificateChain(args[3]);
        if (key == null || chain == null || chain.length == 0) {
            throw new IllegalStateException("keystore has no key/certificate for alias " + args[3]);
        }
        List<X509Certificate> certificates = new ArrayList<X509Certificate>();
        for (int i = 0; i < chain.length; i++) {
            certificates.add((X509Certificate) chain[i]);
        }

        ApkSigner.SignerConfig signerConfig =
                new ApkSigner.SignerConfig.Builder("CERT", key, certificates).build();
        List<ApkSigner.SignerConfig> signerConfigs = new ArrayList<ApkSigner.SignerConfig>();
        signerConfigs.add(signerConfig);

        new ApkSigner.Builder(signerConfigs)
                .setInputApk(new File(args[5]))
                .setOutputApk(new File(args[6]))
                .setV1SigningEnabled(true)
                .setV2SigningEnabled(true)
                .setV3SigningEnabled(true)
                .setMinSdkVersion(21)
                .build()
                .sign();
        System.out.println("signed " + args[6]);
    }

    private static void verify(String[] args) throws Exception {
        ApkVerifier.Result result = new ApkVerifier.Builder(new File(args[1])).build().verify();
        System.out.println("verified          : " + result.isVerified());
        System.out.println("v1 (JAR) scheme   : " + result.isVerifiedUsingV1Scheme());
        System.out.println("v2 scheme         : " + result.isVerifiedUsingV2Scheme());
        System.out.println("v3 scheme         : " + result.isVerifiedUsingV3Scheme());
        List<X509Certificate> certs = result.getSignerCertificates();
        if (certs != null) {
            for (int i = 0; i < certs.size(); i++) {
                System.out.println("signer[" + i + "]          : " + certs.get(i).getSubjectDN());
            }
        }
        if (!result.getErrors().isEmpty()) {
            for (int i = 0; i < result.getErrors().size(); i++) {
                System.out.println("error             : " + result.getErrors().get(i));
            }
        }
    }
}
