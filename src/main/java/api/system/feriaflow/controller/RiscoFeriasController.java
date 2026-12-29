package api.system.feriaflow.controller;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import api.system.feriaflow.dto.response.RiscoFeriasDTO;
import api.system.feriaflow.security.UsuarioPrincipal;
import api.system.feriaflow.service.RiscoFeriasService;

@RestController
@RequestMapping("/api/ferias")
public class RiscoFeriasController {

    private final RiscoFeriasService service;

    public RiscoFeriasController(RiscoFeriasService service) {
        this.service = service;
    }

    @GetMapping("/risco-vencimento")
    public ResponseEntity<RiscoFeriasDTO> riscoVencimento(
            @AuthenticationPrincipal UsuarioPrincipal usuario,
            @RequestParam(required = false) Long setorId,
            @RequestParam(defaultValue = "90") int diasLimite,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate referencia) {
        return ResponseEntity.ok(service.consultar(usuario, setorId, diasLimite, referencia));
    }
}