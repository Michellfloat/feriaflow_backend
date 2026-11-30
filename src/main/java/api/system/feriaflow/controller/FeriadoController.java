package api.system.feriaflow.controller;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import api.system.feriaflow.dto.request.FeriadoRequestDTO;
import api.system.feriaflow.dto.response.FeriadoResponseDTO;
import api.system.feriaflow.security.UsuarioPrincipal;
import api.system.feriaflow.service.FeriadoService;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/feriados")
public class FeriadoController {

    private final FeriadoService feriadoService;
    private final Clock clock;

    public FeriadoController(FeriadoService feriadoService, Clock clock) {
        this.feriadoService = feriadoService;
        this.clock = clock;
    }

    /** Feriados nacionais + locais do ano (padrão: ano corrente). Qualquer usuário autenticado. */
    @GetMapping
    public ResponseEntity<List<FeriadoResponseDTO>> listar(@RequestParam(required = false) Integer ano) {
        int alvo = ano != null ? ano : LocalDate.now(clock).getYear();
        if (alvo < 2000 || alvo > 2100) {
            throw new api.system.feriaflow.exception.BusinessException("Informe um ano entre 2000 e 2100.");
        }
        return ResponseEntity.ok(feriadoService.listarAno(alvo));
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<FeriadoResponseDTO> criar(@AuthenticationPrincipal UsuarioPrincipal ator,
            @Valid @RequestBody FeriadoRequestDTO dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(feriadoService.criarLocal(ator, dto));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> remover(@AuthenticationPrincipal UsuarioPrincipal ator, @PathVariable Long id) {
        feriadoService.removerLocal(ator, id);
        return ResponseEntity.noContent().build();
    }
}