package com.printflow.odooconnector.monitoring;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/**
 * Alert mails through the team's SMTP settings (SMTP_HOST, SMTP_PORT... like payment-service; Mailpit in development).
 * A mail that cannot leave is logged and forgotten: supervision never disturbs the synchronisation.
 */
@Component
public class AlertMailer implements AlertSender {
    private static final Logger log = LoggerFactory.getLogger(AlertMailer.class);

    private final AlertProperties alert;
    private final ObjectProvider<JavaMailSender> mail;

    public AlertMailer(AlertProperties alert, ObjectProvider<JavaMailSender> mail) {
        this.alert = alert;
        this.mail = mail;
    }

    @Override
    public boolean send(String subject, String body) {
        if (alert.recipients().isEmpty()) return false;
        JavaMailSender sender = mail.getIfAvailable();
        if (sender == null) {
            log.warn("Alert mail not sent (no SMTP configured): {}", subject);
            return false;
        }
        try {
            SimpleMailMessage m = new SimpleMailMessage();
            m.setFrom(alert.from());
            m.setTo(alert.recipients().toArray(String[]::new));
            m.setSubject(subject);
            m.setText(body);
            sender.send(m);
            log.info("Alert mail sent to {}: {}", alert.email(), subject);
            return true;
        } catch (RuntimeException e) {
            log.warn("Alert mail to {} could not be sent ({}): {}", alert.email(), subject, e.getMessage());
            return false;
        }
    }
}
