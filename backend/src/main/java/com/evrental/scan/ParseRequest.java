package com.evrental.scan;

import java.util.List;

/**
 * What a phone read on its own: the QR text from its camera, or the lines its
 * text recogniser found.
 *
 * @param qrText the QR's raw text, when the device decoded one
 * @param textLines printed lines from on-device OCR (read from a later phase on)
 * @param deviceSource {@code QR} or {@code OCR}; informational only
 */
public record ParseRequest(String qrText, List<String> textLines, String deviceSource) {

    /**
     * Sizes only: the QR text and the lines are a rider's card (C25), and the
     * source is printed only when it is one of the two known values.
     */
    @Override
    public String toString() {
        boolean known = "QR".equals(deviceSource) || "OCR".equals(deviceSource);
        return "ParseRequest[qrText=" + (qrText == null ? "none" : "given")
                + ", textLines=" + (textLines == null ? 0 : textLines.size())
                + ", deviceSource=" + (known ? deviceSource : "other") + "]";
    }
}
