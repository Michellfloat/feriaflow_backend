package api.system.feriaflow.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import api.system.feriaflow.dto.request.DelegacaoRequestDTO;
import api.system.feriaflow.dto.response.DelegacaoResponseDTO;
import api.system.feriaflow.security.UsuarioPrincipal;
import api.system.feriaflow.service.DelegacaoService;
import jakarta.validation.Valid;

/** DelegaÃ§Ã£o do poder de aprovaÃ§Ã£o (substituto). A autorizaÃ§Ã£o por setor Ã© feita no service. */
@RestController
@RequestMapping("/api/delegacoes")
public class DelegacaoController {

    private final DelegacaoService delegacaoService;

    public DelegacaoController(DelegacaoService delegacaoService) {
        this.delegacaoService = delegacaoService;
    }

    @GetMapping
    public ResponseEntity<List<DelegacaoResponseDTO>> listar(@AuthenticationPrincipal UsuarioPrincipal usuario) {
        return ResponseEntity.ok(delegacaoService.listar(usuario));
    }

    @PostMapping
    public ResponseEntity<DelegacaoResponseDTO> criar(@AuthenticationPrincipal UsuarioPrincipal usuario,
            @Valid @RequestBody DelegacaoRequestDTO dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(delegacaoService.criar(usuario, dto));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> revogar(@AuthenticationPrincipal UsuarioPrincipal usuario, @PathVariable Long id) {
        delegacaoService.revogar(usuario, id);
        return ResponseEntity.noContent().build();
    }
}