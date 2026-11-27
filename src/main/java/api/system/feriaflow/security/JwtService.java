package api.system.feriaflow.security;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import org.springframework.stereotype.Service;

import com.auth0.jwt.JWT;
import com.auth0.jwt.JWTVerifier;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTVerificationException;

import api.system.feriaflow.config.AppProperties;
import api.system.feriaflow.model.Usuario;

@Service
public class JwtService {

    public record TokenEmitido(String valor, Instant expiraEm) {
    }

    private final Algorithm algorithm;
    private final JWTVerifier verifier;
    private final String issuer;
    private final Duration validade;
    private final Clock clock;

    public JwtService(AppProperties props, Clock clock) {
        String secret = props.jwt().secret();
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException(
                    "Segredo JWT ausente ou curto demais: defina JWT_SECRET (app.jwt.secret) com ao menos 32 caracteres.");
        }
        this.algorithm = Algorithm.HMAC256(secret);
        this.issuer = props.jwt().issuer();
        this.validade = Duration.ofMinutes(props.jwt().expirationMinutes());
        this.verifier = JWT.require(algorithm).withIssuer(issuer).build();
        this.clock = clock;
    }

    public TokenEmitido gerar(Usuario usuario) {
        Instant agora = clock.instant();
        Instant expira = agora.plus(validade);
        String token = JWT.create()
                .withIssuer(issuer)
                .withSubject(String.valueOf(usuario.getId()))
                .withClaim("perfil", usuario.getPerfil().name())
                .withIssuedAt(agora)
                .withExpiresAt(expira)
                .sign(algorithm);
        return new TokenEmitido(token, expira);
    }

    /** Devolve o id do usuário se o token for íntegro e não expirado; vazio caso contrário. */
    public Optional<Long> validar(String token) {
        try {
            String subject = verifier.verify(token).getSubject();
            return Optional.of(Long.valueOf(subject));
        } catch (JWTVerificationException | NumberFormatException e) {
            return Optional.empty();
        }
    }
}
