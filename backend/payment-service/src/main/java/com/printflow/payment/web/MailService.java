package com.printflow.payment.web;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

/**
 * Real SMTP mail (JavaMailSender). In the sandbox it lands in the local sink (Mailpit / mailsink);
 * in production set SMTP_HOST/PORT/USER/PASSWORD/AUTH/STARTTLS/FROM in .env.
 * Failures are logged, never fatal: a paid payment must never roll back because the receipt mail failed.
 */
@Service
public class MailService {
    private final JavaMailSender sender;
    private final String from;
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(MailService.class);

    public MailService(JavaMailSender sender, @Value("${spring.mail.from:PrintFlow <no-reply@printflow.local>}") String from) {
        this.sender = sender; this.from = from;
    }

    public record SendResult(boolean sent, String error) {}

    public boolean send(String to, String subject, String body) {
        return sendDetailed(to, subject, body).sent();
    }

    public SendResult sendDetailed(String to, String subject, String body) {
        if (to == null || to.isBlank()) {
            log.warn("no recipient for mail '{}'", subject);
            return new SendResult(false, "missing recipient");
        }
        try {
            SimpleMailMessage m = new SimpleMailMessage();
            m.setFrom(from); m.setTo(to); m.setSubject(subject); m.setText(body);
            sender.send(m);
            log.info("mail sent to {} (subject='{}')", to, subject);
            return new SendResult(true, null);
        } catch (Exception e) {
            log.error("mail to {} failed: {}", to, e.getMessage());
            return new SendResult(false, e.getMessage());
        }
    }
}
