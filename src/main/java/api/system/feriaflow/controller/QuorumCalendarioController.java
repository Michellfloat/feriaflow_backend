package api.system.feriaflow.controller;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import api.system.feriaflow.dto.response.CalendarioQuorumDTO;
import api.system.feriaflow.security.UsuarioPrincipal;
import api.system.feriaflow.service.QuorumSetorService;

@RestController
@RequestMapping("/api/setores")
public class QuorumCalendarioController {

    private final QuorumSetorService quorumService;

    public QuorumCalendarioController(QuorumSetorService quorumService) {
        this.quorumService = quorumService;
    }

    @GetMapping("/{setorId}/calendario/quorum")
    public ResponseEntity<CalendarioQuorumDTO> calendarioQuorum(
            @AuthenticationPrincipal UsuarioPrincipal usuario,
            @PathVariable Long setorId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim) {
        return ResponseEntity.ok(quorumService.calendarioQuorum(usuario, setorId, inicio, fim));
    }
}