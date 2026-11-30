package com.printflow.assistant.llm;

import static org.assertj.core.api.Assertions.*;

import java.util.Base64;
import org.junit.jupiter.api.Test;

class ApiKeyCipherTest {
    ApiKeyCipher c = new ApiKeyCipher("master-1", true);

    @Test void roundTrip() { String e = c.encrypt("sk-secret-123456"); assertThat(e).doesNotContain("sk-secret"); assertThat(c.decrypt(e)).isEqualTo("sk-secret-123456"); }
    @Test void sameInputGivesDifferentCiphertext() { assertThat(c.encrypt("k")).isNotEqualTo(c.encrypt("k")); }
    @Test void tamperedValueIsRejected() {
        byte[] raw = Base64.getDecoder().decode(c.encrypt("sk-secret-123456")); raw[raw.length - 1] ^= 1;
        assertThatThrownBy(() -> c.decrypt(Base64.getEncoder().encodeToString(raw))).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void otherMasterKeyCannotDecrypt() { String e = c.encrypt("k1234567890"); assertThatThrownBy(() -> new ApiKeyCipher("master-2", true).decrypt(e)).isInstanceOf(IllegalArgumentException.class); }
    @Test void emptyStaysNull() { assertThat(c.encrypt("")).isNull(); assertThat(c.encrypt(null)).isNull(); assertThat(c.decrypt(null)).isNull(); }
    @Test void hintNeverShowsTheWholeKey() { assertThat(ApiKeyCipher.hint("sk-abcdefghij1234")).isEqualTo("••••1234"); assertThat(ApiKeyCipher.hint("short")).isEqualTo("••••"); assertThat(ApiKeyCipher.hint(" ")).isNull(); }

    @Test void refusesMissingShortOrPlaceholderKeyUnlessInsecureAllowed() {
        for (String k : new String[] {"", "dev-only-change-me", "short", "change-me-long-random-string"})
            assertThatThrownBy(() -> new ApiKeyCipher(k, false)).isInstanceOf(IllegalStateException.class).hasMessageContaining("ASSISTANT_SECRET_KEY");
        assertThatCode(() -> new ApiKeyCipher("a-long-random-value-1234567890", false)).doesNotThrowAnyException();
    }
}
