package com.printflow.assistant.web;

import com.printflow.assistant.domain.AuditEntry;
import com.printflow.assistant.domain.AuditRepository;
import com.printflow.assistant.service.*;
import com.printflow.assistant.web.dto.Dtos.*;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/assistant")
public class AssistantController {
    static final String ADMIN = "hasAuthority('ROLE_ADMIN')";
    private final ChatService chat; private final ProviderService providers; private final AuditRepository audit;
    public AssistantController(ChatService chat, ProviderService providers, AuditRepository audit) { this.chat = chat; this.providers = providers; this.audit = audit; }

    @GetMapping("/status") public Status status() { return chat.status(); }
    @PostMapping("/chat") public ChatResponse chat(@Valid @RequestBody ChatRequest r) { return chat.chat(r); }

    @GetMapping("/presets") @PreAuthorize(ADMIN) public List<Preset> presets() { return providers.presets(); }
    @GetMapping("/providers") @PreAuthorize(ADMIN) public List<ProviderDto> list() { return providers.list(); }
    @PostMapping("/providers") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(ADMIN) public ProviderDto create(@Valid @RequestBody ProviderRequest r) { return providers.create(r); }
    @PutMapping("/providers/{id}") @PreAuthorize(ADMIN) public ProviderDto update(@PathVariable UUID id, @Valid @RequestBody ProviderRequest r) { return providers.update(id, r); }
    @DeleteMapping("/providers/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) @PreAuthorize(ADMIN) public void delete(@PathVariable UUID id) { providers.delete(id); }
    @PostMapping("/providers/{id}/default") @PreAuthorize(ADMIN) public ProviderDto makeDefault(@PathVariable UUID id) { return providers.makeDefault(id); }
    @PostMapping("/providers/{id}/test") @PreAuthorize(ADMIN) public TestResult test(@PathVariable UUID id) { return providers.test(id); }
    @GetMapping("/audit") @PreAuthorize(ADMIN) public List<AuditEntry> audit() { return audit.findTop50ByOrderByAtDesc(); }
}
