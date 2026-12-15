package com.evrental.scan;

import java.nio.charset.StandardCharsets;

/**
 * Identifies an upload from its first bytes. The file name and the declared
 * content type come from the client and prove nothing.
 */
public final class DocumentSniffer {

    private DocumentSniffer() {
    }

    public static DocumentType sniff(byte[] bytes) throws UnsupportedDocumentException {
        if (bytes != null) {
            if (startsWith(bytes, 0, 0xFF, 0xD8, 0xFF)) {
                return DocumentType.JPEG;
            }
            if (startsWith(bytes, 0, 0x89, 0x50, 0x4E, 0x47)) {
                return DocumentType.PNG;
            }
            if (startsWith(bytes, 0, '%', 'P', 'D', 'F', '-')) {
                return DocumentType.PDF;
            }
            if (bytes.length >= 12 && startsWith(bytes, 4, 'f', 't', 'y', 'p')) {
                String brand = new String(bytes, 8, 4, StandardCharsets.ISO_8859_1);
                if (brand.startsWith("hei") || brand.startsWith("mif") || brand.startsWith("msf")) {
                    throw new UnsupportedDocumentException(UnsupportedDocumentException.HEIC_NOT_SUPPORTED);
                }
            }
        }
        throw new UnsupportedDocumentException(UnsupportedDocumentException.UNSUPPORTED_FILE);
    }

    private static boolean startsWith(byte[] b, int offset, int... expected) {
        if (b.length < offset + expected.length) {
            return false;
        }
        for (int i = 0; i < expected.length; i++) {
            if ((b[offset + i] & 0xFF) != expected[i]) {
                return false;
            }
        }
        return true;
    }
}
