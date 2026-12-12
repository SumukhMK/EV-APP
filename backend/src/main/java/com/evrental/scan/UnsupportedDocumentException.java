package com.evrental.scan;

/**
 * An upload the scan cannot or will not read.
 *
 * <p>The message is only the code. File bytes belong to a rider, so neither
 * they nor anything read from them may reach a log line or a stack trace.
 */
public class UnsupportedDocumentException extends Exception {

    /** An iPhone HEIC photo: valid, but no decoder is bundled. */
    public static final String HEIC_NOT_SUPPORTED = "HEIC_NOT_SUPPORTED";
    /** Not a JPEG, PNG or PDF, or an image that cannot be decoded. */
    public static final String UNSUPPORTED_FILE = "UNSUPPORTED_FILE";
    /** More pixels than any phone photo; refused before it is decoded. */
    public static final String IMAGE_TOO_LARGE = "IMAGE_TOO_LARGE";
    /** A PDF far bigger than any e-Aadhaar; refused before it is parsed. */
    public static final String PDF_TOO_LARGE = "PDF_TOO_LARGE";
    /** Not a JPEG or PNG where only a photo is read (the chassis plate or RC). */
    public static final String PHOTO_ONLY = "PHOTO_ONLY";
    /** More pages than an e-Aadhaar has; refused before any text is read. */
    public static final String PDF_TOO_MANY_PAGES = "PDF_TOO_MANY_PAGES";

    private final String code;

    public UnsupportedDocumentException(String code) {
        super(code, null, false, false);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
