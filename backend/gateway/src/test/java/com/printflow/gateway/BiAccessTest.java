package com.printflow.gateway;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

class BiAccessTest {
    @Test void salesOnlyOpensSales() {
        var r = List.of("ROLE_SALES");
        assertTrue(BiAccess.mayOpen(r, "ventes"));
        assertFalse(BiAccess.mayOpen(r, "qualite"));
        assertFalse(BiAccess.mayOpen(r, "direction"));
        assertEquals(List.of("Sales"), BiAccess.rlsRoles(r, "ventes"));
    }
    @Test void managerOpensEverythingButAdmin() {
        var r = List.of("ROLE_MANAGER");
        for (String k : List.of("direction", "ventes", "production", "qualite", "atelier", "stocks")) assertTrue(BiAccess.mayOpen(r, k), k);
        assertFalse(BiAccess.mayOpen(r, "admin"));
        assertEquals(List.of("Management"), BiAccess.rlsRoles(r, "stocks"));
    }
    @Test void customerHasNoBi() {
        var r = List.of("ROLE_CUSTOMER");
        assertFalse(BiAccess.hasAnyBiRole(r));
        assertFalse(BiAccess.mayOpen(r, "ventes"));
    }
    @Test void operatorAndWarehouse() {
        assertTrue(BiAccess.mayOpen(List.of("ROLE_OPERATOR"), "atelier"));
        assertFalse(BiAccess.mayOpen(List.of("ROLE_OPERATOR"), "stocks"));
        assertEquals(List.of("Warehouse"), BiAccess.rlsRoles(List.of("ROLE_WAREHOUSE"), "stocks"));
    }
    @Test void legacyKeysKeepWorkingWithoutRls() {
        assertTrue(BiAccess.mayOpen(List.of("ROLE_QUALITY"), "main"));
        assertFalse(BiAccess.mayOpen(List.of("ROLE_OPERATOR"), "main"));
        assertTrue(BiAccess.rlsRoles(List.of("ROLE_QUALITY"), "main").isEmpty());
    }
    @Test void rlsRolesOnlyForRolesAllowedOnThatReport() {
        assertEquals(List.of("Production"), BiAccess.rlsRoles(List.of("ROLE_PRODUCTION_MANAGER", "ROLE_QUALITY"), "atelier"));
        assertEquals(List.of("Quality"), BiAccess.rlsRoles(List.of("ROLE_PRODUCTION_MANAGER", "ROLE_QUALITY"), "qualite"));
    }

    @Test void embedTokenChecksRoleBeforeConfigured503ForEveryRoleAndReport() {
        BiController ctrl = new BiController("", "", "", "", "", "", "https://login.microsoftonline.com", "https://api.powerbi.com", "https://app.powerbi.com", true);
        Map<String, List<String>> expected = Map.of(
            "ROLE_ADMIN", List.of("direction", "ventes", "production", "qualite", "atelier", "stocks", "admin"),
            "ROLE_MANAGER", List.of("direction", "ventes", "production", "qualite", "atelier", "stocks"),
            "ROLE_SALES", List.of("ventes"),
            "ROLE_PRODUCTION_MANAGER", List.of("production", "atelier"),
            "ROLE_QUALITY", List.of("qualite"),
            "ROLE_OPERATOR", List.of("atelier"),
            "ROLE_MAINTENANCE", List.of("atelier"),
            "ROLE_WAREHOUSE", List.of("stocks"),
            "ROLE_CUSTOMER", List.of()
        );
        List<String> reports = List.of("direction", "ventes", "production", "qualite", "atelier", "stocks", "admin");
        for (var entry : expected.entrySet()) {
            var auth = new TestingAuthenticationToken("u", "pw", List.of(new SimpleGrantedAuthority(entry.getKey())));
            for (String report : reports) {
                int status = ctrl.token(auth, report).block().getStatusCode().value();
                int want = entry.getValue().contains(report) ? 503 : 403;
                assertEquals(want, status, entry.getKey() + " on report=" + report);
            }
        }
    }
}
