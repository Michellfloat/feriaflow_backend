package api.system.feriaflow.controller;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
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
import api.system.feriaflow.exception.SessaoInvalidaException;
import api.system.feriaflow.security.OrigemConfiavel;
import api.system.feriaflow.security.RefreshCookieFactory;
import api.system.feriaflow.security.UsuarioPrincipal;
import api.system.feriaflow.service.AuthService;
import api.system.feriaflow.service.RefreshTokenService;
import api.system.feriaflow.service.SessaoService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/**
 * Autenticação. O access token (JWT, curto) vai no corpo da resposta e o front o guarda SÓ em memória; o refresh
 * token (opaco, rotativo) vai em cookie HttpOnly, fora do alcance de JavaScript.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final SessaoService sessaoService;
    private final RefreshCookieFactory cookies;
    private final OrigemConfiavel origemConfiavel;

    public AuthController(AuthService authService, SessaoService sessaoService, RefreshCookieFactory cookies,
            OrigemConfiavel origemConfiavel) {
        this.authService = authService;
        this.sessaoService = sessaoService;
        this.cookies = cookies;
        this.origemConfiavel = origemConfiavel;
    }

    /** Público: o front decide se mostra o link "Criar conta". */
    @GetMapping("/config")
    public ResponseEntity<AuthConfigResponseDTO> config() {
        return ResponseEntity.ok(authService.config());
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponseDTO> login(@Valid @RequestBody LoginRequestDTO dto, HttpServletRequest request) {
        LoginResponseDTO resposta = authService.login(dto);
        RefreshTokenService.Emitido refresh = sessaoService.abrir(resposta.usuario().id(),
                Boolean.TRUE.equals(dto.lembrar()), request.getHeader(HttpHeaders.USER_AGENT));
        return comCookie(ResponseEntity.ok(), refresh).body(resposta);
    }

    @PostMapping("/registrar")
    public ResponseEntity<LoginResponseDTO> registrar(@Valid @RequestBody RegistroRequestDTO dto,
            HttpServletRequest request) {
        LoginResponseDTO resposta = authService.registrar(dto);
        RefreshTokenService.Emitido refresh = sessaoService.abrir(resposta.usuario().id(), false,
                request.getHeader(HttpHeaders.USER_AGENT));
        return comCookie(ResponseEntity.status(HttpStatus.CREATED), refresh).body(resposta);
    }

    /**
     * Troca o refresh token (cookie) por um novo access token e um novo cookie. Também é como o front restaura a
     * sessão ao recarregar a página, já que o access token não é guardado em lugar nenhum.
     */
    @PostMapping("/refresh")
    public ResponseEntity<?> refresh(HttpServletRequest request) {
        origemConfiavel.exigir(request);
        try {
            SessaoService.Resultado r = sessaoService.renovar(lerCookie(request));
            return comCookie(ResponseEntity.ok(), r.refresh()).body(r.resposta());
        } catch (SessaoInvalidaException e) {
            ProblemDetail problema = ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, e.getMessage());
            problema.setProperty("codigo", "SESSAO_INVALIDA");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .header(HttpHeaders.SET_COOKIE, cookies.limpar().toString()).body(problema);
        }
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        origemConfiavel.exigir(request);
        sessaoService.encerrar(lerCookie(request));
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookies.limpar().toString()).build();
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

    /** Troca a senha e encerra as sessões dos OUTROS dispositivos (a atual continua). */
    @PostMapping("/alterar-senha")
    public ResponseEntity<Void> alterarSenha(@AuthenticationPrincipal UsuarioPrincipal usuario,
            @Valid @RequestBody AlterarSenhaRequestDTO dto, HttpServletRequest request) {
        authService.alterarSenha(usuario.id(), dto);
        sessaoService.revogarOutras(usuario.id(), lerCookie(request));
        return ResponseEntity.noContent().build();
    }

    private ResponseEntity.BodyBuilder comCookie(ResponseEntity.BodyBuilder builder,
            RefreshTokenService.Emitido refresh) {
        if (refresh != null) {
            builder.header(HttpHeaders.SET_COOKIE, cookies.criar(refresh).toString());
        }
        return builder;
    }

    private String lerCookie(HttpServletRequest request) {
        Cookie[] todos = request.getCookies();
        if (todos == null) {
            return null;
        }
        for (Cookie c : todos) {
            if (cookies.nome().equals(c.getName())) {
                return c.getValue();
            }
        }
        return null;
    }
}