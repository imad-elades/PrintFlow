package com.printflow.gateway;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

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
}
