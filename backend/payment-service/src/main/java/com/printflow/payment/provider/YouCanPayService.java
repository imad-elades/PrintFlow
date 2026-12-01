package com.printflow.payment.provider;

import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * YouCan Pay adapter (Moroccan gateway, public REST API - docs.youcan.shop/youcan-pay).
 * Flow verified against the official docs: server-side tokenize (form POST with the private key), browser form via yp.js,
 * then a webhook signed with X-YOUCANPAY-SIGNATURE = HMAC-SHA256 hex of the raw body keyed with the private key.
 * Inactive until YOUCANPAY_PRIVATE_KEY / YOUCANPAY_PUBLIC_KEY are set. Sandbox base URL when YOUCANPAY_SANDBOX=true.
 */
@Service
public class YouCanPayService {
    private final String priKey, pubKey, baseUrl;
    private final boolean sandbox;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    public YouCanPayService(@Value("${printflow.payment.youcanpay-private-key:}") String priKey,
            @Value("${printflow.payment.youcanpay-public-key:}") String pubKey,
            @Value("${printflow.payment.youcanpay-sandbox:true}") boolean sandbox) {
        this.priKey = priKey; this.pubKey = pubKey; this.sandbox = sandbox;
        this.baseUrl = sandbox ? "https://youcanpay.com/sandbox/api" : "https://youcanpay.com/api";
    }

    public boolean configured() { return priKey != null && !priKey.isBlank() && pubKey != null && !pubKey.isBlank(); }
    public String publicKey() { return pubKey; }
    public boolean sandbox() { return sandbox; }

    /** Server-side tokenize: creates a transaction + payment token for the browser form. Amount goes in minor units (centimes). */
    public Map<String, String> tokenize(String paymentId, BigDecimal amount, String currency, String successUrl, String errorUrl) throws Exception {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("pri_key", priKey);
        form.put("order_id", paymentId);
        form.put("amount", amount.movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).toPlainString());
        form.put("currency", currency);
        form.put("success_url", successUrl);
        form.put("error_url", errorUrl);
        String body = form.entrySet().stream().map(e -> URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8) + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8)).collect(Collectors.joining("&"));
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/tokenize")).timeout(Duration.ofSeconds(15))
                .header("Accept", "application/json").header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        HttpResponse<String> res;
        try { res = http.send(req, HttpResponse.BodyHandlers.ofString()); }
        catch (java.io.IOException | InterruptedException e) { throw new com.printflow.payment.web.error.Errors.RemoteServiceException("YouCan Pay injoignable : " + e.getMessage(), e); }
        if (res.statusCode() >= 300) throw new com.printflow.payment.web.error.Errors.RemoteServiceException("YouCan Pay tokenize a échoué : HTTP " + res.statusCode() + " (clés sandbox valides ? endpoint " + baseUrl + ")", null);
        Map<?, ?> json = new com.fasterxml.jackson.databind.ObjectMapper().readValue(res.body(), Map.class);
        Object tx = json.get("transaction_id");
        Object tok = json.get("token") instanceof Map<?, ?> t ? t.get("id") : json.get("token");
        if (tx == null || tok == null) throw new com.printflow.payment.web.error.Errors.RemoteServiceException("YouCan Pay tokenize : réponse inattendue", null);
        return Map.of("transactionId", String.valueOf(tx), "token", String.valueOf(tok));
    }

    /** Constant-time check of X-YOUCANPAY-SIGNATURE against the raw body (HMAC-SHA256 hex keyed with the private key). */
    public boolean validSignature(byte[] rawBody, String signature) throws Exception {
        if (signature == null || signature.isBlank()) return false;
        Mac m = Mac.getInstance("HmacSHA256");
        m.init(new SecretKeySpec(priKey.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String expected = java.util.HexFormat.of().formatHex(m.doFinal(rawBody));
        return java.security.MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), signature.trim().getBytes(StandardCharsets.UTF_8));
    }
}
