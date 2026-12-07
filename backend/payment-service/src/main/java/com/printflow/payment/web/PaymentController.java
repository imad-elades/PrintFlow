package com.printflow.payment.web;

import com.printflow.payment.domain.*;
import com.printflow.payment.domain.Payment.Status;
import com.printflow.payment.security.BearerRelayClient;
import com.printflow.payment.security.CurrentUser;
import static com.printflow.payment.web.error.Errors.*;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

/**
 * Payments in TEST mode: a built-in simulator that behaves like a card gateway (intent, pay, webhook, refund) without moving money.
 * Card numbers are never stored: only brand and last 4 digits. In test mode only the well-known test numbers are accepted, so a real card is refused.
 * Real providers (YouCan Pay, PayPal, CMI) are adapters activated by their keys; COD and bank transfer are validated by staff.
 */
@RestController @RequestMapping("/api/payments")
public class PaymentController {
    static final String STAFF = "hasAnyAuthority('ROLE_ADMIN','ROLE_MANAGER','ROLE_SALES')";
    static final String PAYER = "hasAnyAuthority('ROLE_ADMIN','ROLE_SALES','ROLE_CUSTOMER')";
    public record IntentRequest(@NotNull UUID orderId, String method) {}
    public record PayRequest(@NotBlank String cardNumber, @Min(1) @Max(12) int expMonth, @Min(2024) int expYear, @NotBlank String cvc, String email) {}
    public record WebhookEvent(@NotNull UUID paymentId, @NotBlank String event, String reason) {}
    @ResponseStatus(HttpStatus.UNAUTHORIZED) static class ForbiddenSignature extends RuntimeException { ForbiddenSignature() { super("bad signature"); } }

    private final PaymentRepository repo;
    private final BearerRelayClient relay;
    private final MailService mail;
    private final com.printflow.payment.provider.YouCanPayService youcanpay;
    private final com.printflow.payment.provider.PayPalService paypal;
    private final com.printflow.payment.provider.CmiService cmi;
    private final String mode, secret, currency, orderUrl, customerUrl, transferRib, publicBaseUrl;
    private final List<String> methods;

    public PaymentController(PaymentRepository repo, BearerRelayClient relay, MailService mail,
            com.printflow.payment.provider.YouCanPayService youcanpay,
            com.printflow.payment.provider.PayPalService paypal,
            com.printflow.payment.provider.CmiService cmi,
            @Value("${printflow.payment.mode}") String mode, @Value("${printflow.payment.webhook-secret}") String secret,
            @Value("${printflow.payment.currency}") String currency, @Value("${printflow.services.order-url}") String orderUrl,
            @Value("${printflow.services.customer-url}") String customerUrl, @Value("${printflow.payment.methods}") String methods,
            @Value("${printflow.payment.transfer-rib}") String transferRib, @Value("${printflow.payment.public-base-url}") String publicBaseUrl) {
        this.repo = repo; this.relay = relay; this.mail = mail; this.youcanpay = youcanpay; this.paypal = paypal; this.cmi = cmi; this.mode = mode; this.secret = secret; this.currency = currency; this.orderUrl = orderUrl; this.customerUrl = customerUrl;
        List<String> ms = new ArrayList<>(Arrays.stream(methods.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList());
        if (youcanpay.configured() && !ms.contains("YOUCANPAY")) ms.add("YOUCANPAY");   // a provider with keys activates itself
        if (paypal.configured() && !ms.contains("PAYPAL")) ms.add("PAYPAL");
        if (cmi.configured() && !ms.contains("CMI")) ms.add("CMI");
        this.methods = List.copyOf(ms);
        this.transferRib = transferRib; this.publicBaseUrl = publicBaseUrl;
    }

    private static final Map<String, String> METHOD_LABELS = Map.of(
            "TEST_CARD", "Carte bancaire (test)", "CMI", "Carte bancaire (CMI)", "YOUCANPAY", "YouCan Pay",
            "PAYPAL", "PayPal", "COD", "Paiement à la livraison", "BANK_TRANSFER", "Virement bancaire");
    private static final Map<String, String> METHOD_HINTS = Map.of(
            "TEST_CARD", "Mode test : aucun argent réel n'est débité.",
            "PAYPAL", "Redirection vers PayPal ; le montant est converti (PayPal ne prend pas le MAD).",
            "YOUCANPAY", "Paiement par carte via YouCan Pay.",
            "CMI", "Paiement par carte marocaine via la page sécurisée CMI (3-D Secure).",
            "COD", "Payez en espèces à la réception de votre commande.",
            "BANK_TRANSFER", "Payez par virement ; votre commande est confirmée dès réception du virement.");

    private static boolean has(String role) { return SecurityContextHolder.getContext().getAuthentication().getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_" + role)); }
    private static boolean staff() { return has("ADMIN") || has("SALES") || has("MANAGER"); }

    @GetMapping("/config") @PreAuthorize("isAuthenticated()")
    public Map<String, Object> config() {
        List<Map<String, String>> ms = new ArrayList<>();
        for (String m : methods) {
            Map<String, String> e = new LinkedHashMap<>();
            e.put("code", m); e.put("label", METHOD_LABELS.getOrDefault(m, m)); e.put("hint", METHOD_HINTS.getOrDefault(m, ""));
            boolean available = switch (m) {
                case "YOUCANPAY" -> youcanpay.configured();
                case "PAYPAL" -> paypal.configured();
                case "CMI" -> cmi.configured();   // hosted-page adapter; real card testing needs the merchant's CMI credentials
                default -> true;
            };
            e.put("available", String.valueOf(available));
            if (!available) e.put("hint", "Bientôt disponible.");
            if ("BANK_TRANSFER".equals(m)) e.put("rib", transferRib == null || transferRib.isBlank() ? "RIB à configurer (TRANSFER_RIB)" : transferRib);
            ms.add(e);
        }
        return Map.of("mode", mode, "currency", currency, "provider", "test".equals(mode) ? "simulator" : mode, "methods", ms,
                "testCards", List.of(Map.of("number", "4242 4242 4242 4242", "result", "paiement accepté"), Map.of("number", "4000 0000 0000 0002", "result", "carte refusée"), Map.of("number", "4000 0000 0000 9995", "result", "fonds insuffisants")),
                "currencyNote", "MAD");
    }

    /** Creates (or reuses) a payment intent for an order. The amount always comes from the order, never from the client. */
    @PostMapping("/intents") @PreAuthorize(PAYER) @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> intent(@RequestBody @jakarta.validation.Valid IntentRequest r) {
        List<Payment> prev = repo.findByOrderIdOrderByCreatedAtDesc(r.orderId());
        if (!staff() && !prev.isEmpty() && prev.stream().noneMatch(PaymentController::isMine)) {
            throw new NotFoundException("Commande introuvable");
        }
        Map<String, Object> o = relay.get(orderUrl, "/api/orders/" + r.orderId());
        if (o == null) throw new NotFoundException("Commande introuvable");
        if (o.get("order") instanceof Map<?, ?> wrapped) o = (Map<String, Object>) wrapped;   // detail endpoint wraps: {order: {...}, items: [...]}
        String status = String.valueOf(o.get("status"));
        if ("CANCELLED".equals(status)) throw new ConflictException("Order is cancelled");
        String method = r.method() == null || r.method().isBlank() ? methods.get(0) : r.method().trim().toUpperCase();
        if (!methods.contains(method)) throw new BadRequestException("Méthode de paiement non activée : " + method);
        if ("YOUCANPAY".equals(method) && youcanpay.configured()) { /* adapter active: session created on demand below */ }
        else if ("PAYPAL".equals(method) && paypal.configured()) { /* adapter active: PayPal order created on demand below */ }
        else if ("CMI".equals(method) && cmi.configured()) { /* adapter active: hosted-page form created on demand below */ }
        else if (Set.of("CMI", "YOUCANPAY", "PAYPAL").contains(method))
            throw new BadRequestException(METHOD_LABELS.get(method) + " : adaptateur inactif tant que les clés ne sont pas renseignées dans .env.");
        if (prev.stream().anyMatch(p -> p.status == Status.SUCCEEDED)) throw new ConflictException("Order already paid");
        Optional<Payment> open = prev.stream().filter(p -> p.status == Status.REQUIRES_PAYMENT && p.method.equals(method)).findFirst();
        if (open.isPresent()) return view(open.get());
        Payment p = new Payment();
        UUID custId = UUID.fromString(String.valueOf(o.get("customerId")));
        p.id = UUID.randomUUID(); p.orderId = r.orderId(); p.orderNumber = String.valueOf(o.get("orderNumber")); p.customerId = custId;
        p.amount = new BigDecimal(String.valueOf(o.get("totalAmount"))); p.currency = currency; p.status = Status.REQUIRES_PAYMENT;
        p.method = method;
        p.provider = switch (method) { case "COD" -> "cod"; case "BANK_TRANSFER" -> "transfer"; case "YOUCANPAY" -> "youcanpay"; case "PAYPAL" -> "paypal"; case "CMI" -> "cmi"; default -> "test".equals(mode) ? "simulator" : mode; };
        p.providerRef = "pi_" + method.toLowerCase() + "_" + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
        p.createdBy = CurrentUser.username(); p.receiptEmail = CurrentUser.email(); p.createdAt = p.updatedAt = Instant.now();
        return view(repo.save(p));
    }

    /** Pays by card through the test-mode simulator. Only well-known test numbers are accepted; a real card is refused. */
    @PostMapping("/{id}/pay") @PreAuthorize(PAYER)
    public Map<String, Object> pay(@PathVariable UUID id, @RequestBody @jakarta.validation.Valid PayRequest r) {
        Payment p = own(id);
        if (!"TEST_CARD".equals(p.method)) throw new ConflictException("Ce paiement n'est pas un paiement par carte (méthode : " + p.method + ")");
        if (p.status != Status.REQUIRES_PAYMENT) throw new ConflictException("Ce paiement n'est plus en attente");
        String num = r.cardNumber().replaceAll("[^0-9]", "");
        if (num.length() != 16 || !luhn(num)) throw new BadRequestException("Numéro de carte invalide");
        if (r.email() != null && !r.email().isBlank()) { p.receiptEmail = r.email(); }
        switch (num) {
            case "4242424242424242" -> { p.cardBrand = "Visa"; p.cardLast4 = "4242"; apply(p, "payment.succeeded", null); }
            case "4000000000000002" -> { p.cardBrand = "Visa"; p.cardLast4 = "0002"; apply(p, "payment.failed", "Carte refusée par la banque (test)"); }
            case "4000000000009995" -> { p.cardBrand = "Visa"; p.cardLast4 = "9995"; apply(p, "payment.failed", "Fonds insuffisants (test)"); }
            default -> throw new BadRequestException("Mode test : seules les cartes de test sont acceptées, aucune carte réelle n'est débitée. Utilisez 4242 4242 4242 4242.");
        }
        return view(p);
    }

    /** Retry after a failure: back to REQUIRES_PAYMENT so the customer can pay again (any method). */
    @PostMapping("/{id}/retry") @PreAuthorize(PAYER)
    public Map<String, Object> retry(@PathVariable UUID id) {
        Payment p = own(id);
        if (p.status != Status.FAILED) throw new ConflictException("Seul un paiement échoué peut être retenté");
        p.status = Status.REQUIRES_PAYMENT; p.failureReason = null; p.updatedAt = Instant.now();
        return view(repo.save(p));
    }

    /** Simulator webhook (test mode): HMAC-SHA256 hex of the raw body with the webhook secret in X-PF-Signature. */
    @PostMapping("/webhook")
    public Map<String, Object> webhook(@RequestBody byte[] raw, @RequestHeader(value = "X-PF-Signature", required = false) String sig) throws Exception {
        if (sig == null || !MessageDigest.isEqual(hmac(raw).getBytes(StandardCharsets.UTF_8), sig.trim().getBytes(StandardCharsets.UTF_8))) throw new ForbiddenSignature();
        WebhookEvent e = new com.fasterxml.jackson.databind.ObjectMapper().readValue(raw, WebhookEvent.class);
        Payment p = repo.findById(e.paymentId()).orElseThrow(() -> new NotFoundException("Payment not found"));
        apply(p, e.event(), e.reason());
        return view(p);
    }

    private String hmac(byte[] raw) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] d = mac.doFinal(raw);
        StringBuilder hex = new StringBuilder(d.length * 2);
        for (byte b : d) hex.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
        return hex.toString();
    }

    /** Idempotent state change: terminal states are never overwritten by a replayed event. */
    private void apply(Payment p, String event, String reason) {
        if (p.status == Status.SUCCEEDED || p.status == Status.REFUNDED) return;
        if ("payment.succeeded".equals(event)) { p.status = Status.SUCCEEDED; p.failureReason = null; }
        else if ("payment.failed".equals(event)) { p.status = Status.FAILED; p.failureReason = reason == null ? "Paiement refusé" : reason; }
        else throw new BadRequestException("Unknown event " + event);
        p.updatedAt = Instant.now(); repo.save(p);
        if (p.status == Status.SUCCEEDED) {
            String how = switch (p.method == null ? "TEST_CARD" : p.method) {
                case "COD" -> "en espèces à la livraison";
                case "BANK_TRANSFER" -> "par virement bancaire";
                case "PAYPAL" -> "par PayPal";
                case "CMI" -> "par carte bancaire (CMI)";
                case "YOUCANPAY" -> "par YouCan Pay";
                default -> "par carte " + p.cardBrand + " se terminant par " + p.cardLast4;
            };
            mail.send(p.receiptEmail, "Reçu de paiement " + p.orderNumber,
                "Bonjour,\n\nNous avons bien reçu votre paiement de " + p.amount + " " + p.currency + " pour la commande " + p.orderNumber + " (" + how + ").\n\nMerci,\nPrintFlow\n(Mode test : aucun montant réel n'a été débité.)");
        }
    }

    /**
     * YouCan Pay browser session: creates (once) the payment token for the yp.js form. The token and transaction id are kept
     * in providerRef ("ycp:<transactionId>|<token>") so a reload reuses the same session instead of creating a new transaction.
     * Requires YOUCANPAY_PRIVATE_KEY/PUBLIC_KEY; never exposes the private key.
     */
    @GetMapping("/{id}/youcanpay-session") @PreAuthorize(PAYER)
    public Map<String, Object> youcanpaySession(@PathVariable UUID id) throws Exception {
        Payment p = own(id);
        if (!"YOUCANPAY".equals(p.method)) throw new ConflictException("Pas un paiement YouCan Pay");
        if (p.status != Status.REQUIRES_PAYMENT) throw new ConflictException("Ce paiement n'est plus en attente");
        if (!youcanpay.configured()) throw new BadRequestException("YouCan Pay non configuré : renseignez YOUCANPAY_PRIVATE_KEY et YOUCANPAY_PUBLIC_KEY dans .env");
        String token = null;
        if (p.providerRef != null && p.providerRef.startsWith("ycp:") && p.providerRef.contains("|")) token = p.providerRef.substring(p.providerRef.indexOf('|') + 1);
        if (token == null) {
            Map<String, String> s = youcanpay.tokenize(p.id.toString(), p.amount, p.currency, publicBaseUrl + "/my-orders?paid=1", publicBaseUrl + "/my-orders?paid=0");
            p.providerRef = "ycp:" + s.get("transactionId") + "|" + s.get("token"); p.updatedAt = Instant.now(); repo.save(p);
            token = s.get("token");
        }
        return Map.of("token", token, "publicKey", youcanpay.publicKey(), "sandbox", youcanpay.sandbox(), "orderId", p.id.toString(), "amount", p.amount, "currency", p.currency);
    }

    /** YouCan Pay webhook: X-YOUCANPAY-SIGNATURE = HMAC-SHA256 hex of the raw body keyed with the private key (verified against official docs). */
    @PostMapping("/webhook/youcanpay")
    public Map<String, Object> youcanpayWebhook(@RequestBody byte[] raw, @RequestHeader(value = "X-YOUCANPAY-SIGNATURE", required = false) String sig) throws Exception {
        if (!youcanpay.configured()) throw new BadRequestException("YouCan Pay non configuré");
        if (!youcanpay.validSignature(raw, sig)) throw new ForbiddenSignature();
        com.fasterxml.jackson.databind.JsonNode root = new com.fasterxml.jackson.databind.ObjectMapper().readTree(raw);
        String event = root.path("event_name").asText("");
        com.fasterxml.jackson.databind.JsonNode tx = root.path("payload").path("transaction");
        UUID paymentId = UUID.fromString(tx.path("order_id").asText());
        Payment p = repo.findById(paymentId).orElseThrow(() -> new NotFoundException("Payment not found"));
        if ("transaction.paid".equals(event) && tx.path("status").asInt() == 1) apply(p, "payment.succeeded", null);
        else if ("transaction.failed".equals(event)) apply(p, "payment.failed", "Paiement refusé par YouCan Pay");
        return view(p);
    }

    /**
     * PayPal: creates the CAPTURE order for this payment and returns the buyer approval URL. The PayPal order id and the
     * converted charge amount are kept in providerRef ("pp:<orderId>|<amount> <currency>"). PayPal does not support MAD:
     * the charge runs in PAYPAL_CURRENCY at the merchant-set PAYPAL_MAD_RATE; the MAD amount on the payment stays the truth.
     */
    @PostMapping("/{id}/paypal-order") @PreAuthorize(PAYER)
    public Map<String, Object> paypalOrder(@PathVariable UUID id) throws Exception {
        Payment p = own(id);
        if (!"PAYPAL".equals(p.method)) throw new ConflictException("Pas un paiement PayPal");
        if (p.status != Status.REQUIRES_PAYMENT) throw new ConflictException("Ce paiement n'est plus en attente");
        if (!paypal.configured()) throw new BadRequestException("PayPal non configuré : renseignez PAYPAL_CLIENT_ID et PAYPAL_CLIENT_SECRET dans .env");
        var created = paypal.createOrder(p.id.toString(), p.amount, publicBaseUrl + "/my-orders?paypal=return&payment=" + p.id, publicBaseUrl + "/my-orders?paypal=cancel");
        p.providerRef = "pp:" + created.orderId() + "|" + created.chargeAmount() + " " + created.chargeCurrency();
        p.updatedAt = Instant.now(); repo.save(p);
        return Map.of("approveUrl", created.approveUrl(), "orderId", created.orderId(), "chargeAmount", created.chargeAmount(), "chargeCurrency", created.chargeCurrency());
    }

    /** PayPal: captures the approved order when the buyer returns. Idempotent; the capture response is the authoritative confirmation. */
    @PostMapping("/{id}/paypal-capture") @PreAuthorize(PAYER)
    public Map<String, Object> paypalCapture(@PathVariable UUID id) throws Exception {
        Payment p = own(id);
        if (!"PAYPAL".equals(p.method)) throw new ConflictException("Pas un paiement PayPal");
        if (p.status == Status.SUCCEEDED) return view(p);   // already captured: a return-page reload is not an error
        if (p.status != Status.REQUIRES_PAYMENT) throw new ConflictException("Ce paiement n'est plus en attente");
        if (!paypal.configured()) throw new BadRequestException("PayPal non configuré : renseignez PAYPAL_CLIENT_ID et PAYPAL_CLIENT_SECRET dans .env");
        if (p.providerRef == null || !p.providerRef.startsWith("pp:")) throw new ConflictException("Aucune commande PayPal créée pour ce paiement");
        String orderId = p.providerRef.substring(3, p.providerRef.contains("|") ? p.providerRef.indexOf('|') : p.providerRef.length());
        var result = paypal.captureOrder(orderId);
        if (result.completed()) apply(p, "payment.succeeded", null);
        else apply(p, "payment.failed", "PayPal : commande non complétée (" + result.detail() + ")");
        return view(p);
    }

    /**
     * CMI: builds the hidden form fields (with HASH) for the browser POST to the hosted 3-D Secure page.
     * CMI has no public developer portal (merchant contract required); the contract implemented here is the documented
     * est3Dgate one. The nonce is kept in providerRef ("cmi:<rnd>") for traceability.
     */
    @PostMapping("/{id}/cmi-session") @PreAuthorize(PAYER)
    public Map<String, Object> cmiSession(@PathVariable UUID id) throws Exception {
        Payment p = own(id);
        if (!"CMI".equals(p.method)) throw new ConflictException("Pas un paiement CMI");
        if (p.status != Status.REQUIRES_PAYMENT) throw new ConflictException("Ce paiement n'est plus en attente");
        if (!cmi.configured()) throw new BadRequestException("CMI non configuré : renseignez CMI_CLIENT_ID et CMI_STORE_KEY dans .env (contrat marchand CMI requis)");
        Map<String, String> fields = cmi.buildForm(p.id.toString(), p.amount, p.receiptEmail,
                publicBaseUrl + "/my-orders?paid=1", publicBaseUrl + "/my-orders?paid=0", publicBaseUrl + "/api/payments/callback/cmi");
        p.providerRef = "cmi:" + fields.get("rnd"); p.updatedAt = Instant.now(); repo.save(p);
        return Map.of("gatewayUrl", cmi.gatewayUrl(), "fields", fields);
    }

    /**
     * CMI server-to-server callback (auto-response). The HASH of the form params is verified with the store key;
     * approval is ProcReturnCode == "00"; the amount is reconciled with the payment. CMI requires the exact plaintext
     * "ACTION=POSTAUTH" answer or it voids the charge. Anonymous by design (permitAll): the HASH is the authentication.
     */
    @PostMapping(value = "/callback/cmi", consumes = "application/x-www-form-urlencoded", produces = "text/plain")
    public org.springframework.http.ResponseEntity<String> cmiCallback(@RequestParam Map<String, String> form) throws Exception {
        if (!cmi.configured()) return org.springframework.http.ResponseEntity.status(503).body("FAILURE");
        if (!cmi.validSignature(form)) throw new ForbiddenSignature();
        UUID paymentId = UUID.fromString(form.getOrDefault("oid", "00000000-0000-0000-0000-000000000000"));
        Payment p = repo.findById(paymentId).orElseThrow(() -> new NotFoundException("Payment not found"));
        BigDecimal cbAmount = new BigDecimal(form.getOrDefault("amount", "-1"));
        if (cbAmount.compareTo(p.amount.setScale(2, java.math.RoundingMode.HALF_UP)) != 0)
            throw new ConflictException("Montant du callback différent du paiement");   // never trust the submitted amount
        if (cmi.approved(form)) {
            if (form.get("transId") != null) { p.providerRef = p.providerRef + "|tx:" + form.get("transId"); }
            apply(p, "payment.succeeded", null);
            return org.springframework.http.ResponseEntity.ok("ACTION=POSTAUTH");       // exact string CMI requires
        }
        apply(p, "payment.failed", "CMI : " + form.getOrDefault("ErrMsg", "paiement refusé") + " (code " + form.getOrDefault("ProcReturnCode", "?") + ")");
        return org.springframework.http.ResponseEntity.ok("APPROVED=FAIL");
    }

    /** COD: a staff member confirms the cash was collected on delivery. */
    @PostMapping("/{id}/collect") @PreAuthorize(STAFF)
    public Map<String, Object> collect(@PathVariable UUID id) {
        Payment p = repo.findById(id).orElseThrow(() -> new NotFoundException("Payment not found"));
        if (!"COD".equals(p.method)) throw new ConflictException("Pas un paiement à la livraison");
        if (p.status != Status.REQUIRES_PAYMENT) throw new ConflictException("Ce paiement n'est plus en attente");
        apply(p, "payment.succeeded", null);
        return view(p);
    }

    /** Bank transfer: a staff member validates that the transfer arrived (manual check against the bank statement). */
    @PostMapping("/{id}/validate-transfer") @PreAuthorize(STAFF)
    public Map<String, Object> validateTransfer(@PathVariable UUID id) {
        Payment p = repo.findById(id).orElseThrow(() -> new NotFoundException("Payment not found"));
        if (!"BANK_TRANSFER".equals(p.method)) throw new ConflictException("Pas un paiement par virement");
        if (p.status != Status.REQUIRES_PAYMENT) throw new ConflictException("Ce paiement n'est plus en attente");
        apply(p, "payment.succeeded", null);
        return view(p);
    }

    /** Bank transfer not received / wrong amount: the customer is asked to redo it (payment back to failed, retriable). */
    @PostMapping("/{id}/reject-transfer") @PreAuthorize(STAFF)
    public Map<String, Object> rejectTransfer(@PathVariable UUID id, @RequestBody(required = false) Map<String, String> body) {
        Payment p = repo.findById(id).orElseThrow(() -> new NotFoundException("Payment not found"));
        if (!"BANK_TRANSFER".equals(p.method)) throw new ConflictException("Pas un paiement par virement");
        if (p.status != Status.REQUIRES_PAYMENT) throw new ConflictException("Ce paiement n'est plus en attente");
        apply(p, "payment.failed", body != null && body.get("reason") != null && !body.get("reason").isBlank() ? body.get("reason") : "Virement non reçu");
        return view(p);
    }

    /** Refund a succeeded payment (staff). */
    @PostMapping("/{id}/refund") @PreAuthorize(STAFF)
    public Map<String, Object> refund(@PathVariable UUID id) {
        Payment p = repo.findById(id).orElseThrow(() -> new NotFoundException("Payment not found"));
        if (p.status != Status.SUCCEEDED) throw new ConflictException("Seul un paiement réussi peut être remboursé");
        p.status = Status.REFUNDED; p.updatedAt = Instant.now();
        return view(repo.save(p));
    }

    /** The signed-in customer's own payments (resolved through their orders). */
    @GetMapping("/mine") @PreAuthorize("isAuthenticated()")
    public List<Map<String, Object>> mine() {
        Map<String, Object> orders = relay.get(orderUrl, "/api/orders/mine?size=500");
        List<Map<String, Object>> out = new ArrayList<>();
        if (orders != null && orders.get("content") instanceof List<?> content) {
            for (Object o : content) if (o instanceof Map<?, ?> om && om.get("id") != null) {
                UUID oid = UUID.fromString(String.valueOf(om.get("id")));
                repo.findByOrderIdOrderByCreatedAtDesc(oid).forEach(p -> {
                    Map<String, Object> v = new LinkedHashMap<>(view(p));
                    v.put("orderId", p.orderId);
                    out.add(v);
                });
            }
        }
        out.sort((a, b) -> 0);   // already grouped by order, newest first per order
        return out;
    }

    /** Staff: payments, newest first. Bounded: {@code limit} defaults to 200, maximum 500 (was an unbounded findAll). */
    @GetMapping @PreAuthorize(STAFF)
    public List<Map<String, Object>> all(@RequestParam(defaultValue = "200") int limit) {
        int n = Math.max(1, Math.min(limit, 500));
        return repo.findAll(org.springframework.data.domain.PageRequest.of(0, n, org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.DESC, "createdAt")))
            .stream().map(PaymentController::view).toList();
    }

    /** SMTP self-test (admin only): sends a real mail through the configured SMTP. */
    @PostMapping("/test-email") @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public Map<String, Object> testEmail(@RequestBody Map<String, String> body) {
        MailService.SendResult r = mail.sendDetailed(body.get("to"), "Test SMTP PrintFlow", "Bonjour,\n\nCeci est un test SMTP depuis PrintFlow.\n\nPrintFlow");
        return r.sent() ? Map.of("sent", true) : Map.of("sent", false, "error", r.error() == null ? "SMTP send failed" : r.error());
    }

    private static boolean isMine(Payment p) {
        return CurrentUser.username().equals(p.createdBy)
                || (CurrentUser.email() != null && CurrentUser.email().equals(p.receiptEmail));
    }

    private Payment own(UUID id) {
        Payment p = repo.findById(id).orElseThrow(() -> new NotFoundException("Payment not found"));
        if (!staff() && !isMine(p))
            throw new NotFoundException("Payment not found");   // do not leak existence
        return p;
    }

    private static boolean luhn(String num) {
        int sum = 0;
        for (int i = 0; i < num.length(); i++) {
            int d = num.charAt(num.length() - 1 - i) - '0';
            if (i % 2 == 1) { d *= 2; if (d > 9) d -= 9; }
            sum += d;
        }
        return sum % 10 == 0;
    }

    private static Map<String, Object> view(Payment p) {
        return Map.ofEntries(Map.entry("id", p.id), Map.entry("status", p.status), Map.entry("amount", p.amount), Map.entry("currency", p.currency),
            Map.entry("method", p.method == null ? "TEST_CARD" : p.method), Map.entry("failureReason", p.failureReason == null ? "" : p.failureReason),
            Map.entry("cardLast4", p.cardLast4 == null ? "" : p.cardLast4), Map.entry("cardBrand", p.cardBrand == null ? "" : p.cardBrand),
            Map.entry("orderNumber", p.orderNumber == null ? "" : p.orderNumber), Map.entry("receiptEmail", p.receiptEmail == null ? "" : p.receiptEmail),
            Map.entry("customerId", p.customerId == null ? "" : p.customerId.toString()), Map.entry("createdAt", p.createdAt == null ? "" : p.createdAt.toString()));
    }
}
