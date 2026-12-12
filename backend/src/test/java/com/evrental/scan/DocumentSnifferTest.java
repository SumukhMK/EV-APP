package com.evrental.scan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class DocumentSnifferTest {

    @Test
    void recognisesJpegPngAndPdfByTheirFirstBytes() throws Exception {
        assertThat(DocumentSniffer.sniff(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0}))
                .isEqualTo(DocumentType.JPEG);
        assertThat(DocumentSniffer.sniff(new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D}))
                .isEqualTo(DocumentType.PNG);
        assertThat(DocumentSniffer.sniff("%PDF-1.7\n".getBytes(StandardCharsets.ISO_8859_1)))
                .isEqualTo(DocumentType.PDF);
    }

    @Test
    void namesHeicSoTheRiderCanBeToldToConvertIt() {
        byte[] heic = new byte[] {0, 0, 0, 0x18, 'f', 't', 'y', 'p', 'h', 'e', 'i', 'c', 0, 0, 0, 0};
        assertThatThrownBy(() -> DocumentSniffer.sniff(heic))
                .isInstanceOfSatisfying(UnsupportedDocumentException.class,
                        e -> assertThat(e.code()).isEqualTo("HEIC_NOT_SUPPORTED"));
    }

    @Test
    void refusesEverythingElse() {
        assertThatThrownBy(() -> DocumentSniffer.sniff("just some notes".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOfSatisfying(UnsupportedDocumentException.class,
                        e -> assertThat(e.code()).isEqualTo("UNSUPPORTED_FILE"));
        assertThatThrownBy(() -> DocumentSniffer.sniff(new byte[0]))
                .isInstanceOfSatisfying(UnsupportedDocumentException.class,
                        e -> assertThat(e.code()).isEqualTo("UNSUPPORTED_FILE"));
    }
}
