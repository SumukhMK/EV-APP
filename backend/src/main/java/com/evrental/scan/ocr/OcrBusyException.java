package com.evrental.scan.ocr;

/**
 * 503: the single OCR slot stayed taken for the whole wait.
 *
 * <p>Tesseract is a separate process of 100-150 MB, so only one runs at a time
 * on a small instance; a second caller waits briefly and is then asked to retry.
 */
public class OcrBusyException extends RuntimeException {

    public OcrBusyException() {
        super("Reading is busy. Try again in a minute.");
    }
}
