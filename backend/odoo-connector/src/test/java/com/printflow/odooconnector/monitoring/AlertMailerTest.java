package com.printflow.odooconnector.monitoring;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AlertMailerTest {

    private final List<SimpleMailMessage> sent = new ArrayList<>();

    private final JavaMailSender smtp = new JavaMailSenderImpl() {
        @Override public void send(SimpleMailMessage... messages) { sent.addAll(List.of(messages)); }
    };

    private static ObjectProvider<JavaMailSender> provider(JavaMailSender sender) {
        return new ObjectProvider<>() {
            @Override public JavaMailSender getObject(Object... args) { return sender; }
            @Override public JavaMailSender getIfAvailable() { return sender; }
            @Override public JavaMailSender getIfUnique() { return sender; }
            @Override public JavaMailSender getObject() { return sender; }
            @Override public Stream<JavaMailSender> stream() { return Stream.ofNullable(sender); }
        };
    }

    private static AlertProperties to(String email) {
        return new AlertProperties(email, 3, "PrintFlow <no-reply@printflow.local>", null);
    }

    @Test
    void writesToEveryAddressFromTheTeamSender() {
        var mailer = new AlertMailer(to(" exploitation@printflow.local, compta@printflow.local "), provider(smtp));

        assertThat(mailer.send("[PrintFlow → Odoo] ALERTE", "corps")).isTrue();

        assertThat(sent).singleElement().satisfies(m -> {
            assertThat(m.getTo()).containsExactly("exploitation@printflow.local", "compta@printflow.local");
            assertThat(m.getFrom()).isEqualTo("PrintFlow <no-reply@printflow.local>");
            assertThat(m.getSubject()).isEqualTo("[PrintFlow → Odoo] ALERTE");
        });
    }

    @Test
    void noAddressMeansLogsOnly() {
        var mailer = new AlertMailer(to(" "), provider(smtp));

        assertThat(mailer.send("s", "b")).isFalse();
        assertThat(sent).isEmpty();
    }

    @Test
    void anSmtpFailureIsSwallowed() {
        JavaMailSender broken = new JavaMailSenderImpl() {
            @Override public void send(SimpleMailMessage... messages) { throw new MailSendException("Connection refused: mailpit:1025"); }
        };

        assertThat(new AlertMailer(to("exploitation@printflow.local"), provider(broken)).send("s", "b")).isFalse();
    }

    @Test
    void aWrongAddressOrThresholdIsRefusedAtStartup() {
        assertThatThrownBy(() -> to("exploitation@@printflow"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("ODOO_ALERT_EMAIL");
        assertThatThrownBy(() -> new AlertProperties(null, 0, null, null))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("ODOO_ALERT_AFTER_FAILURES");
        var defaults = new AlertProperties("", 3, "", null);
        assertThat(defaults.email()).isNull();
        assertThat(defaults.recipients()).isEmpty();
        assertThat(defaults.zone()).isEqualTo(ZoneId.of("Africa/Casablanca"));
    }
}
