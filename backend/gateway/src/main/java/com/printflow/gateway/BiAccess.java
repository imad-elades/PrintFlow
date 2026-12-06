package com.printflow.gateway;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Which Power BI report a Keycloak role may open, and which dataset (row-level security) role it is mapped to. */
final class BiAccess {
    private BiAccess() { }

    static final Map<String, List<String>> REPORTS_BY_ROLE = Map.of(
        "ROLE_ADMIN", List.of("direction", "ventes", "production", "qualite", "atelier", "stocks", "admin"),
        "ROLE_MANAGER", List.of("direction", "ventes", "production", "qualite", "atelier", "stocks"),
        "ROLE_SALES", List.of("ventes"),
        "ROLE_PRODUCTION_MANAGER", List.of("production", "atelier"),
        "ROLE_QUALITY", List.of("qualite"),
        "ROLE_OPERATOR", List.of("atelier"),
        "ROLE_MAINTENANCE", List.of("atelier"),
        "ROLE_WAREHOUSE", List.of("stocks"));

    static final Map<String, String> RLS_ROLE = Map.of(
        "ROLE_ADMIN", "Management", "ROLE_MANAGER", "Management", "ROLE_SALES", "Sales",
        "ROLE_PRODUCTION_MANAGER", "Production", "ROLE_QUALITY", "Quality",
        "ROLE_OPERATOR", "Maintenance", "ROLE_MAINTENANCE", "Maintenance", "ROLE_WAREHOUSE", "Warehouse");

    static final Set<String> LEGACY_KEYS = Set.of("main", "operations", "quality", "inventory", "sales");
    static final Set<String> LEGACY_ROLES = Set.of("ROLE_ADMIN", "ROLE_MANAGER", "ROLE_SALES", "ROLE_PRODUCTION_MANAGER", "ROLE_QUALITY");

    static boolean hasAnyBiRole(Collection<String> roles) { return roles.stream().anyMatch(REPORTS_BY_ROLE::containsKey); }

    static boolean mayOpen(Collection<String> roles, String key) {
        if (LEGACY_KEYS.contains(key)) return roles.stream().anyMatch(LEGACY_ROLES::contains);
        return roles.stream().anyMatch(r -> REPORTS_BY_ROLE.getOrDefault(r, List.of()).contains(key));
    }

    static List<String> rlsRoles(Collection<String> roles, String key) {
        if (LEGACY_KEYS.contains(key)) return List.of();
        Set<String> out = new LinkedHashSet<>();
        for (String r : roles) if (REPORTS_BY_ROLE.getOrDefault(r, List.of()).contains(key) && RLS_ROLE.containsKey(r)) out.add(RLS_ROLE.get(r));
        return List.copyOf(out);
    }
}
