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
}
