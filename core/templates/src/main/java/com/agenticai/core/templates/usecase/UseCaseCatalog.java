package com.agenticai.core.templates.usecase;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/** The use-case packs shipped with the product, loaded once. */
@Component
public class UseCaseCatalog {

    static final List<String> IDS =
            List.of(
                    "support-resolution",
                    "lead-qualification",
                    "invoice-approval",
                    "incident-triage",
                    "admissions-helpdesk");

    private final Map<String, UseCasePack> packs = new LinkedHashMap<>();

    public UseCaseCatalog(ObjectMapper objectMapper) {
        for (String id : IDS) {
            try (InputStream in =
                    new ClassPathResource("use-cases/" + id + ".json").getInputStream()) {
                packs.put(id, objectMapper.readValue(in, UseCasePack.class));
            } catch (IOException e) {
                throw new UncheckedIOException("Could not read use-case pack " + id, e);
            }
        }
    }

    public List<UseCasePack> all() {
        return List.copyOf(packs.values());
    }

    public Optional<UseCasePack> find(String id) {
        return Optional.ofNullable(packs.get(id));
    }
}
