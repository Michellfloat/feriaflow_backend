package api.system.feriaflow.controller;

import java.net.URI;
import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import api.system.feriaflow.dto.request.RedefinirSenhaRequestDTO;
import api.system.feriaflow.dto.request.UsuarioCreateRequestDTO;
import api.system.feriaflow.dto.request.UsuarioUpdateRequestDTO;
import api.system.feriaflow.dto.response.PageResponse;
import api.system.feriaflow.dto.response.SaldoFeriasResponseDTO;
import api.system.feriaflow.dto.response.UsuarioResponseDTO;
import api.system.feriaflow.model.enums.Perfil;
import api.system.feriaflow.security.UsuarioPrincipal;
import api.system.feriaflow.service.FeriasService;
import api.system.feriaflow.service.SessaoService;
import api.system.feriaflow.service.UsuarioService;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/usuarios")
@PreAuthorize("hasRole('ADMIN')")
public class UsuarioController {

    private final UsuarioService usuarioService;
    private final FeriasService feriasService;
    private final SessaoService sessaoService;

    public UsuarioController(UsuarioService usuarioService, FeriasService feriasService,
            SessaoService sessaoService) {
        this.usuarioService = usuarioService;
        this.feriasService = feriasService;
        this.sessaoService = sessaoService;
    }

    @PostMapping
    public ResponseEntity<UsuarioResponseDTO> criar(@AuthenticationPrincipal UsuarioPrincipal ator,
            @Valid @RequestBody UsuarioCreateRequestDTO dto) {
        UsuarioResponseDTO criado = usuarioService.criar(ator, dto);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}")
                .buildAndExpand(criado.id()).toUri();
        return ResponseEntity.created(location).body(criado);
    }

    @GetMapping
    public ResponseEntity<PageResponse<UsuarioResponseDTO>> listar(
            @RequestParam(required = false) String busca,
            @RequestParam(required = false) Long setorId,
            @RequestParam(required = false) Perfil perfil,
            @RequestParam(required = false) Boolean ativo,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(usuarioService.listar(busca, setorId, perfil, ativo, page, size));
    }

    @GetMapping("/{id}")
    public ResponseEntity<UsuarioResponseDTO> buscarPorId(@PathVariable Long id) {
        return ResponseEntity.ok(usuarioService.buscarPorId(id));
    }

    @PutMapping("/{id}")
    public ResponseEntity<UsuarioResponseDTO> atualizar(@PathVariable Long id,
            @Valid @RequestBody UsuarioUpdateRequestDTO dto, @AuthenticationPrincipal UsuarioPrincipal ator) {
        UsuarioResponseDTO atualizado = usuarioService.atualizar(ator, id, dto);
        if (!Boolean.TRUE.equals(atualizado.ativo())) {
            sessaoService.revogarTodas(id); // desativado: perde todas as sessões renováveis
        }
        return ResponseEntity.ok(atualizado);
    }

    @PutMapping("/{id}/senha")
    public ResponseEntity<Void> redefinirSenha(@AuthenticationPrincipal UsuarioPrincipal ator,
            @PathVariable Long id, @Valid @RequestBody RedefinirSenhaRequestDTO dto) {
        usuarioService.redefinirSenha(ator, id, dto);
        sessaoService.revogarTodas(id); // senha redefinida pelo RH: todas as sessões da pessoa caem
        return ResponseEntity.noContent().build();
    }

    /** Saldo de férias (CLT) de um colaborador, para o RH. */
    @GetMapping("/{id}/saldo")
    public ResponseEntity<SaldoFeriasResponseDTO> saldo(@PathVariable Long id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate referencia) {
        return ResponseEntity.ok(feriasService.saldoDe(id, referencia));
    }
}
