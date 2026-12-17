package api.system.feriaflow.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import api.system.feriaflow.dto.request.AtualizarQuorumSetorRequestDTO;
import api.system.feriaflow.dto.request.CancelarSubstituicaoRequestDTO;
import api.system.feriaflow.dto.request.DesignarSubstitutoRequestDTO;
import api.system.feriaflow.dto.response.PainelRodizioSetorDTO;
import api.system.feriaflow.dto.response.QuorumCargoDTO;
import api.system.feriaflow.dto.response.SetorResumoDTO;
import api.system.feriaflow.dto.response.SubstituicaoRodizioResponseDTO;
import api.system.feriaflow.security.UsuarioPrincipal;
import api.system.feriaflow.service.EscalaRodizioService;
import api.system.feriaflow.service.QuorumSetorService;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/rodizio")
public class EscalaRodizioController {

    private final EscalaRodizioService rodizioService;
    private final QuorumSetorService quorumService;

    public EscalaRodizioController(EscalaRodizioService rodizioService, QuorumSetorService quorumService) {
        this.rodizioService = rodizioService;
        this.quorumService = quorumService;
    }

    @GetMapping("/setores-disponiveis")
    public ResponseEntity<List<SetorResumoDTO>> listarSetoresDisponiveis(
            @AuthenticationPrincipal UsuarioPrincipal principal) {
        return ResponseEntity.ok(rodizioService.listarSetoresDisponiveis(principal));
    }

    @GetMapping("/setores/{setorId}")
    public ResponseEntity<PainelRodizioSetorDTO> painelDoSetor(@AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long setorId) {
        return ResponseEntity.ok(rodizioService.painelDoSetor(principal, setorId));
    }

    @GetMapping("/setores/{setorId}/quorum")
    public ResponseEntity<List<QuorumCargoDTO>> listarQuorum(@AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long setorId) {
        rodizioService.exigirVisualizacaoDoSetor(principal, setorId);
        return ResponseEntity.ok(quorumService.listarDoSetor(setorId));
    }

    @PutMapping("/setores/{setorId}/quorum")
    public ResponseEntity<List<QuorumCargoDTO>> atualizarQuorum(@AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long setorId, @Valid @RequestBody AtualizarQuorumSetorRequestDTO dto) {
        return ResponseEntity.ok(quorumService.atualizar(principal, setorId, dto));
    }

    @PostMapping("/setores/{setorId}/designar")
    public ResponseEntity<SubstituicaoRodizioResponseDTO> designar(@AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long setorId, @Valid @RequestBody DesignarSubstitutoRequestDTO dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(rodizioService.designar(principal, setorId, dto));
    }

    @PostMapping("/{substituicaoId}/cancelar")
    public ResponseEntity<SubstituicaoRodizioResponseDTO> cancelar(@AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long substituicaoId, @Valid @RequestBody CancelarSubstituicaoRequestDTO dto) {
        return ResponseEntity.ok(rodizioService.cancelar(principal, substituicaoId, dto));
    }
}