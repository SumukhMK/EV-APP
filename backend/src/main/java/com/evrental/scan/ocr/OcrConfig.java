package com.evrental.scan.ocr;

import com.evrental.scan.ScanProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Picks the OCR engine from {@code app.scan.ocr-engine}: {@code tesseract} or {@code none}. */
@Configuration
public class OcrConfig {

    private static final Logger log = LoggerFactory.getLogger(OcrConfig.class);

    /**
     * A deployment that asks for Tesseract but has no binary gets no OCR rather
     * than a capability that promises it and fails on every scan.
     */
    @Bean
    public OcrEngine ocrEngine(ScanProperties properties) {
        if (!"tesseract".equalsIgnoreCase(properties.ocrEngine())) {
            if (properties.ocrAvailable()) {
                log.warn("Unknown app.scan.ocr-engine value; OCR is off");
            }
            return new NoOcrEngine();
        }
        if (!TesseractCliEngine.available()) {
            log.warn("app.scan.ocr-engine=tesseract but the tesseract binary is not runnable; OCR is off");
            return new NoOcrEngine();
        }
        return new TesseractCliEngine();
    }
}
