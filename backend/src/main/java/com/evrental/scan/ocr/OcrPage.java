package com.evrental.scan.ocr;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Everything one OCR pass recognised. */
public record OcrPage(List<OcrWord> words) {

    public OcrPage {
        words = List.copyOf(words);
    }

    public static OcrPage empty() {
        return new OcrPage(List.of());
    }

    /** The words rejoined into text lines, top to bottom, each word separated by a space. */
    public List<String> lines() {
        Map<Integer, StringBuilder> byLine = new TreeMap<>();
        for (OcrWord w : words) {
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
}
