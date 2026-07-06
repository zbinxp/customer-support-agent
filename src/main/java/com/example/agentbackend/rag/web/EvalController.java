package com.example.agentbackend.rag.web;

import com.example.agentbackend.rag.domain.EvalCase;
import com.example.agentbackend.rag.domain.EvalCaseResult;
import com.example.agentbackend.rag.domain.EvalDataset;
import com.example.agentbackend.rag.domain.EvalMode;
import com.example.agentbackend.rag.domain.EvalRun;
import com.example.agentbackend.rag.service.EvalCaseGeneratorService;
import com.example.agentbackend.rag.service.EvalDatasetService;
import com.example.agentbackend.rag.service.EvalRunService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/eval")
public class EvalController {

    private final EvalDatasetService datasetService;
    private final EvalCaseGeneratorService caseGeneratorService;
    private final EvalRunService runService;

    public EvalController(
            EvalDatasetService datasetService,
            EvalCaseGeneratorService caseGeneratorService,
            EvalRunService runService
    ) {
        this.datasetService = datasetService;
        this.caseGeneratorService = caseGeneratorService;
        this.runService = runService;
    }

    // ─── Datasets ──────────────────────────────────────────────────────────

    @GetMapping("/datasets")
    public List<EvalDataset> listDatasets(@RequestParam String tenantId) {
        return datasetService.listDatasets(tenantId);
    }

    @PostMapping("/datasets")
    @ResponseStatus(HttpStatus.CREATED)
    public EvalDataset createDataset(@Valid @RequestBody CreateDatasetRequest req) {
        return datasetService.createDataset(req.name(), req.description(), req.tenantId());
    }

    @GetMapping("/datasets/{id}")
    public EvalDataset getDataset(@PathVariable UUID id) {
        return datasetService.getDataset(id);
    }

    @PutMapping("/datasets/{id}")
    public EvalDataset updateDataset(@PathVariable UUID id, @Valid @RequestBody UpdateDatasetRequest req) {
        return datasetService.updateDataset(id, req.name(), req.description());
    }

    @DeleteMapping("/datasets/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteDataset(@PathVariable UUID id) {
        datasetService.deleteDataset(id);
    }

    // ─── Cases ──────────────────────────────────────────────────────────────

    @GetMapping("/datasets/{id}/cases")
    public List<EvalCase> listCases(@PathVariable UUID id) {
        return datasetService.listCases(id);
    }

    @PostMapping("/datasets/{id}/cases")
    @ResponseStatus(HttpStatus.CREATED)
    public EvalCase createCase(@PathVariable UUID id, @Valid @RequestBody CreateCaseRequest req) {
        return datasetService.createCase(
                id, req.question(), req.expectedDocumentId(),
                req.expectedChunkIndex(), req.goldenAnswer()
        );
    }

    @PutMapping("/datasets/{id}/cases/{caseId}")
    public EvalCase updateCase(@PathVariable UUID id, @PathVariable UUID caseId,
                                @Valid @RequestBody UpdateCaseRequest req) {
        return datasetService.updateCase(
                caseId, req.question(), req.expectedDocumentId(),
                req.expectedChunkIndex(), req.goldenAnswer()
        );
    }

    @DeleteMapping("/datasets/{id}/cases/{caseId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteCase(@PathVariable UUID id, @PathVariable UUID caseId) {
        datasetService.deleteCase(caseId);
    }

    @PostMapping("/datasets/{id}/cases/bulk")
    @ResponseStatus(HttpStatus.CREATED)
    public List<EvalCase> bulkImportCases(@PathVariable UUID id, @RequestBody List<BulkCaseItem> items) {
        List<EvalDatasetService.CaseImportItem> importItems = items.stream()
                .map(item -> new EvalDatasetService.CaseImportItem(
                        item.question(), item.expectedDocumentId(),
                        item.expectedChunkIndex(), item.goldenAnswer()
                ))
                .toList();
        return datasetService.bulkImportCases(id, importItems);
    }

    // ─── Generate ───────────────────────────────────────────────────────────

    @PostMapping("/datasets/{id}/generate")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Integer> generateCases(@PathVariable UUID id, @Valid @RequestBody GenerateRequest req) {
        int count = caseGeneratorService.generateCases(
                id, req.knowledgeBaseId(), req.documentIds(),
                req.countPerDocument(), req.generateAnswers()
        );
        return Map.of("generatedCount", count);
    }

    // ─── Runs ───────────────────────────────────────────────────────────────

    @PostMapping("/datasets/{id}/runs")
    @ResponseStatus(HttpStatus.CREATED)
    public EvalRun startRun(@PathVariable UUID id, @Valid @RequestBody StartRunRequest req) {
        return runService.startRun(
                id, req.tenantId(), req.name(), req.knowledgeBaseIds(),
                req.topK(), req.evalMode()
        );
    }

    @GetMapping("/runs")
    public Map<String, Object> listRuns(
            @RequestParam String tenantId,
            @RequestParam(required = false) UUID datasetId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "created_at,desc") String sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        List<EvalRun> items = runService.listRuns(tenantId, datasetId, status, from, to, sort, page, size);
        int total = runService.countRuns(tenantId, datasetId, status, from, to);
        return Map.of("items", items, "total", total);
    }

    @GetMapping("/runs/{id}")
    public EvalRun getRun(@PathVariable UUID id) {
        return runService.getRun(id);
    }

    @GetMapping("/runs/{id}/results")
    public List<EvalCaseResult> getResults(@PathVariable UUID id) {
        return runService.getResults(id);
    }

    @PostMapping("/runs/{id}/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancelRun(@PathVariable UUID id) {
        runService.cancelRun(id);
    }

    @DeleteMapping("/runs/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteRun(@PathVariable UUID id) {
        runService.deleteRun(id);
    }

    @PostMapping("/runs/compare")
    public List<Map<String, Object>> compareRuns(@RequestBody List<UUID> runIds) {
        return runService.compareRuns(runIds);
    }

    // ─── Request DTOs ───────────────────────────────────────────────────────

    public record CreateDatasetRequest(
            @NotBlank String tenantId,
            @NotBlank String name,
            String description
    ) {}

    public record UpdateDatasetRequest(
            @NotBlank String name,
            String description
    ) {}

    public record CreateCaseRequest(
            @NotBlank String question,
            UUID expectedDocumentId,
            Integer expectedChunkIndex,
            String goldenAnswer
    ) {}

    public record UpdateCaseRequest(
            String question,
            UUID expectedDocumentId,
            Integer expectedChunkIndex,
            String goldenAnswer
    ) {}

    public record BulkCaseItem(
            @NotBlank String question,
            UUID expectedDocumentId,
            Integer expectedChunkIndex,
            String goldenAnswer
    ) {}

    public record GenerateRequest(
            @NotNull UUID knowledgeBaseId,
            @NotNull List<UUID> documentIds,
            int countPerDocument,
            boolean generateAnswers
    ) {}

    public record StartRunRequest(
            @NotBlank String tenantId,
            String name,
            List<UUID> knowledgeBaseIds,
            int topK,
            @NotNull EvalMode evalMode
    ) {}

    // ─── Exception handlers ────────────────────────────────────────────────

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorResponse handleBadRequest(IllegalArgumentException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    public record ErrorResponse(String message) {}
}
