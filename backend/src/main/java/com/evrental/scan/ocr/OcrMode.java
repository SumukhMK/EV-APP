package com.evrental.scan.ocr;

/** What the page layout is, which decides how Tesseract segments it. */
public enum OcrMode {
    /** A whole card or letter: {@code --psm 3}, automatic page segmentation. */
    CARD(3, null),
    /** Scattered words with no layout to rely on: {@code --psm 11}. */
    SPARSE(11, null),
    /** A chassis plate: sparse, and only the characters a VIN may contain (no I, O or Q). */
    CHASSIS(11, "ABCDEFGHJKLMNPRSTUVWXYZ0123456789");

    private final int psm;
    private final String whitelist;

    OcrMode(int psm, String whitelist) {
        this.psm = psm;
        this.whitelist = whitelist;
    }

    public int psm() {
        return psm;
    }

    /** Allowed characters, or null when Tesseract may read anything. */
    public String whitelist() {
        return whitelist;
    }
}
