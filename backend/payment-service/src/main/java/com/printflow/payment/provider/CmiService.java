package com.printflow.payment.provider;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * CMI adapter (Centre Monétique Interbancaire, Moroccan card gateway, hosted page at payment.cmi.co.ma).
 * CMI has no public developer portal: access and the official documentation require a merchant contract. This
 * implementation follows the documented, production-tested contract of the est3Dgate (NestPay) integration:
 *  - the browser auto-submits a form POST to the hosted page with a HASH field;
 *  - HASH = base64(HMAC-SHA512(storeKey, values of all params except HASH/encoding, keys sorted case-insensitively,
 *    values escaped for '\' and '|', joined with '|'))  (hashAlgorithm=ver3);
 *  - after payment, CMI's server POSTs the result to CallbackURL; the merchant MUST answer the exact plaintext
 *    "ACTION=POSTAUTH" or CMI voids the charge; approval is ProcReturnCode == "00";
 *  - fulfill only on the verified server-to-server callback, never on the browser return (okUrl/failUrl).
 * Inactive until CMI_CLIENT_ID / CMI_STORE_KEY are set. Real card testing needs the merchant's CMI credentials.
 */
@Service
public class CmiService {
    private final String clientId, storeKey, gatewayUrl;
    private final SecureRandom rnd = new SecureRandom();

    public CmiService(@Value("${printflow.payment.cmi-client-id:}") String clientId,
            @Value("${printflow.payment.cmi-store-key:}") String storeKey,
            @Value("${printflow.payment.cmi-gateway-url:https://payment.cmi.co.ma/fim/est3Dgate}") String gatewayUrl) {
        this.clientId = clientId; this.storeKey = storeKey; this.gatewayUrl = gatewayUrl;
    }

    public boolean configured() { return clientId != null && !clientId.isBlank() && storeKey != null && !storeKey.isBlank(); }
    public String gatewayUrl() { return gatewayUrl; }

    /** CMI hash (ver3): sorted values (case-insensitive keys, '|' and '\' escaped, '|' joined), HMAC-SHA512 with the store key, base64. */
    public String hash(Map<String, String> params) throws Exception {
        TreeMap<String, String> sorted = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        params.forEach((k, v) -> { if (!"hash".equalsIgnoreCase(k) && !"encoding".equalsIgnoreCase(k)) sorted.put(k, v == null ? "" : v.trim()); });
        StringBuilder sb = new StringBuilder();
        for (String v : sorted.values()) sb.append(v.replace("\\", "\\\\").replace("|", "\\|")).append('|');
        sb.setLength(sb.length() - 1);
        Mac mac = Mac.getInstance("HmacSHA512");
        mac.init(new SecretKeySpec(storeKey.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
        return Base64.getEncoder().encodeToString(mac.doFinal(sb.toString().getBytes(StandardCharsets.UTF_8)));
    }

    public boolean validSignature(Map<String, String> params) throws Exception {
        String received = params.get("HASH");
        if (received == null || received.isBlank()) return false;
        String expected = hash(params);
        return java.security.MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), received.trim().getBytes(StandardCharsets.UTF_8));
    }

    /** Hidden form fields for the browser POST to the hosted page. Amount in MAD (currency 504), 2 decimals. */
    public Map<String, String> buildForm(String paymentId, BigDecimal amountMad, String email, String okUrl, String failUrl, String callbackUrl) throws Exception {
        String nonce = new BigDecimal("1" + "0".repeat(19)).multiply(new BigDecimal(rnd.nextDouble())).toBigInteger().toString();
        Map<String, String> f = new LinkedHashMap<>();
        f.put("clientid", clientId);
        f.put("storetype", "3D_PAY_HOSTING");
        f.put("trantype", "Auth");
        f.put("amount", amountMad.setScale(2, RoundingMode.HALF_UP).toPlainString());
        f.put("currency", "504");   // ISO 4217 numeric for MAD
        f.put("oid", paymentId);
        f.put("okUrl", okUrl);
        f.put("failUrl", failUrl);
        f.put("CallbackURL", callbackUrl);
        f.put("shopurl", okUrl);
        f.put("lang", "fr");
        f.put("email", email == null ? "" : email);
        f.put("BillToName", "Client PrintFlow");
        f.put("rnd", nonce);
        f.put("hashAlgorithm", "ver3");
        f.put("encoding", "UTF-8");
        f.put("HASH", hash(f));
        return f;
    }

    public boolean approved(Map<String, String> callback) { return "00".equals(callback.get("ProcReturnCode")); }
}
