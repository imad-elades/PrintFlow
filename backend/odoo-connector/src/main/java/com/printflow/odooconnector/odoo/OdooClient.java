package com.printflow.odooconnector.odoo;

import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.List;
import java.util.Map;

/**
 * Odoo external API over JSON-RPC (POST /jsonrpc) — the official, version-stable way to talk to Odoo.
 * Never writes into Odoo's database directly. Same protocol as infrastructure/odoo/verify.py.
 * <ul>
 *   <li>{@code common.authenticate(db, login, password, {})} returns the user id, or {@code false} on bad credentials;</li>
 *   <li>{@code object.execute_kw(db, uid, password, model, method, args, kwargs)} does everything else.</li>
 * </ul>
 * The external API is stateless (the password travels with each call), so the uid is fetched once and reused.
 */
@Component
public class OdooClient {

    private final OdooProperties props;
    private final RestClient http;
    private volatile Integer uid;

    public OdooClient(OdooProperties props, RestClient.Builder builder) {
        this.props = props;
        this.http = builder.baseUrl(props.url()).build();
    }

    /** Logs in the technical user and remembers its id. */
    public int authenticate() {
        Object result = call("common", "authenticate", List.of(props.db(), props.login(), props.password(), Map.of()));
        if (!(result instanceof Number id)) {   // Odoo answers false (not an error) on bad credentials
            throw new OdooException("Odoo authentication failed for user '" + props.login() + "' on database '" + props.db() + "'");
        }
        uid = id.intValue();
        return uid;
    }

    /**
     * Calls {@code method} on {@code model} (e.g. res.partner / search_read). Authenticates first if needed.
     * After any failure the uid is forgotten and the next call logs in again (one extra call): a changed password
     * (AccessDenied) or a recreated Odoo base (MissingError on res.users) heals without restarting the connector.
     */
    public Object executeKw(String model, String method, List<?> args, Map<String, ?> kwargs) {
        Integer id = uid;
        if (id == null) {
            id = authenticate();
        }
        try {
            return call("object", "execute_kw", List.of(props.db(), id, props.password(), model, method, args, kwargs));
        } catch (OdooException e) {
            uid = null;
            throw e;
        }
    }

    /** One JSON-RPC round trip; turns every failure (network, Odoo error) into an OdooException. */
    @SuppressWarnings("unchecked")
    private Object call(String service, String method, List<?> args) {
        Map<String, Object> request = Map.of(
                "jsonrpc", "2.0",
                "method", "call",
                "params", Map.of("service", service, "method", method, "args", args));
        Map<String, Object> response;
        try {
            response = http.post().uri("/jsonrpc")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(Map.class);
        } catch (RestClientException e) {
            throw new OdooException("Odoo unreachable at " + props.url() + ": " + e.getMessage(), e);
        }
        if (response == null) {
            throw new OdooException("Empty answer from Odoo (" + service + "." + method + ")");
        }
        if (response.get("error") instanceof Map<?, ?> error) {
            throw new OdooException(errorMessage(error));
        }
        return response.get("result");
    }

    /** Odoo puts the useful text (e.g. "You are not allowed to create ...") in error.data.message. */
    private static String errorMessage(Map<?, ?> error) {
        if (error.get("data") instanceof Map<?, ?> data && data.get("message") != null) {
            return String.valueOf(data.get("message"));
        }
        return String.valueOf(error.get("message"));
    }
}
