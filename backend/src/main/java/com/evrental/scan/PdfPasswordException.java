package com.evrental.scan;

/**
 * The PDF is locked and the password is missing or wrong.
 *
 * <p>Code only, like {@link UnsupportedDocumentException}: the password is
 * typed by the operator from the rider's card and must never reach a log line,
 * a message or a stack trace.
 */
public class PdfPasswordException extends Exception {

    /** Locked, and the caller gave no password. */
    public static final String PDF_PASSWORD_REQUIRED = "PDF_PASSWORD_REQUIRED";
    /** Locked, and the password given does not open it. */
    public static final String PDF_PASSWORD_WRONG = "PDF_PASSWORD_WRONG";

    private final String code;

    public PdfPasswordException(String code) {
        super(code, null, false, false);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
