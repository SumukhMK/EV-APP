package com.evrental.scan.ocr;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Rectangle;
import org.junit.jupiter.api.Test;

class OcrTsvParseTest {

    private static final String HEADER =
            "level\tpage_num\tblock_num\tpar_num\tline_num\tword_num\tleft\ttop\twidth\theight\tconf\ttext\n";

    @Test
    void wordsKeepTheirBoxesAndGroupIntoLines() {
        String tsv = HEADER
                + "1\t1\t0\t0\t0\t0\t0\t0\t800\t1000\t-1\t\n"
                + "4\t1\t1\t1\t1\t0\t10\t20\t300\t40\t-1\t\n"
                + "5\t1\t1\t1\t1\t1\t10\t20\t100\t40\t96.5\tDOB:\n"
                + "5\t1\t1\t1\t1\t2\t120\t20\t190\t40\t91\t15/03/1994\n"
                + "5\t1\t1\t1\t2\t1\t10\t80\t150\t40\t88\tMale\n"
                + "5\t1\t1\t1\t2\t2\t170\t80\t50\t40\t12\tnoise\n"
                + "5\t1\t1\t1\t2\t3\t230\t80\t50\t40\t-1\t \n";

        OcrPage page = TesseractCliEngine.parseTsv(tsv);

        // The unsure word is kept for the masker, but left out of the text.
        assertThat(page.words()).hasSize(4);
        assertThat(page.words().get(1).box()).isEqualTo(new Rectangle(120, 20, 190, 40));
        assertThat(page.words().get(1).conf()).isEqualTo(91);
        assertThat(page.words().get(3).text()).isEqualTo("noise");
        assertThat(page.words().get(3).conf()).isEqualTo(12);
        assertThat(page.lines()).containsExactly("DOB: 15/03/1994", "Male");
    }

    @Test
    void aLineOfOnlyUnsureWordsIsLeftOutOfTheText() {
        String tsv = HEADER
                + "5\t1\t1\t1\t1\t1\t10\t20\t100\t40\t20\t2345\n"
                + "5\t1\t1\t1\t1\t2\t120\t20\t100\t40\t25\t6789\n"
                + "5\t1\t1\t1\t2\t1\t10\t80\t150\t40\t88\tMale\n";

        OcrPage page = TesseractCliEngine.parseTsv(tsv);

        assertThat(page.words()).extracting(OcrWord::text).containsExactly("2345", "6789", "Male");
        assertThat(page.lines()).containsExactly("Male");
    }

    @Test
    void emptyOutputGivesAnEmptyPage() {
        assertThat(TesseractCliEngine.parseTsv("").words()).isEmpty();
    }
}
