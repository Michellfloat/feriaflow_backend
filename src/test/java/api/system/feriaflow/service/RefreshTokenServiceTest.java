package api.system.feriaflow.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import api.system.feriaflow.config.AppProperties;
import api.system.feriaflow.exception.SessaoInvalidaException;
import api.system.feriaflow.model.RefreshToken;
import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.model.enums.AcaoAuditoria;
import api.system.feriaflow.repository.RefreshTokenRepository;
import api.system.feriaflow.repository.UsuarioRepository;
import api.system.feriaflow.security.TokensOpacos;

@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceTest {

    private static final Instant INSTANTE_FIXO = Instant.parse("2026-12-07T15:00:00Z");
    private static final LocalDateTime AGORA = LocalDateTime.ofInstant(INSTANTE_FIXO, ZoneOffset.UTC);

    @Mock
    private RefreshTokenRepository repository;

    @Mock
    private UsuarioRepository usuarioRepository;

    @Mock
    private AuditoriaService auditoria;

    @Mock
    private AppProperties props;

    private RefreshTokenService service;

    @BeforeEach
    void setUp() {
        lenient().when(props.refresh()).thenReturn(new AppProperties.Refresh("ff_refresh", true, "Strict", 12, 30, 10));
        service = new RefreshTokenService(repository, usuarioRepository, auditoria, props,
                Clock.fixed(INSTANTE_FIXO, ZoneOffset.UTC));
    }

    @Test
    void emitirSessaoPadraoGravaHashEExpiracaoEmHoras() {
        RefreshTokenService.Emitido emitido = service.emitir(10L, false, "Mozilla/5.0");

        assertFalse(emitido.persistente());
        assertEquals(AGORA.plusHours(12), emitido.expiraEm());

        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(repository).save(captor.capture());

        RefreshToken salvo = captor.getValue();
        assertEquals(10L, salvo.getUsuarioId());
        assertEquals(TokensOpacos.hash(emitido.token()), salvo.getTokenHash());
        assertNotEquals(emitido.token(), salvo.getTokenHash());
        assertNotNull(salvo.getFamiliaId());
        assertNull(salvo.getUsadoEm());
    }

    @Test
    void emitirManterConectadoDefineDiasETruncaUserAgent() {
        String agentLongo = "A".repeat(260);
        RefreshTokenService.Emitido emitido = service.emitir(10L, true, agentLongo);

        assertTrue(emitido.persistente());
        assertEquals(AGORA.plusDays(30), emitido.expiraEm());

        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(repository).save(captor.capture());
        assertEquals(200, captor.getValue().getUserAgent().length());
    }

    @Test
    void rotacionarValidoMarcaUsadoEEmiteNovoNaMesmaFamilia() {
        String claro = "token-valido-123";
        RefreshToken atual = RefreshToken.builder()
                .usuarioId(7L)
                .tokenHash(TokensOpacos.hash(claro))
                .familiaId("fam-abc")
                .persistente(true)
                .expiraEm(AGORA.plusDays(5))
                .userAgent("Browser")
                .build();

        Usuario usuario = new Usuario();
        usuario.setId(7L);
        usuario.setAtivo(true);

        when(repository.findByTokenHashComLock(TokensOpacos.hash(claro))).thenReturn(Optional.of(atual));
        when(usuarioRepository.findByIdComSetor(7L)).thenReturn(Optional.of(usuario));

        RefreshTokenService.Rotacionado rot = service.rotacionar(claro);

        assertEquals(AGORA, atual.getUsadoEm());
        assertEquals(usuario, rot.usuario());
        assertNotNull(rot.novo());
        assertEquals(AGORA.plusDays(5), rot.novo().expiraEm());

        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(repository).save(captor.capture());
        assertEquals("fam-abc", captor.getValue().getFamiliaId());
    }

    @Test
    void rotacionarDentroDaJanelaDeGracaToleraCorridaEntreAbas() {
        String claro = "token-corrida";
        RefreshToken atual = RefreshToken.builder()
                .usuarioId(7L)
                .tokenHash(TokensOpacos.hash(claro))
                .familiaId("fam-abc")
                .expiraEm(AGORA.plusHours(4))
                .usadoEm(AGORA.minusSeconds(5))
                .build();

        Usuario usuario = new Usuario();
        usuario.setId(7L);
        usuario.setAtivo(true);

        when(repository.findByTokenHashComLock(TokensOpacos.hash(claro))).thenReturn(Optional.of(atual));
        when(usuarioRepository.findByIdComSetor(7L)).thenReturn(Optional.of(usuario));

        RefreshTokenService.Rotacionado rot = service.rotacionar(claro);

        assertEquals(usuario, rot.usuario());
        assertNull(rot.novo());
        verify(repository, never()).revogarFamilia(any(), any());
        verify(repository, never()).save(any());
    }

    @Test
    void rotacionarForaDaJanelaDeGracaRevogaFamiliaEAuditaReuso() {
        String claro = "token-reutilizado";
        RefreshToken atual = RefreshToken.builder()
                .usuarioId(7L)
                .tokenHash(TokensOpacos.hash(claro))
                .familiaId("fam-comprometida")
                .expiraEm(AGORA.plusHours(4))
                .usadoEm(AGORA.minusSeconds(11))
                .build();

        when(repository.findByTokenHashComLock(TokensOpacos.hash(claro))).thenReturn(Optional.of(atual));

        assertThrows(SessaoInvalidaException.class, () -> service.rotacionar(claro));

        verify(repository).revogarFamilia("fam-comprometida", AGORA);
        verify(auditoria).registrar(isNull(), eq(AcaoAuditoria.TOKEN_REUTILIZADO), eq("Sessao"), eq(7L), isNull(), any());
    }

    @Test
    void rotacionarComUsuarioInativoRevogaFamiliaELancaExcecao() {
        String claro = "token-usuario-desativado";
        RefreshToken atual = RefreshToken.builder()
                .usuarioId(9L)
                .tokenHash(TokensOpacos.hash(claro))
                .familiaId("fam-inativo")
                .expiraEm(AGORA.plusHours(4))
                .build();

        Usuario inativo = new Usuario();
        inativo.setId(9L);
        inativo.setAtivo(false);

        when(repository.findByTokenHashComLock(TokensOpacos.hash(claro))).thenReturn(Optional.of(atual));
        when(usuarioRepository.findByIdComSetor(9L)).thenReturn(Optional.of(inativo));

        assertThrows(SessaoInvalidaException.class, () -> service.rotacionar(claro));
        verify(repository).revogarFamilia("fam-inativo", AGORA);
    }

    @Test
    void revogarOutrasPreservaFamiliaAtual() {
        String atualClaro = "token-sessao-atual";
        RefreshToken atual = RefreshToken.builder()
                .usuarioId(5L)
                .tokenHash(TokensOpacos.hash(atualClaro))
                .familiaId("fam-atual")
                .build();

        when(repository.findByTokenHash(TokensOpacos.hash(atualClaro))).thenReturn(Optional.of(atual));

        service.revogarOutras(5L, atualClaro);

        verify(repository).revogarOutrasFamilias(5L, "fam-atual", AGORA);
        verify(repository, never()).revogarTodosDoUsuario(any(), any());
    }
}