package com.evrental.scan.ocr;

import com.evrental.scan.ImageLoader;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.imageio.ImageIO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Tesseract through its command line, not JNI.
 *
 * <p>The runtime image is Alpine (musl) and Tess4J's bundled natives are
 * glibc-only. A separate process also frees its 100-150 MB when it exits,
 * which matters on a 512 MB instance. The PNG goes in over stdin and the TSV
 * comes back over stdout, so nothing is written to disk.
 */
public class TesseractCliEngine implements OcrEngine {

    private static final Logger log = LoggerFactory.getLogger(TesseractCliEngine.class);

    static final int MIN_HEIGHT = 1000;
    static final long WAIT_SECONDS = 10;
    static final long PROCESS_SECONDS = 20;

    private final Semaphore slot = new Semaphore(1);

    /** Whether a runnable {@code tesseract} is on the PATH. */
    public static boolean available() {
        try {
            Process p = new ProcessBuilder("tesseract", "--version")
                    .redirectErrorStream(true).start();
            p.getOutputStream().close();
            p.getInputStream().readAllBytes();
            if (!p.waitFor(10, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return false;
            }
            return p.exitValue() == 0;
        } catch (IOException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    @Override
    public boolean enabled() {
        return true;
    }

    @Override
    public OcrPage read(BufferedImage img, OcrMode mode) {
        try {
            if (!slot.tryAcquire(WAIT_SECONDS, TimeUnit.SECONDS)) {
                throw new OcrBusyException();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new OcrBusyException();
        }
        try {
            // Inside the slot: the scaled raster is the biggest allocation here,
            // and only one caller at a time may hold one.
            int[] size = preparedSize(img);
            return toSourceCoordinates(run(prepare(img), mode), size[0], size[1], img.getWidth(), img.getHeight());
        } finally {
            slot.release();
        }
    }

    private OcrPage run(byte[] png, OcrMode mode) {
        List<String> cmd = new ArrayList<>(List.of("tesseract", "stdin", "stdout", "-l", "eng",
                "--psm", String.valueOf(mode.psm())));
        if (mode.whitelist() != null) {
            cmd.add("-c");
            cmd.add("tessedit_char_whitelist=" + mode.whitelist());
        }
        cmd.add("tsv");
        Process process;
        try {
            process = new ProcessBuilder(cmd)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
        } catch (IOException e) {
            log.warn("tesseract could not start");
            return OcrPage.empty();
        }
        // Feed and drain on another thread so a hung process can be abandoned
        // after the deadline instead of blocking this one on a read.
        CompletableFuture<byte[]> output = CompletableFuture.supplyAsync(() -> {
            try (OutputStream in = process.getOutputStream(); InputStream out = process.getInputStream()) {
                in.write(png);
                in.close();
                ByteArrayOutputStream buf = new ByteArrayOutputStream();
                out.transferTo(buf);
                return buf.toByteArray();
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        });
        try {
            byte[] tsv = output.get(PROCESS_SECONDS, TimeUnit.SECONDS);
            if (!process.waitFor(5, TimeUnit.SECONDS) || process.exitValue() != 0) {
                return OcrPage.empty();
            }
            return parseTsv(new String(tsv, StandardCharsets.UTF_8));
        } catch (TimeoutException e) {
            log.warn("tesseract timed out and was killed");
            return OcrPage.empty();
        } catch (ExecutionException e) {
            log.warn("tesseract failed");
            return OcrPage.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return OcrPage.empty();
        } finally {
            process.destroyForcibly();
        }
    }

    /** Width and height of the image {@link #prepare} hands to Tesseract. */
    static int[] preparedSize(BufferedImage img) {
        // Never past MAX_EDGE on the long edge: a thin strip would otherwise
        // grow its width by the same factor as its height.
        double scale = Math.max(1.0, Math.min((double) MIN_HEIGHT / img.getHeight(),
                (double) ImageLoader.MAX_EDGE / img.getWidth()));
        return new int[] {Math.max(1, (int) Math.round(img.getWidth() * scale)),
                Math.max(1, (int) Math.round(img.getHeight() * scale))};
    }

    /**
     * Tesseract reports boxes in the upscaled picture; callers (the masker)
     * paint on the original, so the boxes are mapped back to its pixels.
     */
    static OcrPage toSourceCoordinates(OcrPage page, int preparedW, int preparedH, int srcW, int srcH) {
        if (preparedW == srcW && preparedH == srcH) {
            return page;
        }
        double sx = (double) srcW / preparedW;
        double sy = (double) srcH / preparedH;
        List<OcrWord> out = new ArrayList<>(page.words().size());
        for (OcrWord w : page.words()) {
            Rectangle b = w.box();
            int x1 = (int) Math.floor(b.x * sx);
            int y1 = (int) Math.floor(b.y * sy);
            int x2 = (int) Math.ceil((b.x + b.width) * sx);
            int y2 = (int) Math.ceil((b.y + b.height) * sy);
            out.add(new OcrWord(w.text(), w.conf(), new Rectangle(x1, y1, x2 - x1, y2 - y1), w.line()));
        }
        return new OcrPage(out);
    }

    /** Grayscale, and scaled up until it is tall enough for Tesseract to read small print. */
    static byte[] prepare(BufferedImage img) {
        int[] size = preparedSize(img);
        int w = size[0];
        int h = size[1];
        BufferedImage gray = new BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY);
        var g = gray.createGraphics();
        try {
            // The gray canvas starts black; a transparent PNG would otherwise become black text on black.
            g.setColor(java.awt.Color.WHITE);
            g.fillRect(0, 0, w, h);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(img, 0, 0, w, h, null);
        } finally {
            g.dispose();
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            ImageIO.write(gray, "png", out);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    /**
     * Word rows (level 5) of Tesseract's TSV. Columns: level, page, block,
     * paragraph, line, word, left, top, width, height, conf, text. Every word
     * is kept, however unsure: the masker must see a low-confidence number too,
     * and {@link OcrPage#lines()} leaves such words out of the parsers' text. A
     * line index is one per (block, paragraph, line) in the order first seen.
     */
    static OcrPage parseTsv(String tsv) {
        List<OcrWord> words = new ArrayList<>();
        Map<String, Integer> lineIndex = new LinkedHashMap<>();
        for (String row : tsv.split("\\R")) {
            String[] c = row.split("\t", -1);
            if (c.length < 12 || !"5".equals(c[0])) {
                continue;
            }
            try {
                int conf = (int) Math.round(Double.parseDouble(c[10]));
                String text = c[11].strip();
                if (text.isEmpty()) {
                    continue;
                }
                int line = lineIndex.computeIfAbsent(c[1] + "." + c[2] + "." + c[3] + "." + c[4],
                        k -> lineIndex.size());
                words.add(new OcrWord(text, conf, new Rectangle(Integer.parseInt(c[6]), Integer.parseInt(c[7]),
                        Integer.parseInt(c[8]), Integer.parseInt(c[9])), line));
            } catch (NumberFormatException e) {
                // a malformed row is skipped, not fatal
            }
        }
        return new OcrPage(words);
    }
}
