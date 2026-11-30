package com.printflow.assistant.llm;

import com.printflow.assistant.web.error.BadRequestException;
import java.net.InetAddress;
import java.net.URI;
import java.util.Locale;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * SSRF protection for the provider base URL (an admin types it, the server calls it).
 * Always blocked: non-http(s), credentials in the URL, link-local (cloud metadata 169.254.x.x), wildcard, multicast,
 * and the names of the internal PrintFlow containers.
 * Blocked unless assistant.allow-local-models=true: loopback, private networks (10.x, 172.16-31.x, 192.168.x) and host.docker.internal,
 * which is what a local Ollama / LM Studio / vLLM needs. Checked when saving AND before every call (DNS can change).
 */
@Component
public class UrlGuard {
    private static final Set<String> INTERNAL = Set.of("postgres", "keycloak", "mosquitto", "rabbitmq", "gateway", "customer-service",
        "catalog-service", "order-service", "production-service", "inventory-service", "iot-quality-service", "assistant-service", "iot-simulator");
    private final boolean allowLocal;

    public UrlGuard(@Value("${assistant.allow-local-models:false}") boolean allowLocal) { this.allowLocal = allowLocal; }

    public boolean allowsLocal() { return allowLocal; }

    public void check(String url) {
        URI u;
        try { u = URI.create(url.trim()); } catch (IllegalArgumentException e) { throw new BadRequestException("Base URL is not a valid URL"); }
        String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https")) throw new BadRequestException("Base URL must start with http:// or https://");
        if (u.getUserInfo() != null) throw new BadRequestException("Base URL must not contain a user name or password. Use the API key field.");
        String host = u.getHost();
        if (host == null || host.isBlank()) throw new BadRequestException("Base URL has no host name");
        String h = host.toLowerCase(Locale.ROOT);
        if (INTERNAL.contains(h)) throw new BadRequestException("Base URL points to an internal PrintFlow service and is not allowed");
        InetAddress[] addrs;
        try { addrs = InetAddress.getAllByName(host); } catch (Exception e) { throw new BadRequestException("Host '" + host + "' cannot be resolved"); }
        for (InetAddress a : addrs) {
            if (a.isAnyLocalAddress() || a.isLinkLocalAddress() || a.isMulticastAddress())
                throw new BadRequestException("Base URL points to a reserved address (" + a.getHostAddress() + ") and is not allowed");
            if (isLocal(a) && !allowLocal)
                throw new BadRequestException("Base URL points to a local or private address (" + a.getHostAddress() + "). Local models are disabled: the administrator of the server must set ASSISTANT_ALLOW_LOCAL_MODELS=true");
        }
    }

    private static boolean isLocal(InetAddress a) {
        if (a.isLoopbackAddress() || a.isSiteLocalAddress()) return true;
        byte[] b = a.getAddress();
        return b.length == 16 && (b[0] & 0xfe) == 0xfc; // IPv6 unique local fc00::/7
    }
}
