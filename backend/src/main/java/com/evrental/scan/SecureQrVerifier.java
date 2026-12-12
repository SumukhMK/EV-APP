package com.evrental.scan;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.security.GeneralSecurityException;
import java.security.PublicKey;
import java.security.Signature;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

/**
 * Checks the RSA signature UIDAI puts at the end of every Secure QR.
 *
 * <p>UIDAI rotates its signing certificate and old cards stay in wallets for
 * years, so any of several keys may be the right one; a signature is good if
 * one of them accepts it. Certificate expiry is deliberately not checked: a
 * card printed while a certificate was valid stays genuine after it lapses.
 *
 * <p>Holding no keys at all is allowed. Every signature then reads as not
 * verified, which is the honest answer, rather than the app refusing to start.
 */
public class SecureQrVerifier {

    /** Where the UIDAI certificates live; see the README beside them. */
    public static final String CERT_PATTERN = "classpath*:scan/uidai/*.cer";

    private final List<PublicKey> keys;

    public SecureQrVerifier(List<PublicKey> keys) {
        this.keys = List.copyOf(keys);
    }

    /**
     * Loads every {@code scan/uidai/*.cer} on the classpath, PEM or DER. A file
     * that is not a certificate fails loudly: someone put it there meaning it to
     * count, and silently skipping it would leave real cards unverified.
     */
    public static SecureQrVerifier fromClasspath() {
        try {
            Resource[] found = new PathMatchingResourcePatternResolver().getResources(CERT_PATTERN);
            Arrays.sort(found, Comparator.comparing(r -> String.valueOf(r.getFilename())));
            CertificateFactory x509 = CertificateFactory.getInstance("X.509");
            List<PublicKey> keys = new ArrayList<>();
            for (Resource r : found) {
                try (InputStream in = r.getInputStream()) {
                    keys.add(((X509Certificate) x509.generateCertificate(in)).getPublicKey());
                } catch (CertificateException e) {
                    throw new IllegalStateException("Unreadable UIDAI certificate: " + r.getFilename(), e);
                }
            }
            return new SecureQrVerifier(keys);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (CertificateException e) {
            throw new IllegalStateException(e);
        }
    }

    public int keyCount() {
        return keys.size();
    }

    /** SHA256withRSA over {@code signed}; true when any known key accepts it. */
    public boolean verify(byte[] signed, byte[] signature) {
        for (PublicKey key : keys) {
            try {
                Signature s = Signature.getInstance("SHA256withRSA");
                s.initVerify(key);
                s.update(signed);
                if (s.verify(signature)) {
                    return true;
                }
            } catch (GeneralSecurityException e) {
                // A malformed signature or a non-RSA key: this key does not vouch for it.
            }
        }
        return false;
    }
}
