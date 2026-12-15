package com.evrental.payment;

import com.evrental.common.Money;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.LineBreakMeasurer;
import java.awt.font.TextAttribute;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.AttributedString;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.Locale;
import javax.imageio.ImageIO;

/** One fixed-size receipt page. The server and offline demo use the same PDF page description. */
public record ReceiptPdf(String filename, byte[] bytes) {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM uuuu", Locale.ENGLISH)
            .withZone(BillingClock.ZONE);

    static ReceiptPdf render(CollectionResponses.Payment p) {
        var image = new BufferedImage(1200, 1650, BufferedImage.TYPE_INT_RGB);
        var text = new StringBuilder();
        Graphics2D g = image.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, image.getWidth(), image.getHeight());
            g.setColor(Color.BLACK);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 58));
            g.drawString("Payment receipt", 80, 138);
            searchableLine(text, "Payment receipt", 138);
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 36));
            float y = line(g, text, p.receiptNo(), 225);
            y = line(g, text, "Payment date: " + DATE.format(p.at()), y);
            y = line(g, text, "Rider: " + p.riderName(), y);
            y = line(g, text, "Amount paid: " + Money.rupees(p.amount()), y);
            y = line(g, text, "Method: " + p.method().name().replace('_', ' '), y);
            if (p.reference() != null && !p.reference().isBlank()) line(g, text, "Reference: " + p.reference(), y);
        } finally {
            g.dispose();
        }
        try (var template = ReceiptPdf.class.getResourceAsStream("/receipts/page.pdf.txt")) {
            var jpeg = new ByteArrayOutputStream();
            ImageIO.write(image, "jpeg", jpeg);
            String page = new String(template.readAllBytes(), StandardCharsets.US_ASCII).replace("\r\n", "\n")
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

    private static void searchableLine(StringBuilder stream, String line, float y) {
        String hex = HexFormat.of().formatHex(line.getBytes(StandardCharsets.UTF_16BE));
        stream.append("/Span << /ActualText <FEFF").append(hex).append("> >> BDC BT /F1 12 Tf 3 Tr 27 ")
                .append(550 - Math.round(y / 3)).append(" Td (").append("x".repeat(line.length()))
                .append(") Tj ET EMC\n");
    }

    private static float line(Graphics2D g, StringBuilder stream, String text, float y) {
        searchableLine(stream, text, y);
        var content = new AttributedString(text.replaceAll("\\p{Cntrl}", " "));
        content.addAttribute(TextAttribute.FONT, g.getFont());
        var measure = new LineBreakMeasurer(content.getIterator(), g.getFontRenderContext());
        while (measure.getPosition() < text.length()) {
            var layout = measure.nextLayout(1040);
            layout.draw(g, 80, y);
            y += layout.getAscent() + layout.getDescent() + layout.getLeading();
        }
        return y + 34;
    }
}
