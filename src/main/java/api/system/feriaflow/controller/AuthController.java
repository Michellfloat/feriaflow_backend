package api.system.feriaflow.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import api.system.feriaflow.dto.request.AlterarSenhaRequestDTO;
import api.system.feriaflow.dto.request.FotoRequestDTO;
import api.system.feriaflow.dto.request.LoginRequestDTO;
import api.system.feriaflow.dto.request.PerfilUpdateRequestDTO;
import api.system.feriaflow.dto.request.RegistroRequestDTO;
import api.system.feriaflow.dto.response.AuthConfigResponseDTO;
import api.system.feriaflow.dto.response.LoginResponseDTO;
import api.system.feriaflow.dto.response.UsuarioResponseDTO;
import api.system.feriaflow.security.UsuarioPrincipal;
import api.system.feriaflow.service.AuthService;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    /** PÃºblico: o front decide se mostra o link "Criar conta". */
    @GetMapping("/config")
    public ResponseEntity<AuthConfigResponseDTO> config() {
        return ResponseEntity.ok(authService.config());
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponseDTO> login(@Valid @RequestBody LoginRequestDTO dto) {
        return ResponseEntity.ok(authService.login(dto));
    }

    @PostMapping("/registrar")
    public ResponseEntity<LoginResponseDTO> registrar(@Valid @RequestBody RegistroRequestDTO dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.registrar(dto));
    }

    @GetMapping("/me")
    public ResponseEntity<UsuarioResponseDTO> me(@AuthenticationPrincipal UsuarioPrincipal usuario) {
        return ResponseEntity.ok(authService.me(usuario.id()));
    }

    @PutMapping("/me")
    public ResponseEntity<UsuarioResponseDTO> atualizarPerfil(@AuthenticationPrincipal UsuarioPrincipal usuario,
            @Valid @RequestBody PerfilUpdateRequestDTO dto) {
        return ResponseEntity.ok(authService.atualizarPerfil(usuario.id(), dto));
    }

    @PutMapping("/me/foto")
    public ResponseEntity<UsuarioResponseDTO> definirFoto(@AuthenticationPrincipal UsuarioPrincipal usuario,
            @Valid @RequestBody FotoRequestDTO dto) {
        return ResponseEntity.ok(authService.definirFoto(usuario.id(), dto.foto()));
    }

    @DeleteMapping("/me/foto")
    public ResponseEntity<UsuarioResponseDTO> removerFoto(@AuthenticationPrincipal UsuarioPrincipal usuario) {
        return ResponseEntity.ok(authService.removerFoto(usuario.id()));
    }

    @PostMapping("/alterar-senha")
    public ResponseEntity<Void> alterarSenha(@AuthenticationPrincipal UsuarioPrincipal usuario,
            @Valid @RequestBody AlterarSenhaRequestDTO dto) {
        authService.alterarSenha(usuario.id(), dto);
        return ResponseEntity.noContent().build();
    }
}