package api.system.feriaflow.service;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import api.system.feriaflow.config.AppProperties;
import api.system.feriaflow.exception.SessaoInvalidaException;
import api.system.feriaflow.model.RefreshToken;
import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.model.enums.AcaoAuditoria;
import api.system.feriaflow.repository.RefreshTokenRepository;
import api.system.feriaflow.repository.UsuarioRepository;
import api.system.feriaflow.security.TokensOpacos;

/**
 * SessÃ£o renovÃ¡vel. O token em claro sÃ³ existe no cookie HttpOnly do navegador; o banco guarda o hash.
 *
 * RotaÃ§Ã£o: cada renovaÃ§Ã£o invalida o token usado e emite outro da mesma "famÃ­lia". Se um token JÃ USADO reaparecer
 * fora da janela de tolerÃ¢ncia, assume-se roubo: a famÃ­lia inteira Ã© revogada (o ladrÃ£o e o dono perdem a sessÃ£o,
 * e o dono simplesmente faz login de novo) e o fato Ã© gravado na auditoria.
 */
@Service
public class RefreshTokenService {

    private static final Logger log = LoggerFactory.getLogger(RefreshTokenService.class);
    private static final int USER_AGENT_MAX = 200;

    /** Token recÃ©m-emitido (em claro, sÃ³ para ir ao cookie) e dados para configurar o cookie. */
    public record Emitido(String token, LocalDateTime expiraEm, boolean persistente) {
    }

    /**
     * Resultado de uma renovaÃ§Ã£o. {@code novo} Ã© nulo quando duas abas renovaram ao mesmo tempo: a outra aba jÃ¡
     * recebeu o cookie novo, entÃ£o esta sÃ³ ganha um access token (nÃ£o se emite outro refresh token).
     */
    public record Rotacionado(Usuario usuario, Emitido novo) {
    }

    private final RefreshTokenRepository repository;
    private final UsuarioRepository usuarioRepository;
    private final AuditoriaService auditoria;
    private final AppProperties props;
    private final Clock clock;

    public RefreshTokenService(RefreshTokenRepository repository, UsuarioRepository usuarioRepository,
            AuditoriaService auditoria, AppProperties props, Clock clock) {
        this.repository = repository;
        this.usuarioRepository = usuarioRepository;
        this.auditoria = auditoria;
        this.props = props;
        this.clock = clock;
    }

    /** Novo login: abre uma famÃ­lia nova. */
    @Transactional
    public Emitido emitir(Long usuarioId, boolean lembrar, String userAgent) {
        LocalDateTime agora = LocalDateTime.now(clock);
        LocalDateTime expira = lembrar
                ? agora.plusDays(props.refresh().ttlLembrarDias())
                : agora.plusHours(props.refresh().ttlSessaoHoras());
        return gravar(usuarioId, UUID.randomUUID().toString(), lembrar, expira, userAgent);
    }

    /**
     * Troca um refresh token por outro. {@code noRollbackFor}: ao detectar reuso a revogaÃ§Ã£o da famÃ­lia e a
     * auditoria precisam ser gravadas MESMO lanÃ§ando a exceÃ§Ã£o.
     */
    @Transactional(noRollbackFor = SessaoInvalidaException.class)
    public Rotacionado rotacionar(String tokenEmClaro) {
        if (tokenEmClaro == null || tokenEmClaro.isBlank()) {
            throw new SessaoInvalidaException("SessÃ£o ausente. FaÃ§a login novamente.");
        }
        LocalDateTime agora = LocalDateTime.now(clock);
        RefreshToken atual = repository.findByTokenHashComLock(TokensOpacos.hash(tokenEmClaro))
                .orElseThrow(() -> new SessaoInvalidaException("SessÃ£o invÃ¡lida. FaÃ§a login novamente."));

        if (atual.getRevogadoEm() != null || !atual.getExpiraEm().isAfter(agora)) {
            throw new SessaoInvalidaException("SessÃ£o expirada. FaÃ§a login novamente.");
        }

        if (atual.getUsadoEm() != null) {
            Duration desdeOUso = Duration.between(atual.getUsadoEm(), agora);
            if (desdeOUso.compareTo(Duration.ofSeconds(props.refresh().graceSegundos())) <= 0) {
                // Corrida legÃ­tima entre abas: o cookie novo jÃ¡ foi entregue Ã  outra requisiÃ§Ã£o.
                return new Rotacionado(usuarioAtivo(atual), null);
            }
            repository.revogarFamilia(atual.getFamiliaId(), agora);
            auditoria.registrar(null, AcaoAuditoria.TOKEN_REUTILIZADO, "Sessao", atual.getUsuarioId(), null,
                    "Token de renovaÃ§Ã£o jÃ¡ utilizado foi apresentado novamente: sessÃ£o encerrada por seguranÃ§a.");
            log.warn("ReutilizaÃ§Ã£o de refresh token detectada (usuÃ¡rio {}): famÃ­lia revogada", atual.getUsuarioId());
            throw new SessaoInvalidaException("SessÃ£o encerrada por seguranÃ§a. FaÃ§a login novamente.");
        }

        Usuario usuario = usuarioAtivo(atual);
        atual.setUsadoEm(agora);
        Emitido novo = gravar(atual.getUsuarioId(), atual.getFamiliaId(), Boolean.TRUE.equals(atual.getPersistente()),
                atual.getExpiraEm(), atual.getUserAgent());
        return new Rotacionado(usuario, novo);
    }

    /** Logout: encerra a sessÃ£o (famÃ­lia) do token informado. Silencioso se o token for desconhecido. */
    @Transactional
    public void revogarFamilia(String tokenEmClaro) {
        if (tokenEmClaro == null || tokenEmClaro.isBlank()) {
            return;
        }
        repository.findByTokenHash(TokensOpacos.hash(tokenEmClaro))
                .ifPresent(t -> repository.revogarFamilia(t.getFamiliaId(), LocalDateTime.now(clock)));
    }

    /** Troca de senha: encerra as sessÃµes em outros dispositivos e mantÃ©m a atual. */
    @Transactional
    public void revogarOutras(Long usuarioId, String tokenAtualEmClaro) {
        LocalDateTime agora = LocalDateTime.now(clock);
        String familiaAtual = tokenAtualEmClaro == null || tokenAtualEmClaro.isBlank() ? null
                : repository.findByTokenHash(TokensOpacos.hash(tokenAtualEmClaro))
                        .filter(t -> t.getUsuarioId().equals(usuarioId)).map(RefreshToken::getFamiliaId).orElse(null);
        if (familiaAtual == null) {
            repository.revogarTodosDoUsuario(usuarioId, agora);
        } else {
            repository.revogarOutrasFamilias(usuarioId, familiaAtual, agora);
        }
    }

    /** RedefiniÃ§Ã£o pelo RH ou desativaÃ§Ã£o: derruba todas as sessÃµes da pessoa. */
    @Transactional
    public void revogarTodas(Long usuarioId) {
        repository.revogarTodosDoUsuario(usuarioId, LocalDateTime.now(clock));
    }

    /** Faxina: tokens vencidos hÃ¡ mais de um dia (mantÃ©m um rastro curto para investigaÃ§Ã£o). */
    @Transactional
    public int limparExpirados() {
        return repository.apagarExpiradosAntes(LocalDateTime.now(clock).minusDays(1));
    }

    // ------------------------------------------------------------------ internos

    private Emitido gravar(Long usuarioId, String familiaId, boolean persistente, LocalDateTime expira,
            String userAgent) {
        String token = TokensOpacos.gerar();
        repository.save(RefreshToken.builder()
                .usuarioId(usuarioId)
                .tokenHash(TokensOpacos.hash(token))
                .familiaId(familiaId)
                .persistente(persistente)
                .expiraEm(expira)
                .userAgent(userAgent == null ? null : userAgent.substring(0, Math.min(userAgent.length(), USER_AGENT_MAX)))
                .build());
        return new Emitido(token, expira, persistente);
    }

    /** Quem foi desativado depois do login nÃ£o renova: a famÃ­lia Ã© revogada. */
    private Usuario usuarioAtivo(RefreshToken token) {
        Usuario usuario = usuarioRepository.findByIdComSetor(token.getUsuarioId()).orElse(null);
        if (usuario == null || !Boolean.TRUE.equals(usuario.getAtivo())) {
            repository.revogarFamilia(token.getFamiliaId(), LocalDateTime.now(clock));
            throw new SessaoInvalidaException("UsuÃ¡rio inativo. Fale com o RH.");
        }
        return usuario;
    }
}