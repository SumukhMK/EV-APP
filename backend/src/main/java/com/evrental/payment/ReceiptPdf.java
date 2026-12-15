package com.evrental.payment;

import com.evrental.common.Money;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.font.LineBreakMeasurer;
import java.awt.font.TextAttribute;
import java.awt.font.TextLayout;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.AttributedString;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import javax.imageio.ImageIO;

/** Printable receipt. Layout and copy are shared with the offline web demo. */
public record ReceiptPdf(String filename, byte[] bytes) {
    private static final Properties DESIGN = loadDesign();
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM uuuu", Locale.ENGLISH)
            .withZone(BillingClock.ZONE);
    private static final FontRenderContext METRICS = new FontRenderContext(null, true, true);
    private static final Font[] SYSTEM_FONTS = GraphicsEnvironment.getLocalGraphicsEnvironment().getAllFonts();

    private record Row(String label, String value, List<TextLayout> lines, float height) {}

    static ReceiptPdf render(CollectionResponses.Payment p) {
        var rows = new ArrayList<Row>();
        rows.add(row("receipt", p.receiptNo()));
        rows.add(row("rider", p.riderName()));
        rows.add(row("date", DATE.format(p.at())));
        rows.add(row("method", DESIGN.getProperty("method." + p.method().name())));
        if (p.reference() != null && !p.reference().isBlank()) rows.add(row("reference", p.reference()));

        float panelHeight = 0;
        for (var row : rows) panelHeight += row.height();
        int pageHeight = (int) Math.ceil(Math.max(n("page.minHeight"), n("panel.y") + panelHeight
                + n("footer.panelGap") + n("footer.marginBottom")));
        int scale = (int) n("page.scale");
        int pageWidth = (int) n("page.width");
        var image = new BufferedImage(pageWidth * scale, pageHeight * scale, BufferedImage.TYPE_INT_RGB);
        var text = new StringBuilder();
        Graphics2D g = image.createGraphics();
        try {
            g.scale(scale, scale);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g.setColor(color("page.background"));
            g.fillRect(0, 0, pageWidth, pageHeight);
            float cardHeight = pageHeight - n("card.top") - n("card.marginBottom");
            rounded(g, n("card.x"), n("card.top") + 5, n("card.width"), cardHeight,
                    n("card.radius"), color("card.shadow"), false);
            rounded(g, n("card.x"), n("card.top"), n("card.width"), cardHeight,
                    n("card.radius"), color("card.background"), false);
            badge(g);
            centered(g, text, DESIGN.getProperty("eyebrow.text"), n("eyebrow.y"), n("eyebrow.size"), false, true, pageHeight);
            centered(g, text, DESIGN.getProperty("heading.text"), n("heading.y"), n("heading.size"), true, false, pageHeight);
            centered(g, text, Money.rupees(p.amount()), n("amount.y"), n("amount.size"), true, false, pageHeight);
            centered(g, text, DESIGN.getProperty("subtitle." + p.method().name()), n("subtitle.y"), n("subtitle.size"), false, true, pageHeight);

            rounded(g, n("panel.x"), n("panel.y"), n("panel.width"), panelHeight,
                    n("panel.radius"), color("panel.background"), false);
            g.setStroke(new BasicStroke(0.7f));
            rounded(g, n("panel.x"), n("panel.y"), n("panel.width"), panelHeight,
                    n("panel.radius"), color("panel.border"), true);
            float top = n("panel.y");
            float left = n("panel.x") + n("row.inset");
            float right = n("panel.x") + n("panel.width") - n("row.inset");
            for (int i = 0; i < rows.size(); i++) {
                var row = rows.get(i);
                float baseline = top + (row.height() - row.lines().size() * n("row.lineHeight")) / 2 + n("row.size");
                g.setFont(font(false, n("row.size")));
                g.setColor(color("text.muted"));
                g.drawString(row.label(), left, baseline);
                searchableLine(text, row.label() + ": " + row.value(), left, baseline, pageHeight);
                g.setColor(color("text.foreground"));
                for (var line : row.lines()) {
                    line.draw(g, right - line.getAdvance(), baseline);
                    baseline += n("row.lineHeight");
                }
                top += row.height();
                if (i < rows.size() - 1) {
                    g.setColor(color("panel.divider"));
                    g.setStroke(new BasicStroke(0.6f));
                    g.draw(new java.awt.geom.Line2D.Float(left, top, right, top));
                }
            }
            centered(g, text, DESIGN.getProperty("footer.text"), pageHeight - n("footer.marginBottom"),
                    n("footer.size"), false, true, pageHeight);
        } finally {
            g.dispose();
        }
        try (var template = ReceiptPdf.class.getResourceAsStream("/receipts/page.pdf.txt")) {
            var jpeg = new ByteArrayOutputStream();
            ImageIO.write(image, "jpeg", jpeg);
            String page = new String(template.readAllBytes(), StandardCharsets.US_ASCII).replace("\r\n", "\n")
                    .replace("@pageHeight@", Integer.toString(pageHeight))
                    .replace("@imageHeight@", Integer.toString(image.getHeight()))
                    .replace("@length@", Integer.toString(jpeg.size() * 2 + 1))
                    .replace("@text@", text)
                    .replace("@image@", HexFormat.of().formatHex(jpeg.toByteArray()));
            int contentStart = page.indexOf("q 400 ");
            page = page.replace("@contentLength@", Integer.toString(page.indexOf("\nendstream", contentStart) - contentStart));
            int xref = page.indexOf("\nxref\n") + 1;
            for (int id = 1; id <= 5; id++) {
                int offset = page.indexOf("\n" + id + " 0 obj\n") + 1;
                page = page.replace("@" + id + "@", String.format(Locale.ROOT, "%010d", offset));
            }
            return new ReceiptPdf(p.receiptNo() + ".pdf",
                    page.replace("@xref@", Integer.toString(xref)).getBytes(StandardCharsets.US_ASCII));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not generate the payment receipt", e);
        }
    }

    private static Row row(String key, String value) {
        String clean = value.replaceAll("\\p{Cntrl}", " ");
        var content = new AttributedString(clean.isEmpty() ? " " : clean);
        Font primary = font(true, n("row.size"));
        content.addAttribute(TextAttribute.FONT, primary);
        // Logical SansSerif has incomplete Indic fallback on some desktop JDKs.
        // Resolve missing glyphs from installed fonts (Noto in the runtime image).
        for (int offset = 0; offset < clean.length();) {
            int codePoint = clean.codePointAt(offset);
            int end = offset + Character.charCount(codePoint);
            if (!primary.canDisplay(codePoint)) {
                for (var candidate : SYSTEM_FONTS) {
                    if (candidate.canDisplay(codePoint)) {
                        content.addAttribute(TextAttribute.FONT, candidate.deriveFont(Font.BOLD, n("row.size")), offset, end);
                        break;
                    }
                }
            }
            offset = end;
        }
        var iterator = content.getIterator();
        var measure = new LineBreakMeasurer(iterator, METRICS);
        var lines = new ArrayList<TextLayout>();
        while (measure.getPosition() < iterator.getEndIndex()) lines.add(measure.nextLayout(n("row.valueWidth")));
        return new Row(DESIGN.getProperty("label." + key), clean, lines,
                Math.max(n("row.minHeight"), lines.size() * n("row.lineHeight") + n("row.padding")));
    }

    private static void badge(Graphics2D g) {
        var seal = new Path2D.Float();
        for (int i = 0; i <= 240; i++) {
            double angle = 2 * Math.PI * i / 240;
            double radius = n("badge.radius") + n("badge.wave") * Math.cos(8 * angle);
            double x = n("badge.x") + radius * Math.cos(angle);
            double y = n("badge.y") + radius * Math.sin(angle);
            if (i == 0) seal.moveTo(x, y); else seal.lineTo(x, y);
        }
        seal.closePath();
        g.setColor(color("badge.background"));
        g.fill(seal);
        var check = new Path2D.Float();
        float x = n("badge.x"), y = n("badge.y");
        check.moveTo(x - 10, y);
        check.lineTo(x - 3, y + 7);
        check.lineTo(x + 12, y - 8);
        g.setStroke(new BasicStroke(3.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(color("badge.foreground"));
        g.draw(check);
    }

    private static void centered(Graphics2D g, StringBuilder stream, String value, float y, float size,
                                 boolean bold, boolean muted, int pageHeight) {
        Font chosen = font(bold, size);
        float width = n("panel.width");
        while (chosen.getStringBounds(value, METRICS).getWidth() > width) chosen = chosen.deriveFont(chosen.getSize2D() - 0.5f);
        g.setFont(chosen);
        g.setColor(color(muted ? "text.muted" : "text.foreground"));
        float x = (n("page.width") - (float) chosen.getStringBounds(value, METRICS).getWidth()) / 2;
        g.drawString(value, x, y);
        searchableLine(stream, value, x, y, pageHeight);
    }

    private static void searchableLine(StringBuilder stream, String line, float x, float y, int pageHeight) {
        String hex = HexFormat.of().formatHex(line.getBytes(StandardCharsets.UTF_16BE));
        stream.append("/Span << /ActualText <FEFF").append(hex).append("> >> BDC BT /F1 12 Tf 3 Tr ")
                .append(Math.round(x)).append(' ').append(pageHeight - Math.round(y)).append(" Td (")
                .append("x".repeat(line.length())).append(") Tj ET EMC\n");
    }

    private static void rounded(Graphics2D g, float x, float y, float width, float height, float radius,
                                Color color, boolean outline) {
        g.setColor(color);
        var shape = new RoundRectangle2D.Float(x, y, width, height, radius * 2, radius * 2);
        if (outline) g.draw(shape); else g.fill(shape);
    }

    private static Font font(boolean bold, float size) {
        return new Font(Font.SANS_SERIF, bold ? Font.BOLD : Font.PLAIN, 1).deriveFont(size);
    }

    private static float n(String key) { return Float.parseFloat(DESIGN.getProperty(key)); }
    private static Color color(String key) { return Color.decode(DESIGN.getProperty(key)); }

    private static Properties loadDesign() {
        try (var input = ReceiptPdf.class.getResourceAsStream("/receipts/design.properties")) {
            var design = new Properties();
            design.load(input);
            return design;
        } catch (IOException e) {
            throw new UncheckedIOException("Could not load the payment receipt design", e);
        }
    }
}
