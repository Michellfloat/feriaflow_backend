package api.system.feriaflow.controller;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import api.system.feriaflow.dto.response.AuditoriaResponseDTO;
import api.system.feriaflow.dto.response.PageResponse;
import api.system.feriaflow.model.enums.AcaoAuditoria;
import api.system.feriaflow.service.AuditoriaService;

@RestController
@RequestMapping("/api/auditoria")
@PreAuthorize("hasRole('ADMIN')")
public class AuditoriaController {

    private final AuditoriaService auditoriaService;

    public AuditoriaController(AuditoriaService auditoriaService) {
        this.auditoriaService = auditoriaService;
    }

    @GetMapping
    public ResponseEntity<PageResponse<AuditoriaResponseDTO>> consultar(
            @RequestParam(required = false) AcaoAuditoria acao,
            @RequestParam(required = false) Long setorId,
            @RequestParam(required = false) String entidade,
            @RequestParam(required = false) String busca,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate de,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate ate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(auditoriaService.consultar(acao, setorId, entidade, busca, de, ate, page, size));
    }
}