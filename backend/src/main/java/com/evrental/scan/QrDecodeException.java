package com.evrental.scan;

/**
 * An Aadhaar QR text that could not be turned into card data.
 *
 * <p>The message is only the code. The QR text is a person's name, address
 * and date of birth, so neither it nor any field read from it may reach a log
 * line or a stack trace.
 */
public class QrDecodeException extends Exception {

    /** Not a Secure QR number and not the old XML QR. */
    public static final String NOT_AADHAAR_QR = "NOT_AADHAAR_QR";
    /** A Secure QR whose version marker this code does not know (V3, ...). */
    public static final String UNSUPPORTED_QR_VERSION = "UNSUPPORTED_QR_VERSION";
    /** The text, or what it inflates to, is bigger than any real card QR. */
    public static final String QR_TOO_LARGE = "QR_TOO_LARGE";

    private final String code;

    public QrDecodeException(String code) {
        super(code, null, false, false);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
