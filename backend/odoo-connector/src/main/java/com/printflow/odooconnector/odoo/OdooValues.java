package com.printflow.odooconnector.odoo;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

/** Odoo's JSON-RPC conventions: ids are numbers, empty fields are false, dates are "YYYY-MM-DD" strings. */
public final class OdooValues {

    private OdooValues() {}

    public static int toInt(Object o) {
        if (o instanceof Number n) return n.intValue();
        throw new OdooException("Unexpected Odoo answer, expected an id: " + o);
    }

    public static BigDecimal money(Object o) {
        return o instanceof Number n ? BigDecimal.valueOf(n.doubleValue()).setScale(2, RoundingMode.HALF_UP) : null;
    }

    /** A text field, or null when Odoo says false (empty). */
    public static String text(Object o) {
        return o instanceof String s && !s.isBlank() ? s : null;
    }

    public static LocalDate date(Object o) {
        return o instanceof String s && !s.isBlank() ? LocalDate.parse(s) : null;
    }
}
