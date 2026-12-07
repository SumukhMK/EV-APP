package com.evrental.scan;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * What this deployment can do beyond reading QR codes.
 *
 * <p>Both are off by default and switched on per deployment: OCR with
 * {@code SCAN_OCR_ENGINE=tesseract}, storage with {@code SCAN_STORAGE_ENABLED}
 * plus the bucket settings. The screens ask {@code /capabilities} instead of
 * assuming, so the same frontend works against a deployment with either on.
 *
 * @param ocrEngine {@code none}, or the engine that reads printed text
 * @param storageEnabled whether a masked copy of a document may be kept
 */
@ConfigurationProperties("app.scan")
public record ScanProperties(String ocrEngine, boolean storageEnabled) {

    public static final String NO_OCR = "none";

    public ScanProperties {
        ocrEngine = ocrEngine == null || ocrEngine.isBlank() ? NO_OCR : ocrEngine.trim();
    }

    public boolean ocrAvailable() {
        return !NO_OCR.equalsIgnoreCase(ocrEngine);
    }
}
