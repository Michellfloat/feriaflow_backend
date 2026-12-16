package api.system.feriaflow.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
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
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import api.system.feriaflow.PropsTeste;
import api.system.feriaflow.dto.request.RecuperarSenhaConfirmarRequestDTO;
import api.system.feriaflow.exception.BusinessException;
import api.system.feriaflow.model.TokenRecuperacaoSenha;
import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.model.enums.Perfil;
import api.system.feriaflow.notificacao.EmailCanal;
import api.system.feriaflow.repository.TokenRecuperacaoSenhaRepository;
import api.system.feriaflow.repository.UsuarioRepository;

@ExtendWith(MockitoExtension.class)
class RecuperacaoSenhaServiceTest {

    @Mock UsuarioRepository usuarioRepository;
    @Mock TokenRecuperacaoSenhaRepository tokenRepository;
    @Mock EmailCanal emailCanal;
    @Mock AuditoriaService auditoria;

    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-16T14:00:00Z"), ZoneOffset.UTC);
    private RecuperacaoSenhaService service;

    @BeforeEach
    void setUp() {
        service = new RecuperacaoSenhaService(usuarioRepository, tokenRepository, encoder, emailCanal,
                PropsTeste.comRegistroPublico(false), auditoria, clock);
    }

    @Test
    void solicitarGeraHashSha256EEnviaLinkPorEmail() {
        Usuario u = Usuario.builder().id(10L).nome("Carlos").email("carlos@empresa.com")
                .senhaHash(encoder.encode("Antiga@123")).perfil(Perfil.COLABORADOR).ativo(true).build();
        when(usuarioRepository.findByEmailComSetor("carlos@empresa.com")).thenReturn(Optional.of(u));
        when(emailCanal.enviarDireto(any(), any(), any(), any())).thenReturn(true);

        service.solicitar(" CARLOS@empresa.com ");

        verify(tokenRepository).invalidarAbertosDoUsuario(eq(10L), any());
        ArgumentCaptor<TokenRecuperacaoSenha> captor = ArgumentCaptor.forClass(TokenRecuperacaoSenha.class);
        verify(tokenRepository).save(captor.capture());
        assertThat(captor.getValue().getTokenHash()).hasSize(64);
        verify(emailCanal).enviarDireto(eq("carlos@empresa.com"), eq("Carlos"), any(),
                contains("/redefinir-senha?token="));
    }

    @Test
    void confirmarTokenValidoAtualizaSenhaELiberaPrimeiroAcesso() {
        Usuario u = Usuario.builder().id(10L).nome("Carlos").email("carlos@empresa.com")
                .senhaHash(encoder.encode("Antiga@123")).perfil(Perfil.COLABORADOR).ativo(true)
                .deveTrocarSenha(true).build();
        String tokenClaro = "token-secreto-de-teste";
        TokenRecuperacaoSenha registro = TokenRecuperacaoSenha.builder()
                .id(1L).usuario(u).tokenHash(RecuperacaoSenhaService.sha256(tokenClaro))
                .expiraEm(LocalDateTime.now(clock).plusMinutes(15))
                .criadoEm(LocalDateTime.now(clock).minusMinutes(5)).build();
        when(tokenRepository.findByTokenHashComUsuario(RecuperacaoSenhaService.sha256(tokenClaro)))
                .thenReturn(Optional.of(registro));

        Long usuarioId = service.confirmar(
                new RecuperarSenhaConfirmarRequestDTO(tokenClaro, "NovaForte@2026", "NovaForte@2026"));

        assertThat(usuarioId).isEqualTo(10L);
        assertThat(registro.getUsadoEm()).isNotNull();
        assertThat(u.getDeveTrocarSenha()).isFalse();
        assertThat(encoder.matches("NovaForte@2026", u.getSenhaHash())).isTrue();
    }

    @Test
    void confirmarRecusaTokenExpirado() {
        Usuario u = Usuario.builder().id(10L).nome("Carlos").email("carlos@empresa.com")
                .senhaHash("hash").perfil(Perfil.COLABORADOR).ativo(true).build();
        TokenRecuperacaoSenha expirado = TokenRecuperacaoSenha.builder()
                .id(2L).usuario(u).tokenHash(RecuperacaoSenhaService.sha256("expirado"))
                .expiraEm(LocalDateTime.now(clock).minusMinutes(1))
                .criadoEm(LocalDateTime.now(clock).minusMinutes(31)).build();
        when(tokenRepository.findByTokenHashComUsuario(RecuperacaoSenhaService.sha256("expirado")))
                .thenReturn(Optional.of(expirado));

        assertThatThrownBy(() -> service.confirmar(
                new RecuperarSenhaConfirmarRequestDTO("expirado", "NovaForte@2026", "NovaForte@2026")))
                .isInstanceOf(BusinessException.class);
    }
}