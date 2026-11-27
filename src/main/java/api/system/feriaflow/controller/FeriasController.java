package api.system.feriaflow.controller;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import api.system.feriaflow.dto.request.RejeitarFeriasRequestDTO;
import api.system.feriaflow.dto.request.SolicitarFeriasRequestDTO;
import api.system.feriaflow.dto.response.DisponibilidadeResponseDTO;
import api.system.feriaflow.dto.response.FeriasResponseDTO;
import api.system.feriaflow.dto.response.SaldoFeriasResponseDTO;
import api.system.feriaflow.model.enums.StatusFerias;
import api.system.feriaflow.security.UsuarioPrincipal;
import api.system.feriaflow.service.CalendarioIcsService;
import api.system.feriaflow.service.FeriasService;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/ferias")
public class FeriasController {

    private final FeriasService feriasService;
    private final CalendarioIcsService icsService;

    public FeriasController(FeriasService feriasService, CalendarioIcsService icsService) {
        this.feriasService = feriasService;
        this.icsService = icsService;
    }

    // ---- Do próprio usuário (qualquer perfil vinculado a um setor)

    @PostMapping
    public ResponseEntity<FeriasResponseDTO> solicitar(@AuthenticationPrincipal UsuarioPrincipal usuario,
            @Valid @RequestBody SolicitarFeriasRequestDTO dto) {
        FeriasResponseDTO criada = feriasService.solicitar(usuario, dto);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}")
                .buildAndExpand(criada.id()).toUri();
        return ResponseEntity.created(location).body(criada);
    }

    @GetMapping("/minhas")
    public ResponseEntity<List<FeriasResponseDTO>> minhas(@AuthenticationPrincipal UsuarioPrincipal usuario,
            @RequestParam(required = false) StatusFerias status) {
        return ResponseEntity.ok(feriasService.listarMinhas(usuario, status));
    }

    /** Pré-validação (não cria nada): dias selecionados + se o período seria aceito. */
    @GetMapping("/verificar")
    public ResponseEntity<DisponibilidadeResponseDTO> verificar(@AuthenticationPrincipal UsuarioPrincipal usuario,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim) {
        return ResponseEntity.ok(feriasService.verificarDisponibilidade(usuario, inicio, fim));
    }

    /** Saldo por perÃ­odo aquisitivo (CLT). {@code referencia} opcional: a data de inÃ­cio pretendida. */
    @GetMapping("/saldo")
    public ResponseEntity<SaldoFeriasResponseDTO> saldo(@AuthenticationPrincipal UsuarioPrincipal usuario,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate referencia) {
        return ResponseEntity.ok(feriasService.saldo(usuario, referencia));
    }

    /** Todas as minhas fÃ©rias aprovadas em um .ics. */
    @GetMapping("/minhas.ics")
    public ResponseEntity<byte[]> minhasIcs(@AuthenticationPrincipal UsuarioPrincipal usuario) {
        return IcsResponses.de(icsService.minhasFerias(usuario));
    }

    /** Um pedido aprovado em .ics (dono, gestor do setor ou substituto). */
    @GetMapping("/{id}/ics")
    public ResponseEntity<byte[]> ics(@AuthenticationPrincipal UsuarioPrincipal usuario, @PathVariable Long id) {
        return IcsResponses.de(icsService.deUmPedido(usuario, id));
    }

    @PatchMapping("/{id}/cancelar")
    public ResponseEntity<FeriasResponseDTO> cancelar(@AuthenticationPrincipal UsuarioPrincipal usuario,
            @PathVariable Long id) {
        return ResponseEntity.ok(feriasService.cancelar(usuario, id));
    }

    // ---- Gestor (dos seus setores) / Admin

    @GetMapping("/pendentes")
    public ResponseEntity<List<FeriasResponseDTO>> pendentes(@AuthenticationPrincipal UsuarioPrincipal usuario,
            @RequestParam(required = false) Long setorId) {
        return ResponseEntity.ok(feriasService.listarPendentes(usuario, setorId));
    }

    @PatchMapping("/{id}/aprovar")
    public ResponseEntity<FeriasResponseDTO> aprovar(@AuthenticationPrincipal UsuarioPrincipal usuario,
            @PathVariable Long id) {
        return ResponseEntity.ok(feriasService.aprovar(usuario, id));
    }

    @PatchMapping("/{id}/rejeitar")
    public ResponseEntity<FeriasResponseDTO> rejeitar(@AuthenticationPrincipal UsuarioPrincipal usuario,
            @PathVariable Long id, @Valid @RequestBody RejeitarFeriasRequestDTO dto) {
        return ResponseEntity.ok(feriasService.rejeitar(usuario, id, dto.motivo()));
    }
}
