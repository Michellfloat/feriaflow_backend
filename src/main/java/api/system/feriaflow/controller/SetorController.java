package api.system.feriaflow.controller;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import api.system.feriaflow.dto.request.GestorSetorRequestDTO;
import api.system.feriaflow.dto.request.LimiteSetorRequestDTO;
import api.system.feriaflow.dto.request.SetorRequestDTO;
import api.system.feriaflow.dto.response.CalendarioSetorResponseDTO;
import api.system.feriaflow.dto.response.MembroResponseDTO;
import api.system.feriaflow.dto.response.SetorResponseDTO;
import api.system.feriaflow.security.UsuarioPrincipal;
import api.system.feriaflow.service.CalendarioIcsService;
import api.system.feriaflow.service.FeriasService;
import api.system.feriaflow.service.SetorService;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/setores")
public class SetorController {

    private final SetorService setorService;
    private final FeriasService feriasService;
    private final CalendarioIcsService icsService;

    public SetorController(SetorService setorService, FeriasService feriasService,
            CalendarioIcsService icsService) {
        this.setorService = setorService;
        this.feriasService = feriasService;
        this.icsService = icsService;
    }

    // ---- ADMIN

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<SetorResponseDTO> criar(@AuthenticationPrincipal UsuarioPrincipal ator,
            @Valid @RequestBody SetorRequestDTO dto) {
        SetorResponseDTO criado = setorService.criar(ator, dto);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}")
                .buildAndExpand(criado.id()).toUri();
        return ResponseEntity.created(location).body(criado);
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<SetorResponseDTO>> listarTodos() {
        return ResponseEntity.ok(setorService.listarTodos());
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<SetorResponseDTO> atualizar(@AuthenticationPrincipal UsuarioPrincipal ator,
            @PathVariable Long id, @Valid @RequestBody SetorRequestDTO dto) {
        return ResponseEntity.ok(setorService.atualizar(ator, id, dto));
    }

    @PutMapping("/{id}/gestor")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<SetorResponseDTO> definirGestor(@AuthenticationPrincipal UsuarioPrincipal ator,
            @PathVariable Long id, @Valid @RequestBody GestorSetorRequestDTO dto) {
        return ResponseEntity.ok(setorService.definirGestor(ator, id, dto));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> excluir(@AuthenticationPrincipal UsuarioPrincipal ator, @PathVariable Long id) {
        setorService.excluir(ator, id);
        return ResponseEntity.noContent().build();
    }

    // ---- Qualquer usuário autenticado (a regra fina fica no service)

    @GetMapping("/meus")
    public ResponseEntity<List<SetorResponseDTO>> meus(@AuthenticationPrincipal UsuarioPrincipal usuario) {
        return ResponseEntity.ok(setorService.listarMeus(usuario));
    }

    /** Setores que o usuário gere (gestor ou substituto vigente). O front usa para exibir a área de gestão. */
    @GetMapping("/geridos")
    public ResponseEntity<List<SetorResponseDTO>> geridos(@AuthenticationPrincipal UsuarioPrincipal usuario) {
        return ResponseEntity.ok(setorService.listarGeridos(usuario));
    }

    /** Integrantes ativos do setor (para escolher substituto e montar a equipe na timeline). */
    @GetMapping("/{id}/membros")
    public ResponseEntity<List<MembroResponseDTO>> membros(@AuthenticationPrincipal UsuarioPrincipal usuario,
            @PathVariable Long id) {
        return ResponseEntity.ok(setorService.listarMembros(usuario, id));
    }

    @GetMapping("/{id}")
    public ResponseEntity<SetorResponseDTO> buscarPorId(@AuthenticationPrincipal UsuarioPrincipal usuario,
            @PathVariable Long id) {
        return ResponseEntity.ok(setorService.buscarPorId(usuario, id));
    }

    // ---- GESTOR do setor (ou ADMIN)

    @PatchMapping("/{id}/limite")
    public ResponseEntity<SetorResponseDTO> alterarLimite(@AuthenticationPrincipal UsuarioPrincipal usuario,
            @PathVariable Long id, @Valid @RequestBody LimiteSetorRequestDTO dto) {
        return ResponseEntity.ok(setorService.alterarLimite(usuario, id, dto));
    }

    /** Dados da timeline/Gantt: férias pendentes+aprovadas do período e ocupação dia a dia. */
    @GetMapping("/{id}/calendario")
    public ResponseEntity<CalendarioSetorResponseDTO> calendario(@AuthenticationPrincipal UsuarioPrincipal usuario,
            @PathVariable Long id,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim) {
        return ResponseEntity.ok(feriasService.calendarioDoSetor(usuario, id, inicio, fim));
    }

    /** Férias aprovadas da equipe em .ics, para bloquear a agenda no Google Calendar/Outlook. */
    @GetMapping("/{id}/calendario.ics")
    public ResponseEntity<byte[]> calendarioIcs(@AuthenticationPrincipal UsuarioPrincipal usuario,
            @PathVariable Long id,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim) {
        return IcsResponses.de(icsService.doSetor(usuario, id, inicio, fim));
    }
}
