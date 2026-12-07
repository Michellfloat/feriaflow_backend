package api.system.feriaflow.security;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;

import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import api.system.feriaflow.config.AppProperties;
import api.system.feriaflow.service.RefreshTokenService;

/**
 * Cookie do refresh token: HttpOnly (JavaScript nÃ£o lÃª), Secure (sÃ³ HTTPS), SameSite (nÃ£o vai em requisiÃ§Ã£o de
 * outro site) e Path restrito a /api/auth (nÃ£o acompanha as demais chamadas da API).
 */
@Component
public class RefreshCookieFactory {

    static final String CAMINHO = "/api/auth";

    private final AppProperties.Refresh cfg;
    private final Clock clock;

    public RefreshCookieFactory(AppProperties props, Clock clock) {
        this.cfg = props.refresh();
        this.clock = clock;
    }

    public String nome() {
        return cfg.cookieNome();
    }

    public ResponseCookie criar(RefreshTokenService.Emitido emitido) {
        ResponseCookie.ResponseCookieBuilder b = base(emitido.token());
        if (emitido.persistente()) {
            // "Manter conectado": cookie persistente atÃ© o limite absoluto da sessÃ£o.
            Duration restante = Duration.between(LocalDateTime.now(clock), emitido.expiraEm());
            b.maxAge(restante.isNegative() ? Duration.ZERO : restante);
        }
        // sem maxAge = cookie de sessÃ£o: o navegador o descarta ao fechar
        return b.build();
    }

    public ResponseCookie limpar() {
        return base("").maxAge(Duration.ZERO).build();
    }

    private ResponseCookie.ResponseCookieBuilder base(String valor) {
        return ResponseCookie.from(cfg.cookieNome(), valor)
                .httpOnly(true)
                .secure(cfg.cookieSecure())
                .sameSite(cfg.sameSite())
                .path(CAMINHO);
    }
}