package api.system.feriaflow.controller;

import org.springframework.beans.factory.annotation.Autowired;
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
import api.system.feriaflow.dto.request.EsqueciSenhaRequestDTO;
import api.system.feriaflow.dto.request.FotoRequestDTO;
import api.system.feriaflow.dto.request.LoginRequestDTO;
import api.system.feriaflow.dto.request.PerfilUpdateRequestDTO;
import api.system.feriaflow.dto.request.PrimeiroAcessoRequestDTO;
import api.system.feriaflow.dto.request.RecuperarSenhaConfirmarRequestDTO;
import api.system.feriaflow.dto.request.RegistroRequestDTO;
import api.system.feriaflow.dto.response.AuthConfigResponseDTO;
import api.system.feriaflow.dto.response.LoginResponseDTO;
import api.system.feriaflow.dto.response.MensagemResponseDTO;
import api.system.feriaflow.dto.response.UsuarioResponseDTO;
import api.system.feriaflow.exception.SessaoInvalidaException;
import api.system.feriaflow.security.OrigemConfiavel;
import api.system.feriaflow.security.RefreshCookieFactory;
import api.system.feriaflow.security.UsuarioPrincipal;
import api.system.feriaflow.service.AuthService;
import api.system.feriaflow.service.RecuperacaoSenhaService;
import api.system.feriaflow.service.RefreshTokenService;
import api.system.feriaflow.service.SessaoService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final SessaoService sessaoService;
    private final RefreshCookieFactory cookies;
    private final OrigemConfiavel origemConfiavel;
    private final RecuperacaoSenhaService recuperacaoSenhaService;

    @Autowired
    public AuthController(AuthService authService, SessaoService sessaoService, RefreshCookieFactory cookies,
            OrigemConfiavel origemConfiavel, RecuperacaoSenhaService recuperacaoSenhaService) {
        this.authService = authService;
        this.sessaoService = sessaoService;
        this.cookies = cookies;
        this.origemConfiavel = origemConfiavel;
        this.recuperacaoSenhaService = recuperacaoSenhaService;
    }

    /** Retrocompatibilidade com testes anteriores à V6. */
    public AuthController(AuthService authService, SessaoService sessaoService, RefreshCookieFactory cookies,
            OrigemConfiavel origemConfiavel) {
        this(authService, sessaoService, cookies, origemConfiavel, null);
    }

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

    @PostMapping("/alterar-senha")
    public ResponseEntity<Void> alterarSenha(@AuthenticationPrincipal UsuarioPrincipal usuario,
            @Valid @RequestBody AlterarSenhaRequestDTO dto, HttpServletRequest request) {
        authService.alterarSenha(usuario.id(), dto);
        sessaoService.revogarOutras(usuario.id(), lerCookie(request));
        return ResponseEntity.noContent().build();
    }

    /** Define a senha definitiva no primeiro acesso e encerra sessões de outros dispositivos. */
    @PostMapping("/primeiro-acesso")
    public ResponseEntity<UsuarioResponseDTO> primeiroAcesso(@AuthenticationPrincipal UsuarioPrincipal usuario,
            @Valid @RequestBody PrimeiroAcessoRequestDTO dto, HttpServletRequest request) {
        UsuarioResponseDTO atualizado = authService.concluirPrimeiroAcesso(usuario.id(), dto);
        sessaoService.revogarOutras(usuario.id(), lerCookie(request));
        return ResponseEntity.ok(atualizado);
    }

    /** Público: solicita link de recuperação de senha por e-mail (resposta neutra anti-enumeração). */
    @PostMapping("/esqueci-senha")
    public ResponseEntity<MensagemResponseDTO> esqueciSenha(@Valid @RequestBody EsqueciSenhaRequestDTO dto) {
        if (recuperacaoSenhaService != null) {
            recuperacaoSenhaService.solicitar(dto.email());
        }
        return ResponseEntity.ok(new MensagemResponseDTO(
                "Se o e-mail informado estiver cadastrado e ativo, você receberá as instruções para redefinir sua senha."));
    }

    /** Público: valida o token de recuperação de uso único, define a nova senha e encerra sessões antigas. */
    @PostMapping("/redefinir-senha")
    public ResponseEntity<MensagemResponseDTO> redefinirSenha(
            @Valid @RequestBody RecuperarSenhaConfirmarRequestDTO dto) {
        if (recuperacaoSenhaService == null) {
            throw new IllegalStateException("RecuperacaoSenhaService não configurado.");
        }
        Long usuarioId = recuperacaoSenhaService.confirmar(dto);
        sessaoService.revogarTodas(usuarioId);
        return ResponseEntity.ok(new MensagemResponseDTO(
                "Senha redefinida com sucesso. Faça login com a nova senha."));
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