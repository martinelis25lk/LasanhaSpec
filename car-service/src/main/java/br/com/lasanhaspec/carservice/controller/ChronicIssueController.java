package br.com.lasanhaspec.carservice.controller;


import br.com.lasanhaspec.carservice.dto.*;
import br.com.lasanhaspec.carservice.service.ChronicIssueService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;


@RestController
@RequestMapping("/chronic-issues")
public class ChronicIssueController {

    private final ChronicIssueService chronicIssueService;

    public ChronicIssueController(ChronicIssueService chronicIssueService){
        this.chronicIssueService = chronicIssueService;
    }

    // LISTAR TODOS
    @GetMapping
    public ResponseEntity<List<ChronicIssueCardDTO>> listAll(
            @RequestParam(required = false) String status,
            Authentication authentication
    ){
        String email = authentication.getName();
        return ResponseEntity.ok(chronicIssueService.listAll(status, email));
    }

    // MODELOS COM ISSUES
    @GetMapping("/models")
    public ResponseEntity<List<VehicleChronicSummaryDTO>> getAllModelsWithIssues(){
        return ResponseEntity.ok(chronicIssueService.getAllModelsWithIssues());
    }

    // DETALHE DO MODEL
    @GetMapping("/models/{id}")
    public ResponseEntity<VehicleChronicPageDTO> getModelChronicPage(
            @PathVariable Long id,
            Authentication authentication
    ){
        String email = authentication != null ? authentication.getName() : null;
        return ResponseEntity.ok(chronicIssueService.getModelChronicPage(id, email));
    }

    // DETALHE DO ISSUE
    @GetMapping("/{id:\\d+}")
    public ResponseEntity<ChronicIssueDetailDTO> getIssueDetail(
            @PathVariable Long id,
            Authentication authentication
    ){
        String email = authentication.getName();
        return ResponseEntity.ok(chronicIssueService.getIssueDetail(id, email));
    }

    // REPORTAR OCORRÊNCIA
    @PostMapping("/{issueId}/occurrence")
    public ResponseEntity<Void> reportOccurrence(
            @PathVariable Long issueId,
            @Valid @RequestBody ReportOccurrenceRequestDTO dto,
            Authentication authentication
    ) {
        String email = authentication.getName();
        chronicIssueService.reportOccurrence(issueId, dto, email);
        return ResponseEntity.ok().build();
    }

    // CRIAR
    @PostMapping
    public ResponseEntity<Long> createIssue(
            @Valid @RequestBody ChronicIssueDTO dto,
            Authentication authentication
    ){
        String email = authentication.getName();
        Long id = chronicIssueService.createIssue(dto, email);
        return ResponseEntity.ok(id);
    }

    // UPDATE
    @PutMapping("/{id}")
    public ResponseEntity<ChronicIssueDetailDTO> updateIssue(
            @PathVariable Long id,
            @Valid @RequestBody ChronicIssueDTO dto
    ){
        return ResponseEntity.ok(chronicIssueService.updateChronicIssue(id, dto));
    }

    // DELETE
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteIssue(@PathVariable Long id){
        chronicIssueService.deleteIssue(id);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}/approve")
    public ResponseEntity<Void> approveIssue(@PathVariable Long id){
        chronicIssueService.approveChronicIssue(id);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}/reject")
    public ResponseEntity<Void> rejectIssue(@PathVariable Long id){
        chronicIssueService.rejectChronicIssue(id);
        return ResponseEntity.noContent().build();
    }



}
