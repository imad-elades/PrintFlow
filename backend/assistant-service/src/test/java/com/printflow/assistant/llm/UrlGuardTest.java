package com.printflow.assistant.llm;

import static org.assertj.core.api.Assertions.*;

import com.printflow.assistant.web.error.BadRequestException;
import org.junit.jupiter.api.Test;

class UrlGuardTest {
    UrlGuard strict = new UrlGuard(false), local = new UrlGuard(true);

    @Test void blocksMetadataAndLinkLocalAlways() {
        for (UrlGuard g : new UrlGuard[] {strict, local}) {
            assertThatThrownBy(() -> g.check("http://169.254.169.254/latest/meta-data")).isInstanceOf(BadRequestException.class);
            assertThatThrownBy(() -> g.check("http://0.0.0.0:80")).isInstanceOf(BadRequestException.class);
            assertThatThrownBy(() -> g.check("http://[fe80::1]/")).isInstanceOf(BadRequestException.class);
        }
    }
    @Test void blocksInternalServiceNamesAlways() {
        assertThatThrownBy(() -> local.check("http://postgres:5432/")).isInstanceOf(BadRequestException.class).hasMessageContaining("internal");
        assertThatThrownBy(() -> local.check("http://keycloak:8080/")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> local.check("http://assistant-service:8088/")).isInstanceOf(BadRequestException.class);
    }
    @Test void loopbackAndPrivateOnlyWhenLocalModelsAllowed() {
        assertThatThrownBy(() -> strict.check("http://127.0.0.1:11434/v1")).isInstanceOf(BadRequestException.class).hasMessageContaining("ASSISTANT_ALLOW_LOCAL_MODELS");
        assertThatThrownBy(() -> strict.check("http://192.168.1.20:1234/v1")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> strict.check("http://10.0.0.5/v1")).isInstanceOf(BadRequestException.class);
        assertThatCode(() -> local.check("http://127.0.0.1:11434/v1")).doesNotThrowAnyException();
        assertThatCode(() -> local.check("http://192.168.1.20:1234/v1")).doesNotThrowAnyException();
        assertThatCode(() -> local.check("http://localhost:11434/v1")).doesNotThrowAnyException();
    }
    @Test void rejectsBadSchemeCredentialsAndUnresolvable() {
        assertThatThrownBy(() -> local.check("ftp://example.com")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> local.check("http://user:pw@127.0.0.1/")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> local.check("http://no-such-host.invalid/")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> local.check("not a url")).isInstanceOf(BadRequestException.class);
    }
    @Test void publicIpIsAllowedEvenWhenStrict() { assertThatCode(() -> strict.check("https://8.8.8.8/v1")).doesNotThrowAnyException(); }
}
