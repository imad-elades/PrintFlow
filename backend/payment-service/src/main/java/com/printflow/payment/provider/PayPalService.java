package com.printflow.payment.provider;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * PayPal adapter (Orders v2, official REST API - developer.paypal.com/docs/api/orders/v2).
 * Flow verified against the official docs: client-credentials OAuth token (POST /v1/oauth2/token), create order
 * (POST /v2/checkout/orders, intent=CAPTURE) -> buyer approves on the "approve"/"payer-action" link -> capture
 * (POST /v2/checkout/orders/{id}/capture) -> status COMPLETED. The capture call is the authoritative confirmation.
 * Inactive until PAYPAL_CLIENT_ID / PAYPAL_CLIENT_SECRET are set. Sandbox base URL by default (api-m.sandbox.paypal.com).
 * PayPal does not support MAD: the order is charged in PAYPAL_CURRENCY (default EUR), converted from MAD with
 * PAYPAL_MAD_RATE (merchant-set rate, see .env.example). The MAD amount stays the business truth on the payment.
 */
@Service
public class PayPalService {
    private final String clientId, clientSecret, baseUrl, currency;
    private final BigDecimal madRate;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final com.fasterxml.jackson.databind.ObjectMapper om = new com.fasterxml.jackson.databind.ObjectMapper();
    private String token; private Instant tokenExpiry = Instant.EPOCH;

    public PayPalService(@Value("${printflow.payment.paypal-client-id:}") String clientId,
            @Value("${printflow.payment.paypal-client-secret:}") String clientSecret,
            @Value("${printflow.payment.paypal-base-url:https://api-m.sandbox.paypal.com}") String baseUrl,
            @Value("${printflow.payment.paypal-currency:EUR}") String currency,
            @Value("${printflow.payment.paypal-mad-rate:0.0930}") BigDecimal madRate) {
        this.clientId = clientId; this.clientSecret = clientSecret; this.baseUrl = baseUrl;
        this.currency = currency; this.madRate = madRate;
    }

    public boolean configured() { return clientId != null && !clientId.isBlank() && clientSecret != null && !clientSecret.isBlank(); }
    public String chargeCurrency() { return currency; }

    /** MAD amount converted to the charge currency at the merchant-set rate, 2 decimals (PayPal does not support MAD). */
    public BigDecimal convert(BigDecimal amountMad) { return amountMad.multiply(madRate).setScale(2, RoundingMode.HALF_UP); }

    /** OAuth client-credentials token, cached until 60 s before expiry (POST /v1/oauth2/token, Basic client_id:secret). */
    private synchronized String accessToken() throws Exception {
        if (token != null && Instant.now().isBefore(tokenExpiry)) return token;
        String basic = Base64.getEncoder().encodeToString((clientId + ":" + clientSecret).getBytes(StandardCharsets.UTF_8));
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/v1/oauth2/token")).timeout(Duration.ofSeconds(15))
                .header("Authorization", "Basic " + basic).header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString("grant_type=client_credentials")).build();
        HttpResponse<String> res = send(req, "PayPal auth");
        Map<?, ?> json = om.readValue(res.body(), Map.class);
        token = String.valueOf(json.get("access_token"));
        long ttl = json.get("expires_in") instanceof Number n ? n.longValue() : 300;
        tokenExpiry = Instant.now().plusSeconds(Math.max(30, ttl - 60));
        return token;
    }

    public record CreatedOrder(String orderId, String approveUrl, String chargeAmount, String chargeCurrency) {}

    /** Creates a CAPTURE order and returns the buyer approval URL (links rel "approve" or "payer-action"). */
    public CreatedOrder createOrder(String paymentId, BigDecimal amountMad, String returnUrl, String cancelUrl) throws Exception {
        BigDecimal charge = convert(amountMad);
        Map<String, Object> payload = Map.of(
                "intent", "CAPTURE",
                "purchase_units", List.of(Map.of(
                        "reference_id", paymentId,
                        "amount", Map.of("currency_code", currency, "value", charge.toPlainString()))),
                "application_context", Map.of(
                        "brand_name", "PrintFlow",
                        "user_action", "PAY_NOW",
                        "return_url", returnUrl,
                        "cancel_url", cancelUrl));
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/v2/checkout/orders")).timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bearer " + accessToken()).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(om.writeValueAsString(payload))).build();
        Map<?, ?> json = om.readValue(send(req, "PayPal create order").body(), Map.class);
        String approve = null;
        if (json.get("links") instanceof List<?> links)
            for (Object l : links)
                if (l instanceof Map<?, ?> m && ("approve".equals(m.get("rel")) || "payer-action".equals(m.get("rel")))) approve = String.valueOf(m.get("href"));
        if (json.get("id") == null || approve == null)
            throw new com.printflow.payment.web.error.Errors.RemoteServiceException("PayPal create order : réponse inattendue (pas de lien d'approbation)", null);
        return new CreatedOrder(String.valueOf(json.get("id")), approve, charge.toPlainString(), currency);
    }

    public record CaptureResult(boolean completed, String captureId, String detail) {}

    /** Captures an approved order. Idempotent: an already-captured order (422) is re-read and COMPLETED is accepted. */
    public CaptureResult captureOrder(String orderId) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/v2/checkout/orders/" + orderId + "/capture")).timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bearer " + accessToken()).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{}")).build();
        HttpResponse<String> res;
        try { res = http.send(req, HttpResponse.BodyHandlers.ofString()); }
        catch (java.io.IOException | InterruptedException e) { throw new com.printflow.payment.web.error.Errors.RemoteServiceException("PayPal injoignable : " + e.getMessage(), e); }
        if (res.statusCode() == 422) {   // ORDER_ALREADY_CAPTURED on a retry: read the order back
            Map<?, ?> order = getOrder(orderId);
            if ("COMPLETED".equals(order.get("status"))) return new CaptureResult(true, extractCaptureId(order), "déjà capturé");
            throw new com.printflow.payment.web.error.Errors.RemoteServiceException("PayPal capture refusé : " + res.body(), null);
        }
        if (res.statusCode() >= 300) throw new com.printflow.payment.web.error.Errors.RemoteServiceException("PayPal capture a échoué : HTTP " + res.statusCode() + " (identifiants sandbox valides ?)", null);
        Map<?, ?> json = om.readValue(res.body(), Map.class);
        boolean completed = "COMPLETED".equals(json.get("status"));
        return new CaptureResult(completed, extractCaptureId(json), String.valueOf(json.get("status")));
    }

    private Map<?, ?> getOrder(String orderId) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/v2/checkout/orders/" + orderId)).timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bearer " + accessToken()).GET().build();
        return om.readValue(send(req, "PayPal get order").body(), Map.class);
    }

    @SuppressWarnings("unchecked")
    private static String extractCaptureId(Map<?, ?> order) {
        try {
            var units = (List<Map<String, Object>>) order.get("purchase_units");
            var payments = (Map<String, Object>) units.get(0).get("payments");
            var captures = (List<Map<String, Object>>) payments.get("captures");
            return String.valueOf(captures.get(0).get("id"));
        } catch (Exception e) { return null; }
    }

    private HttpResponse<String> send(HttpRequest req, String what) throws Exception {
        HttpResponse<String> res;
        try { res = http.send(req, HttpResponse.BodyHandlers.ofString()); }
        catch (java.io.IOException | InterruptedException e) { throw new com.printflow.payment.web.error.Errors.RemoteServiceException(what + " : PayPal injoignable (" + e.getMessage() + ")", e); }
        if (res.statusCode() >= 300) throw new com.printflow.payment.web.error.Errors.RemoteServiceException(what + " a échoué : HTTP " + res.statusCode() + " (identifiants PayPal valides ? endpoint " + baseUrl + ")", null);
        return res;
    }
}
