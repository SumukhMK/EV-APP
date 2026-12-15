package com.evrental.scan;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.GZIPOutputStream;

/**
 * Builds Aadhaar QR texts the way UIDAI does, signed with a test key.
 *
 * <p>Real Secure QR samples carry a real person's data, so the tests build
 * their own: text fields joined by 0xFF, a fake photo, the optional email and
 * mobile hashes, then a SHA256withRSA signature over everything before it,
 * gzipped and written out as one big decimal number.
 */
public final class SecureQrFixtures {

    public static final String NAME = "Ravi Kumar";
    static final String DOB = "15-03-1994";
    static final String PINCODE = "560027";
    static final String VTC = "Bengaluru";
    /** Last four of the valid test number 234567890124, then a timestamp. */
    static final String REFERENCE_ID = "0124" + "20240315101530123";

    private SecureQrFixtures() {}

    /**
     * The seed of {@link #KEY}. A key drawn fresh per run made the QR text,
     * and so the rendered code, differ every run; ZXing misses a small share
     * of perfect synthetic codes, so image tests failed about 1 run in 100.
     */
    static final long KEY_SEED = 1;
    /** Another fixed key, for "signed by someone else". */
    static final long OTHER_KEY_SEED = 2;

    /** The one test signing key, the same on every run (see {@link #KEY_SEED}). */
    public static final KeyPair KEY = keyFromSeed(KEY_SEED);

    /** A 2048-bit RSA key generated from a seeded SHA1PRNG, so equal seeds give equal keys. */
    public static KeyPair keyFromSeed(long seed) {
        try {
            SecureRandom random = SecureRandom.getInstance("SHA1PRNG");
            random.setSeed(BigInteger.valueOf(seed).toByteArray());
            KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
            gen.initialize(2048, random);
            return gen.generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The text fields in UIDAI order; {@code version} null means V1. */
    static List<String> textFields(String version, int indicator) {
        List<String> fields = new ArrayList<>();
        if (version != null) {
            fields.add(version);
        }
        fields.addAll(List.of(
                String.valueOf(indicator), REFERENCE_ID, NAME, DOB, "M",
                "S/O Suresh Kumar", "Bengaluru Urban", "Near Water Tank", "12/3",
                "Hebbal Layout", PINCODE, "RT Nagar PO", "Karnataka", "4th Cross",
                "Bengaluru North", VTC));
        if (version != null) {
            fields.add("9876");
        }
        return fields;
    }

    /**
     * The bytes UIDAI signs: every text field followed by 0xFF, the photo,
     * then a 32-byte hash per indicator bit. The photo deliberately starts with
     * the JPEG 2000 marker FF 4F FF 51, so a decoder that miscounts the text
     * fields reads garbage instead of passing by luck.
     */
    static byte[] signedPart(List<String> fields, int indicator) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (String f : fields) {
            out.writeBytes(f.getBytes(StandardCharsets.ISO_8859_1));
            out.write(0xFF);
        }
        byte[] photo = new byte[100];
        Arrays.fill(photo, (byte) 0x41);
        photo[0] = (byte) 0xFF;
        photo[1] = (byte) 0x4F;
        photo[2] = (byte) 0xFF;
        photo[3] = (byte) 0x51;
        out.writeBytes(photo);
        if (indicator == 1 || indicator == 3) {
            out.writeBytes(filled(32, 0xEE));
        }
        if (indicator == 2 || indicator == 3) {
            out.writeBytes(filled(32, 0xDD));
        }
        return out.toByteArray();
    }

    static byte[] sign(byte[] data, PrivateKey key) {
        try {
            Signature s = Signature.getInstance("SHA256withRSA");
            s.initSign(key);
            s.update(data);
            return s.sign();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String v2(KeyPair key, int indicator) {
        return secure("V2", indicator, key);
    }

    static String v1(KeyPair key) {
        return secure(null, 0, key);
    }

    static String secure(String version, int indicator, KeyPair key) {
        byte[] signed = signedPart(textFields(version, indicator), indicator);
        return toQrText(concat(signed, sign(signed, key.getPrivate())));
    }

    /** A V2 payload signed, then one byte of the name changed. */
    static String tamperedV2(KeyPair key) {
        byte[] signed = signedPart(textFields("V2", 0), 0);
        byte[] sig = sign(signed, key.getPrivate());
        byte[] name = NAME.getBytes(StandardCharsets.ISO_8859_1);
        int at = indexOf(signed, name);
        signed[at] = (byte) 'S';
        return toQrText(concat(signed, sig));
    }

    /** Small on the wire, 100 KB once inflated. */
    static String gzipBomb() {
        return toQrText(new byte[100_000]);
    }

    static String oldXml(String uid) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<PrintLetterBarcodeData uid=\"" + uid + "\" name=\"" + NAME + "\" gender=\"M\""
                + " yob=\"1994\" co=\"S/O Suresh Kumar\" house=\"12/3\" street=\"4th Cross\""
                + " lm=\"Near Water Tank\" loc=\"Hebbal Layout\" vtc=\"" + VTC + "\" po=\"RT Nagar PO\""
                + " dist=\"Bengaluru Urban\" subdist=\"Bengaluru North\" state=\"Karnataka\""
                + " pc=\"" + PINCODE + "\" dob=\"15/03/1994\"/>";
    }

    /** Gzip, then the decimal form of the bytes as an unsigned number. */
    static String toQrText(byte[] payload) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(out)) {
            gz.write(payload);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return new BigInteger(1, out.toByteArray()).toString();
    }

    private static byte[] filled(int n, int value) {
        byte[] b = new byte[n];
        Arrays.fill(b, (byte) value);
        return b;
    }

    private static byte[] concat(byte[] a, byte[] b) {
        byte[] r = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, r, a.length, b.length);
        return r;
    }

    private static int indexOf(byte[] haystack, byte[] needle) {
        outer:
        for (int i = 0; i <= haystack.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return i;
        }
        throw new IllegalArgumentException("not found");
    }
}
