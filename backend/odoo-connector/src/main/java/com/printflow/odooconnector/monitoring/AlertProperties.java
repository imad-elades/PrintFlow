package com.printflow.odooconnector.monitoring;

import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;

/**
 * Who is warned when the synchronisation keeps failing, and when.
 *
 * @param email         ODOO_ALERT_EMAIL: one or more addresses separated by commas; empty = alerts in the logs only
 * @param afterFailures ODOO_ALERT_AFTER_FAILURES: failed runs in a row before the flow is declared down (default 3:
 *                      a short Odoo restart warns nobody)
 * @param from          sender, the team's SMTP_FROM
 * @param zone          ODOO_ALERT_TIMEZONE: time zone of the dates written in the mails (default Africa/Casablanca)
 */
@ConfigurationProperties("odoo.alert")
public record AlertProperties(String email, int afterFailures, String from, ZoneId zone) {

    public AlertProperties {
        email = email == null || email.isBlank() ? null : email.strip();
        if (email != null) {
            try {
                InternetAddress.parse(email, true);
            } catch (AddressException e) {
                throw new IllegalStateException("ODOO_ALERT_EMAIL is not a valid address list (" + e.getMessage() + "): " + email);
            }
        }
        if (afterFailures < 1) throw new IllegalStateException("ODOO_ALERT_AFTER_FAILURES must be at least 1, got " + afterFailures);
        if (from == null || from.isBlank()) from = "PrintFlow <no-reply@printflow.local>";
        if (zone == null) zone = ZoneId.of("Africa/Casablanca");
    }

    /** The addresses to write to; empty when alerts go to the logs only. */
    public List<String> recipients() {
        return email == null ? List.of() : Arrays.stream(email.split(",")).map(String::strip).filter(s -> !s.isEmpty()).toList();
    }
}
