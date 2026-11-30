package com.printflow.assistant.service;

import com.printflow.assistant.domain.*;
import com.printflow.assistant.llm.*;
import com.printflow.assistant.security.CurrentUser;
import com.printflow.assistant.web.dto.Dtos.*;
import com.printflow.assistant.web.error.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProviderService {
    private final LlmProviderRepository repo;
    private final ApiKeyCipher cipher;
    private final LlmClient llm;
    private final UrlGuard guard;

    public ProviderService(LlmProviderRepository repo, ApiKeyCipher cipher, LlmClient llm, UrlGuard guard) { this.repo = repo; this.cipher = cipher; this.llm = llm; this.guard = guard; }

    public List<ProviderDto> list() { return repo.findAllByOrderByNameAsc().stream().map(ProviderDto::of).toList(); }

    @Transactional
    public ProviderDto create(ProviderRequest r) {
        if (repo.existsByNameIgnoreCase(r.name().trim())) throw new ConflictException("A provider named '" + r.name().trim() + "' already exists");
        LlmProvider p = new LlmProvider();
        apply(p, r, true);
        p.setCreatedBy(CurrentUser.username());
        if (repo.count() == 0) p.setDefault(true);
        return ProviderDto.of(repo.save(p));
    }

    @Transactional
    public ProviderDto update(UUID id, ProviderRequest r) {
        LlmProvider p = get(id);
        if (!p.getName().equalsIgnoreCase(r.name().trim()) && repo.existsByNameIgnoreCase(r.name().trim())) throw new ConflictException("A provider named '" + r.name().trim() + "' already exists");
        apply(p, r, false);
        if (!p.isEnabled() && p.isDefault()) p.setDefault(false);
        return ProviderDto.of(repo.save(p));
    }

    private void apply(LlmProvider p, ProviderRequest r, boolean creating) {
        guard.check(r.baseUrl());
        p.setName(r.name().trim()); p.setKind(r.kind()); p.setBaseUrl(r.baseUrl().trim()); p.setModel(r.model().trim());
        if (r.apiKey() != null && !r.apiKey().isBlank()) { p.setApiKeyEnc(cipher.encrypt(r.apiKey().trim())); p.setKeyHint(ApiKeyCipher.hint(r.apiKey())); }
        if (r.enabled() != null) p.setEnabled(r.enabled());
        if (r.temperature() != null) p.setTemperature(r.temperature());
        if (r.maxTokens() != null) p.setMaxTokens(r.maxTokens());
    }

    @Transactional
    public void delete(UUID id) {
        LlmProvider p = get(id); boolean wasDefault = p.isDefault();
        repo.delete(p); repo.flush();
        if (wasDefault) repo.findFirstByEnabledTrueOrderByCreatedAtAsc().ifPresent(n -> n.setDefault(true));
    }

    @Transactional
    public ProviderDto makeDefault(UUID id) {
        LlmProvider p = get(id);
        if (!p.isEnabled()) throw new BadRequestException("A disabled provider cannot be the default");
        repo.findAll().forEach(x -> x.setDefault(x.getId().equals(id)));
        return ProviderDto.of(p);
    }

    public LlmProvider get(UUID id) { return repo.findById(id).orElseThrow(() -> new NotFoundException("Provider not found")); }

    public Optional<LlmProvider> active() {
        return repo.findFirstByIsDefaultTrueAndEnabledTrue().or(repo::findFirstByEnabledTrueOrderByCreatedAtAsc);
    }

    public LlmClient.Target target(LlmProvider p) {
        guard.check(p.getBaseUrl());
        String key;
        try { key = cipher.decrypt(p.getApiKeyEnc()); } catch (IllegalArgumentException e) { throw new BadRequestException("The stored API key cannot be read. Enter the key again."); }
        return new LlmClient.Target(p.getKind(), p.getBaseUrl(), p.getModel(), key, p.getTemperature(), p.getMaxTokens());
    }

    public TestResult test(UUID id) {
        LlmProvider p = get(id); long t0 = System.currentTimeMillis();
        try {
            String a = llm.chat(new LlmClient.Target(p.getKind(), p.getBaseUrl(), p.getModel(), target(p).apiKey(), 0, 20), "You are a connection test. Reply with the single word OK.", List.of(new ChatMessage("user", "ping")));
            return new TestResult(true, "Connection works. The model answered: " + (a.length() > 60 ? a.substring(0, 60) : a), System.currentTimeMillis() - t0);
        } catch (LlmException e) { return new TestResult(false, e.getMessage(), System.currentTimeMillis() - t0); }
    }

    public List<Preset> presets() {
        return List.of(
            new Preset("openai", "OpenAI", ProviderKind.OPENAI_COMPATIBLE, "https://api.openai.com/v1", "gpt-4o-mini", false, true),
            new Preset("anthropic", "Anthropic (Claude)", ProviderKind.ANTHROPIC, "https://api.anthropic.com", "claude-3-5-haiku-latest", false, true),
            new Preset("gemini", "Google Gemini", ProviderKind.GEMINI, "https://generativelanguage.googleapis.com", "gemini-1.5-flash", false, true),
            new Preset("mistral", "Mistral", ProviderKind.OPENAI_COMPATIBLE, "https://api.mistral.ai/v1", "mistral-small-latest", false, true),
            new Preset("groq", "Groq", ProviderKind.OPENAI_COMPATIBLE, "https://api.groq.com/openai/v1", "llama-3.1-8b-instant", false, true),
            new Preset("deepseek", "DeepSeek", ProviderKind.OPENAI_COMPATIBLE, "https://api.deepseek.com/v1", "deepseek-chat", false, true),
            new Preset("openrouter", "OpenRouter", ProviderKind.OPENAI_COMPATIBLE, "https://openrouter.ai/api/v1", "openai/gpt-4o-mini", false, true),
            new Preset("ollama", "Ollama (local)", ProviderKind.OPENAI_COMPATIBLE, "http://localhost:11434/v1", "llama3.1", true, false),
            new Preset("lmstudio", "LM Studio (local)", ProviderKind.OPENAI_COMPATIBLE, "http://localhost:1234/v1", "local-model", true, false),
            new Preset("custom", "Other (OpenAI-compatible)", ProviderKind.OPENAI_COMPATIBLE, "http://", "", false, false));
    }
}
