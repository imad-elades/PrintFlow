package com.printflow.communication;

import com.printflow.communication.security.CurrentUser;
import com.printflow.communication.web.error.BadRequestException;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/** Caller helpers shared by the controllers. */
public final class Staff {
    private Staff() {}
    public static final String EMP = "hasAnyAuthority('ROLE_ADMIN','ROLE_MANAGER','ROLE_SALES','ROLE_PRODUCTION_MANAGER','ROLE_OPERATOR','ROLE_WAREHOUSE','ROLE_QUALITY','ROLE_MAINTENANCE')";
    public static final String LEAD = "hasAnyAuthority('ROLE_ADMIN','ROLE_MANAGER','ROLE_PRODUCTION_MANAGER')";
    public static boolean isLead() { return CurrentUser.hasAnyRole("ADMIN", "MANAGER", "PRODUCTION_MANAGER"); }
    public static boolean isAdmin() { return CurrentUser.hasAnyRole("ADMIN"); }
    public static String me() { return CurrentUser.username(); }
    public static String rolesCsv() { return CurrentUser.roles().stream().map(r -> r.replace("ROLE_", "")).sorted().collect(Collectors.joining(",")); }
    public static String date(String s, String field) {
        if (s == null || s.isBlank()) return null;
        try { return LocalDate.parse(s).toString(); } catch (RuntimeException e) { throw new BadRequestException(field + " must be YYYY-MM-DD"); }
    }
    public static String enumOf(String v, Set<String> allowed, String field) {
        String u = v == null ? null : v.toUpperCase();
        if (u == null || !allowed.contains(u)) throw new BadRequestException(field + " must be one of " + allowed);
        return u;
    }
}
