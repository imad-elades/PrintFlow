package com.printflow.document;

import com.lowagie.text.*;
import com.lowagie.text.Font;
import com.lowagie.text.pdf.*;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Small OpenPDF helper so every document has the same look: header band, key/value block, table, totals, footer. */
public final class PdfKit {
    static final Color BRAND = new Color(0x1f, 0x4e, 0x79), HEAD_BG = new Color(0xe8, 0xee, 0xf5), GREY = new Color(0x66, 0x66, 0x66);
    static final Font H1 = new Font(Font.HELVETICA, 20, Font.BOLD, BRAND), H2 = new Font(Font.HELVETICA, 11, Font.BOLD, BRAND), TXT = new Font(Font.HELVETICA, 9.5f), BOLD = new Font(Font.HELVETICA, 9.5f, Font.BOLD), SMALL = new Font(Font.HELVETICA, 8, Font.NORMAL, GREY);

    private final Document doc = new Document(PageSize.A4, 40, 40, 40, 50);
    private final ByteArrayOutputStream out = new ByteArrayOutputStream();

    public PdfKit(String company, String title, String reference, boolean landscape) {
        if (landscape) doc.setPageSize(PageSize.A4.rotate());
        try {
            PdfWriter w = PdfWriter.getInstance(doc, out);
            w.setPageEvent(new PdfPageEventHelper() {
                @Override public void onEndPage(PdfWriter wr, Document d) {
                    ColumnText.showTextAligned(wr.getDirectContent(), Element.ALIGN_LEFT, new Phrase(company + "  |  " + title + " " + reference, SMALL), d.left(), 28, 0);
                    ColumnText.showTextAligned(wr.getDirectContent(), Element.ALIGN_RIGHT, new Phrase("Page " + wr.getPageNumber() + "  -  " + DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").format(LocalDateTime.now()), SMALL), d.right(), 28, 0);
                }
            });
            doc.open();
            PdfPTable band = new PdfPTable(new float[]{3, 2}); band.setWidthPercentage(100);
            PdfPCell l = new PdfPCell(new Phrase(title, H1)); l.setBorder(Rectangle.BOTTOM); l.setBorderColor(BRAND); l.setBorderWidth(2); l.setPaddingBottom(8);
            PdfPCell r = new PdfPCell(new Phrase(company + "\n" + reference, BOLD)); r.setBorder(Rectangle.BOTTOM); r.setBorderColor(BRAND); r.setBorderWidth(2); r.setHorizontalAlignment(Element.ALIGN_RIGHT); r.setPaddingBottom(8);
            band.addCell(l); band.addCell(r); doc.add(band); doc.add(Chunk.NEWLINE);
        } catch (DocumentException e) { throw new IllegalStateException(e); }
    }

    public PdfKit section(String t) { try { Paragraph p = new Paragraph(t, H2); p.setSpacingBefore(10); p.setSpacingAfter(4); doc.add(p); } catch (DocumentException e) { throw new IllegalStateException(e); } return this; }
    public PdfKit text(String t) { try { doc.add(new Paragraph(t, TXT)); } catch (DocumentException e) { throw new IllegalStateException(e); } return this; }

    public PdfKit facts(String... kv) {
        PdfPTable t = new PdfPTable(new float[]{1, 2, 1, 2}); t.setWidthPercentage(100);
        for (int i = 0; i < kv.length; i += 2) { t.addCell(cell(kv[i], SMALL, false, Element.ALIGN_LEFT)); t.addCell(cell(kv[i + 1] == null ? "-" : kv[i + 1], BOLD, false, Element.ALIGN_LEFT)); }
        if ((kv.length / 2) % 2 == 1) { t.addCell(cell("", SMALL, false, 0)); t.addCell(cell("", SMALL, false, 0)); }
        try { doc.add(t); } catch (DocumentException e) { throw new IllegalStateException(e); } return this;
    }

    /** align: 'L' or 'R' per column; widths relative. */
    public PdfKit table(String[] heads, String align, float[] widths, List<String[]> rows) {
        PdfPTable t = new PdfPTable(widths); t.setWidthPercentage(100); t.setHeaderRows(1);
        for (int i = 0; i < heads.length; i++) { PdfPCell c = cell(heads[i], BOLD, true, align.charAt(i) == 'R' ? Element.ALIGN_RIGHT : Element.ALIGN_LEFT); c.setBackgroundColor(HEAD_BG); t.addCell(c); }
        if (rows.isEmpty()) { PdfPCell c = cell("Aucune ligne", SMALL, true, Element.ALIGN_LEFT); c.setColspan(heads.length); t.addCell(c); }
        for (String[] r : rows) for (int i = 0; i < heads.length; i++) t.addCell(cell(i < r.length ? r[i] : "", TXT, true, align.charAt(i) == 'R' ? Element.ALIGN_RIGHT : Element.ALIGN_LEFT));
        try { doc.add(t); } catch (DocumentException e) { throw new IllegalStateException(e); } return this;
    }

    public PdfKit totals(String[][] rows) {
        PdfPTable t = new PdfPTable(new float[]{3, 1}); t.setWidthPercentage(40); t.setHorizontalAlignment(Element.ALIGN_RIGHT); t.setSpacingBefore(8);
        for (String[] r : rows) { t.addCell(cell(r[0], BOLD, true, Element.ALIGN_LEFT)); t.addCell(cell(r[1], BOLD, true, Element.ALIGN_RIGHT)); }
        try { doc.add(t); } catch (DocumentException e) { throw new IllegalStateException(e); } return this;
    }

    public PdfKit signatures(String... who) {
        PdfPTable t = new PdfPTable(who.length); t.setWidthPercentage(100); t.setSpacingBefore(30);
        for (String w : who) { PdfPCell c = cell(w + "\n\n\n", SMALL, false, Element.ALIGN_LEFT); c.setBorder(Rectangle.TOP); c.setBorderColor(GREY); t.addCell(c); }
        try { doc.add(t); } catch (DocumentException e) { throw new IllegalStateException(e); } return this;
    }

    static PdfPCell cell(String s, Font f, boolean border, int align) {
        PdfPCell c = new PdfPCell(new Phrase(s, f)); c.setHorizontalAlignment(align); c.setPadding(4);
        if (!border) c.setBorder(Rectangle.NO_BORDER); else { c.setBorderColor(new Color(0xcc, 0xcc, 0xcc)); c.setBorderWidth(0.5f); }
        return c;
    }

    public byte[] finish() { doc.close(); return out.toByteArray(); }

    public static String money(BigDecimal v, String cur) { return (v == null ? BigDecimal.ZERO : v).setScale(2, java.math.RoundingMode.HALF_UP).toPlainString() + " " + (cur == null ? "MAD" : cur); }
}
