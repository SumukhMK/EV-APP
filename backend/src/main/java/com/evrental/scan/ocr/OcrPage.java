package com.evrental.scan.ocr;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Everything one OCR pass recognised, however unsure. The masker looks at
 * every word, because a printed number OCR was unsure of is still readable
 * on the stored copy (C26); the text parsers see only {@link #lines()},
 * which leave the unsure words out.
 */
public record OcrPage(List<OcrWord> words) {

    /** Words under this Tesseract confidence (0-100) are noise to the text parsers. */
    public static final int MIN_TEXT_CONFIDENCE = 30;

    public OcrPage {
        words = List.copyOf(words);
    }

    public static OcrPage empty() {
        return new OcrPage(List.of());
    }

    /**
     * The words of at least {@link #MIN_TEXT_CONFIDENCE} rejoined into text
     * lines, top to bottom, each word separated by a space.
     */
    public List<String> lines() {
        Map<Integer, StringBuilder> byLine = new TreeMap<>();
        for (OcrWord w : words) {
            if (w.conf() < MIN_TEXT_CONFIDENCE) {
                continue;
            }
            StringBuilder sb = byLine.computeIfAbsent(w.line(), k -> new StringBuilder());
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(w.text());
        }
        List<String> out = new ArrayList<>(byLine.size());
        byLine.values().forEach(sb -> out.add(sb.toString()));
        return out;
    }

    /** Counts only: the words are document content (C25). */
    @Override
    public String toString() {
        return "OcrPage[words=" + words.size() + "]";
    }
}
