package com.agenticai.core.templates.usecase;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Ready-made use cases: list them, install one into the caller's workspace. */
@RestController
@RequestMapping("/api/use-cases")
public class UseCaseController {

    private final UseCaseCatalog catalog;
    private final UseCaseService service;

    public UseCaseController(UseCaseCatalog catalog, UseCaseService service) {
        this.catalog = catalog;
        this.service = service;
    }

    public record UseCaseSummary(
            String id,
            String title,
            String summary,
            String disclaimer,
            List<UseCasePack.Sample> samples,
            @Schema(nullable = true, description = "Set when the pack is already installed")
                    UUID installedWorkflowId) {}

    /** The shipped packs: a fixed, small set, so it is one object and not a paged list. */
    public record UseCaseList(List<UseCaseSummary> useCases) {}

    @GetMapping
    public UseCaseList list() {
        Map<String, UUID> installed = service.installedWorkflows();
        return new UseCaseList(
                catalog.all().stream()
                        .map(
                                p ->
                                        new UseCaseSummary(
                                                p.id(),
                                                p.title(),
                                                p.summary(),
                                                p.disclaimer(),
                                                p.samples(),
                                                installed.get(p.id())))
                        .toList());
    }

    @PostMapping("/{id}/install")
    public UseCaseService.Installed install(@PathVariable String id) {
        UseCasePack pack =
                catalog.find(id)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return service.install(pack);
    }
}
