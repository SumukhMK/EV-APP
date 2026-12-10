package com.evrental;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.evrental.scan.ocr.NoOcrEngine;
import com.evrental.scan.ocr.OcrEngine;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** {@code app.scan.ocr-engine=none} wires the no-op engine and /capabilities says so. */
@SpringBootTest(properties = "app.scan.ocr-engine=none")
class ScanOcrSwitchTest extends ScanTestBase {

    @Autowired
    OcrEngine engine;

    @Test
    void noneMeansNoOcr() throws Exception {
        assertThat(engine).isInstanceOf(NoOcrEngine.class);
        mvc.perform(get("/api/v1/scans/capabilities")
                        .header("Authorization", "Bearer " + tokenFor(STAFF_EMAIL)))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"ocr\":false,\"storage\":false}", true));
    }
}
