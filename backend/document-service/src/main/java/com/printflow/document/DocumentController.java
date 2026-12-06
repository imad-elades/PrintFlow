package com.printflow.document;

import com.fasterxml.jackson.databind.JsonNode;
import com.printflow.document.security.BearerRelayClient;
import com.printflow.document.web.error.BadRequestException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.function.Function;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * Exports. Every document is built from live data of the owning service, fetched with the CALLER's token:
 * what a user cannot read in the app, they cannot export either. Totals are recomputed from lines and compared with the stored total.
 */
@RestController
@RequestMapping("/api/documents")
public class DocumentController {
    static final String SALES = "hasAnyAuthority('ROLE_ADMIN','ROLE_MANAGER','ROLE_SALES')";
    static final String PROD = "hasAnyAuthority('ROLE_ADMIN','ROLE_MANAGER','ROLE_PRODUCTION_MANAGER','ROLE_OPERATOR','ROLE_QUALITY')";
    static final String STOCK = "hasAnyAuthority('ROLE_ADMIN','ROLE_MANAGER','ROLE_WAREHOUSE','ROLE_PRODUCTION_MANAGER')";
    static final String ANY = "hasAnyAuthority('ROLE_ADMIN','ROLE_MANAGER','ROLE_SALES','ROLE_PRODUCTION_MANAGER','ROLE_OPERATOR','ROLE_WAREHOUSE','ROLE_QUALITY','ROLE_MAINTENANCE')";

    private final BearerRelayClient http; private final String company, orderUrl, prodUrl, invUrl, qualUrl, commUrl;
    public DocumentController(BearerRelayClient http, @Value("${printflow.company-name}") String company,
                              @Value("${printflow.services.order}") String o, @Value("${printflow.services.production}") String p, @Value("${printflow.services.inventory}") String i,
                              @Value("${printflow.services.quality}") String q, @Value("${printflow.services.communication}") String c) {
        this.http = http; this.company = company; this.orderUrl = o; this.prodUrl = p; this.invUrl = i; this.qualUrl = q; this.commUrl = c;
    }

    // ---------- helpers
    private static ResponseEntity<byte[]> pdf(byte[] b, String name) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + name + ".pdf\"").body(b);
    }
    private static ResponseEntity<byte[]> csv(String body, String name) {
        byte[] bom = new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF}; byte[] txt = body.getBytes(StandardCharsets.UTF_8); byte[] all = new byte[bom.length + txt.length];
        System.arraycopy(bom, 0, all, 0, 3); System.arraycopy(txt, 0, all, 3, txt.length);
        return ResponseEntity.ok().contentType(new MediaType("text", "csv", StandardCharsets.UTF_8)).header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + name + ".csv\"").body(all);
    }
    static String s(JsonNode n, String f) { JsonNode v = n.path(f); return v.isMissingNode() || v.isNull() ? "" : v.asText(); }
    static BigDecimal d(JsonNode n, String f) { JsonNode v = n.path(f); return v.isMissingNode() || v.isNull() ? BigDecimal.ZERO : new BigDecimal(v.asText()); }
    static String date(String iso) { if (iso == null || iso.isBlank()) return "-"; try { return iso.length() > 10 ? LocalDate.ofInstant(Instant.parse(iso), ZoneId.systemDefault()).toString() : iso; } catch (RuntimeException e) { return iso; } }
    static String q(String v) { String x = v == null ? "" : v; if (x.matches("^[=+\\-@].*")) x = "'" + x; return "\"" + x.replace("\"", "\"\"") + "\""; }
    static String shortId(String id) { return id == null || id.length() < 8 ? id : id.substring(0, 8); }

    private List<JsonNode> pages(String base, String path) {
        List<JsonNode> out = new ArrayList<>();
        for (int p = 0; p < 20; p++) {
            JsonNode pg = http.get(base, path + (path.contains("?") ? "&" : "?") + "size=200&page=" + p, JsonNode.class);
            if (pg == null) break; pg.path("content").forEach(out::add);
            if (pg.path("last").asBoolean(true)) break;
        }
        return out;
    }

    /** Sum of qty*unitPrice from the lines. */
    static BigDecimal linesTotal(JsonNode lines) {
        BigDecimal t = BigDecimal.ZERO; for (JsonNode l : lines) t = t.add(d(l, "unitPrice").multiply(BigDecimal.valueOf(l.path("quantity").asLong()))); return t;
    }
    private static List<String[]> lineRows(JsonNode lines) {
        List<String[]> rows = new ArrayList<>(); int i = 1;
        for (JsonNode l : lines) { BigDecimal tot = d(l, "unitPrice").multiply(BigDecimal.valueOf(l.path("quantity").asLong()));
            rows.add(new String[]{String.valueOf(i++), s(l, "description") + (s(l, "customizationNotes").isBlank() ? "" : "\n" + s(l, "customizationNotes")), s(l, "quantity"), PdfKit.money(d(l, "unitPrice"), ""), PdfKit.money(tot, "")}); }
        return rows;
    }

    // ---------- quotes / orders
    @GetMapping("/quotes/{id}.pdf") @PreAuthorize(SALES)
    public ResponseEntity<byte[]> quote(@PathVariable UUID id) {
        JsonNode r = http.get(orderUrl, "/api/quotes/" + id, JsonNode.class); JsonNode qd = r.path("quote"), lines = r.path("lines");
        String cur = s(qd, "currency").isBlank() ? "MAD" : s(qd, "currency"); String ref = "DEV-" + shortId(s(qd, "id")).toUpperCase();
        BigDecimal ht = linesTotal(lines);
        PdfKit k = new PdfKit(company, "DEVIS", ref, false).facts("Référence", ref, "Statut", s(qd, "status"), "Client (id)", shortId(s(qd, "customerId")), "Valide jusqu'au", date(s(qd, "validUntil")), "Émis le", date(s(qd, "createdAt")), "Devise", cur)
            .section("Détail").table(new String[]{"#", "Désignation", "Qté", "PU", "Total"}, "LLRRR", new float[]{1, 8, 2, 3, 3}, lineRows(lines))
            .totals(new String[][]{{"Total", PdfKit.money(ht, cur)}});
        if (ht.compareTo(d(qd, "totalAmount")) != 0) k.text("Attention : le total enregistré (" + PdfKit.money(d(qd, "totalAmount"), cur) + ") diffère de la somme des lignes.");
        if (!s(qd, "notes").isBlank()) k.section("Notes").text(s(qd, "notes"));
        k.signatures("Bon pour accord (client)", company);
        return pdf(k.finish(), "devis-" + ref);
    }

    /** Bon de commande (order slip) */
    @GetMapping("/orders/{id}/order-slip.pdf") @PreAuthorize(SALES)
    public ResponseEntity<byte[]> orderSlip(@PathVariable UUID id) {
        JsonNode r = http.get(orderUrl, "/api/orders/" + id, JsonNode.class); JsonNode o = r.path("order"), items = r.path("items");
        String ref = s(o, "orderNumber"); BigDecimal ht = linesTotal(items);
        PdfKit k = new PdfKit(company, "BON DE COMMANDE", ref, false).facts("N° commande", ref, "Statut", s(o, "status"), "Client (id)", shortId(s(o, "customerId")), "Date requise", date(s(o, "requiredDate")), "Créée le", date(s(o, "createdAt")), "OF lié", r.path("productionLinked").asBoolean() ? "oui" : "non")
            .section("Articles").table(new String[]{"#", "Désignation", "Qté", "PU", "Total"}, "LLRRR", new float[]{1, 8, 2, 3, 3}, lineRows(items))
            .totals(new String[][]{{"Total", PdfKit.money(ht, "MAD")}});
        if (ht.compareTo(d(o, "totalAmount")) != 0) k.text("Attention : le total enregistré (" + PdfKit.money(d(o, "totalAmount"), "MAD") + ") diffère de la somme des lignes.");
        if (!s(o, "notes").isBlank()) k.section("Notes").text(s(o, "notes"));
        k.signatures("Établi par", "Validé par");
        return pdf(k.finish(), "bon-commande-" + ref);
    }

    @GetMapping("/orders/{id}/delivery-note.pdf") @PreAuthorize(SALES)
    public ResponseEntity<byte[]> deliveryNote(@PathVariable UUID id) {
        JsonNode r = http.get(orderUrl, "/api/orders/" + id, JsonNode.class); JsonNode o = r.path("order"), items = r.path("items");
        List<String[]> rows = new ArrayList<>(); int i = 1; for (JsonNode l : items) rows.add(new String[]{String.valueOf(i++), s(l, "description"), s(l, "quantity"), ""});
        PdfKit k = new PdfKit(company, "BON DE LIVRAISON", s(o, "orderNumber"), false).facts("Commande", s(o, "orderNumber"), "Client (id)", shortId(s(o, "customerId")), "Livraison prévue", date(s(o, "requiredDate")), "Statut", s(o, "status"))
            .section("Colis").table(new String[]{"#", "Désignation", "Qté commandée", "Qté reçue"}, "LLRR", new float[]{1, 8, 3, 3}, rows).signatures("Livreur", "Réception client (nom, date, signature)");
        return pdf(k.finish(), "bon-livraison-" + s(o, "orderNumber"));
    }

    @GetMapping("/orders.csv") @PreAuthorize(SALES)
    public ResponseEntity<byte[]> ordersCsv() {
        StringBuilder b = new StringBuilder("orderNumber;status;customerId;totalAmount;requiredDate;productionOrderId;createdAt\n");
        for (JsonNode o : pages(orderUrl, "/api/orders")) b.append(String.join(";", q(s(o, "orderNumber")), s(o, "status"), s(o, "customerId"), d(o, "totalAmount").toPlainString(), s(o, "requiredDate"), s(o, "productionOrderId"), s(o, "createdAt"))).append('\n');
        return csv(b.toString(), "commandes");
    }

    @GetMapping("/quotes.csv") @PreAuthorize(SALES)
    public ResponseEntity<byte[]> quotesCsv() {
        StringBuilder b = new StringBuilder("id;status;customerId;totalAmount;currency;validUntil;createdAt\n");
        for (JsonNode o : pages(orderUrl, "/api/quotes")) b.append(String.join(";", s(o, "id"), s(o, "status"), s(o, "customerId"), d(o, "totalAmount").toPlainString(), s(o, "currency"), s(o, "validUntil"), s(o, "createdAt"))).append('\n');
        return csv(b.toString(), "devis");
    }

    // ---------- production
    @GetMapping("/production-orders/{id}.pdf") @PreAuthorize(PROD)
    public ResponseEntity<byte[]> productionOrder(@PathVariable UUID id) {
        JsonNode r = http.get(prodUrl, "/api/production-orders/" + id, JsonNode.class); JsonNode o = r.path("order");
        List<String[]> ops = new ArrayList<>(); for (JsonNode p : r.path("operations")) ops.add(new String[]{s(p, "sequence"), s(p, "name"), s(p, "status"), s(p, "assignedTo"), s(p, "plannedQuantity"), s(p, "completedQuantity"), s(p, "goodQuantity"), s(p, "rejectedQuantity")});
        List<String[]> req = new ArrayList<>();
        for (JsonNode m : r.path("requirements")) {
            String name = shortId(s(m, "materialId"));
            req.add(new String[]{name, d(m, "quantity").stripTrailingZeros().toPlainString(), s(m, "reservationId").isBlank() ? "non réservé" : "réservé"});
        }
        PdfKit k = new PdfKit(company, "ORDRE DE FABRICATION", s(o, "reference"), false).facts("OF", s(o, "reference"), "Commande", s(o, "orderNumber"), "Statut", s(o, "status"), "Échéance", date(s(o, "dueDate")), "Qté planifiée", s(o, "plannedQuantity"), "Qté produite", s(o, "producedQuantity") + " (bonnes " + s(o, "goodQuantity") + ", rebut " + s(o, "rejectedQuantity") + ")")
            .section("Opérations").table(new String[]{"Seq", "Opération", "Statut", "Assigné", "Plan", "Fait", "Bon", "Rebut"}, "LLLLRRRR", new float[]{1, 4, 2, 3, 1.5f, 1.5f, 1.5f, 1.5f}, ops)
            .section("Matières requises").table(new String[]{"Matière (id)", "Quantité", "Réservation"}, "LRL", new float[]{4, 2, 3}, req);
        if (!s(o, "notes").isBlank()) k.section("Notes").text(s(o, "notes"));
        k.signatures("Chef de production", "Opérateur", "Contrôle qualité");
        return pdf(k.finish(), "of-" + s(o, "reference"));
    }

    @GetMapping("/production-orders.csv") @PreAuthorize(PROD)
    public ResponseEntity<byte[]> productionCsv() {
        StringBuilder b = new StringBuilder("reference;orderNumber;status;plannedQuantity;producedQuantity;goodQuantity;rejectedQuantity;dueDate;startedAt;completedAt\n");
        for (JsonNode o : pages(prodUrl, "/api/production-orders")) b.append(String.join(";", q(s(o, "reference")), q(s(o, "orderNumber")), s(o, "status"), s(o, "plannedQuantity"), s(o, "producedQuantity"), s(o, "goodQuantity"), s(o, "rejectedQuantity"), s(o, "dueDate"), s(o, "startedAt"), s(o, "completedAt"))).append('\n');
        return csv(b.toString(), "ordres-fabrication");
    }

    // ---------- planning
    @GetMapping("/planning.pdf") @PreAuthorize(ANY)
    public ResponseEntity<byte[]> planning(@RequestParam(required = false) String from, @RequestParam(required = false) String to) {
        LocalDate f = parseDate(from, LocalDate.now()), t = parseDate(to, f.plusDays(14));
        if (t.isBefore(f)) throw new BadRequestException("to must not be before from");
        long a = f.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(), z = t.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() - 1;
        JsonNode ev = http.get(commUrl, "/api/comm/planning?from=" + a + "&to=" + z, JsonNode.class);
        List<String[]> rows = new ArrayList<>(); DateTimeFormatterHolder h = new DateTimeFormatterHolder();
        for (JsonNode e : ev) { List<String> att = new ArrayList<>(); e.path("attendees").forEach(x -> att.add(x.asText()));
            rows.add(new String[]{h.fmt(e.path("startAt").asLong()), h.fmt(e.path("endAt").asLong()), s(e, "kind"), s(e, "title"), s(e, "location"), String.join(", ", att)}); }
        PdfKit k = new PdfKit(company, "PLANNING", f + " au " + t, true).facts("Période", f + " - " + t, "Événements", String.valueOf(rows.size()))
            .table(new String[]{"Début", "Fin", "Type", "Titre", "Lieu", "Participants"}, "LLLLLL", new float[]{2.2f, 2.2f, 2, 5, 2, 4}, rows);
        return pdf(k.finish(), "planning-" + f + "_" + t);
    }
    static LocalDate parseDate(String v, LocalDate def) { if (v == null || v.isBlank()) return def; try { return LocalDate.parse(v); } catch (RuntimeException e) { throw new BadRequestException("Dates must be YYYY-MM-DD"); } }
    static final class DateTimeFormatterHolder { final java.time.format.DateTimeFormatter f = java.time.format.DateTimeFormatter.ofPattern("dd/MM HH:mm"); String fmt(long ms) { return f.format(LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneId.systemDefault())); } }

    // ---------- stock / quality
    @GetMapping("/stock.pdf") @PreAuthorize(STOCK)
    public ResponseEntity<byte[]> stockPdf() {
        List<String[]> rows = new ArrayList<>(); int low = 0;
        for (JsonNode m : pages(invUrl, "/api/stocks")) { boolean isLow = m.path("low").asBoolean(); if (isLow) low++;
            rows.add(new String[]{s(m, "sku"), s(m, "name"), s(m, "unit"), d(m, "onHand").stripTrailingZeros().toPlainString(), d(m, "reserved").stripTrailingZeros().toPlainString(), d(m, "available").stripTrailingZeros().toPlainString(), d(m, "minThreshold").stripTrailingZeros().toPlainString(), isLow ? "BAS" : "ok"}); }
        PdfKit k = new PdfKit(company, "ÉTAT DES STOCKS", LocalDate.now().toString(), false).facts("Références", String.valueOf(rows.size()), "Sous le seuil", String.valueOf(low))
            .table(new String[]{"SKU", "Matière", "Unité", "En stock", "Réservé", "Dispo", "Seuil", "État"}, "LLLRRRRL", new float[]{2.5f, 5, 1.5f, 2, 2, 2, 2, 1.5f}, rows);
        return pdf(k.finish(), "stock-" + LocalDate.now());
    }

    @GetMapping("/stock.csv") @PreAuthorize(STOCK)
    public ResponseEntity<byte[]> stockCsv() {
        StringBuilder b = new StringBuilder("sku;name;unit;onHand;reserved;available;minThreshold;low\n");
        for (JsonNode m : pages(invUrl, "/api/stocks")) b.append(String.join(";", q(s(m, "sku")), q(s(m, "name")), s(m, "unit"), d(m, "onHand").toPlainString(), d(m, "reserved").toPlainString(), d(m, "available").toPlainString(), d(m, "minThreshold").toPlainString(), s(m, "low"))).append('\n');
        return csv(b.toString(), "stock");
    }

    @GetMapping("/quality.pdf") @PreAuthorize(PROD)
    public ResponseEntity<byte[]> quality() {
        List<String[]> rows = new ArrayList<>(); long insp = 0, def = 0;
        for (JsonNode n : pages(qualUrl, "/api/quality-inspections")) { insp += n.path("inspectedQuantity").asLong(); def += n.path("defectQuantity").asLong();
            rows.add(new String[]{date(s(n, "inspectedAt")), s(n, "inspector"), shortId(s(n, "productionOrderId")), s(n, "inspectedQuantity"), s(n, "defectQuantity"), s(n, "result"), s(n, "comments")}); }
        String rate = insp == 0 ? "0.00 %" : BigDecimal.valueOf(def * 100.0 / insp).setScale(2, java.math.RoundingMode.HALF_UP) + " %";
        PdfKit k = new PdfKit(company, "RAPPORT QUALITÉ", LocalDate.now().toString(), true).facts("Contrôles", String.valueOf(rows.size()), "Taux de défaut", rate + " (" + def + " / " + insp + ")")
            .table(new String[]{"Date", "Inspecteur", "OF (id)", "Contrôlé", "Défauts", "Résultat", "Commentaire"}, "LLLRRLL", new float[]{2, 3, 2, 2, 2, 2, 6}, rows);
        return pdf(k.finish(), "qualite-" + LocalDate.now());
    }
}
