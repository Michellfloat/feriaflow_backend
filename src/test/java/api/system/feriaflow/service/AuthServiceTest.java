package api.system.feriaflow.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import api.system.feriaflow.PropsTeste;
import api.system.feriaflow.dto.request.AlterarSenhaRequestDTO;
import api.system.feriaflow.dto.request.LoginRequestDTO;
import api.system.feriaflow.dto.request.RegistroRequestDTO;
import api.system.feriaflow.dto.response.LoginResponseDTO;
import api.system.feriaflow.exception.BusinessException;
import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.model.enums.AcaoAuditoria;
import api.system.feriaflow.model.enums.Perfil;
import api.system.feriaflow.repository.UsuarioRepository;
import api.system.feriaflow.security.JwtService;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final String PNG_PIXEL = "data:image/png;base64,iVBORw0KGgo=";

    @Mock UsuarioRepository usuarioRepository;
    @Mock JwtService jwtService;
    @Mock AuditoriaService auditoria;

    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private AuthService service;

    @BeforeEach
    void setUp() {
        service = novoServico(true);
    }

    private AuthService novoServico(boolean registroPublico) {
        return new AuthService(usuarioRepository, encoder, jwtService,
                PropsTeste.comRegistroPublico(registroPublico), auditoria);
    }

    private Usuario usuario(boolean ativo) {
        return Usuario.builder().id(1L).nome("Ana").email("ana@x.com").senhaHash(encoder.encode("Forte@12345"))
                .perfil(Perfil.COLABORADOR).ativo(ativo).build();
    }

    // ------------------------------------------------------------ cadastro público

    @Test
    void configInformaSeOCadastroPublicoEstaAberto() {
        assertThat(service.config().registroPublico()).isTrue();
        assertThat(novoServico(false).config().registroPublico()).isFalse();
    }

    @Test
    void cadastroPublicoDesabilitadoRetorna403() {
        service = novoServico(false);

        assertThatThrownBy(() -> service.registrar(new RegistroRequestDTO("Ana", "a@x.com", "Forte@12345",
                "Forte@12345")))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(e.getCodigo()).isEqualTo("REGISTRO_DESABILITADO");
                });
        verify(usuarioRepository, never()).save(any());
    }

    @Test
    void confirmacaoDeSenhaDiferenteEhRecusada() {
        assertThatThrownBy(() -> service.registrar(new RegistroRequestDTO("Ana", "a@x.com", "Forte@12345",
                "Forte@12346")))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCodigo()).isEqualTo("SENHAS_DIFERENTES"));
    }

    @Test
    void emailJaCadastradoEhConflitoSemDistinguirMaiusculas() {
        when(usuarioRepository.existsByEmailIgnoreCase("ana@x.com")).thenReturn(true);

        assertThatThrownBy(() -> service.registrar(new RegistroRequestDTO("Ana", " ANA@x.com ", "Forte@12345",
                "Forte@12345")))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(e.getCodigo()).isEqualTo("EMAIL_DUPLICADO");
                });
    }

    @Test
    void cadastroPublicoCriaSempreColaboradorSemSetorNemAdmissaoComSenhaEmHash() {
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(i -> i.getArgument(0));
        when(jwtService.gerar(any())).thenReturn(new JwtService.TokenEmitido("tok", Instant.now()));

        LoginResponseDTO r = service.registrar(new RegistroRequestDTO("  Ana Souza ", " ANA@Empresa.com ",
                "Forte@12345", "Forte@12345"));

        ArgumentCaptor<Usuario> captor = ArgumentCaptor.forClass(Usuario.class);
        verify(usuarioRepository).save(captor.capture());
        Usuario salvo = captor.getValue();
        assertThat(salvo.getPerfil()).isEqualTo(Perfil.COLABORADOR);
        assertThat(salvo.getSetor()).isNull();
        assertThat(salvo.getDataAdmissao()).isNull();
        assertThat(salvo.getNome()).isEqualTo("Ana Souza");
        assertThat(salvo.getEmail()).isEqualTo("ana@empresa.com");
        assertThat(salvo.getSenhaHash()).isNotEqualTo("Forte@12345");
        assertThat(encoder.matches("Forte@12345", salvo.getSenhaHash())).isTrue();
        assertThat(r.token()).isEqualTo("tok");
        verify(auditoria).registrar(isNull(), eq(AcaoAuditoria.USUARIO_REGISTRADO), eq("Usuario"), any(), any(),
                any());
    }

    // ------------------------------------------------------------ login

    @Test
    void loginComCredenciaisCorretasDevolveToken() {
        when(usuarioRepository.findByEmailComSetor("ana@x.com")).thenReturn(Optional.of(usuario(true)));
        when(jwtService.gerar(any())).thenReturn(new JwtService.TokenEmitido("tok", Instant.now()));

        LoginResponseDTO r = service.login(new LoginRequestDTO("ana@x.com", "Forte@12345"));

        assertThat(r.token()).isEqualTo("tok");
        assertThat(r.tipo()).isEqualTo("Bearer");
        assertThat(r.usuario().email()).isEqualTo("ana@x.com");
    }

    @Test
    void senhaErradaEmailInexistenteEUsuarioInativoRecebemOMesmoErro() {
        when(usuarioRepository.findByEmailComSetor("ana@x.com")).thenReturn(Optional.of(usuario(true)));
        when(usuarioRepository.findByEmailComSetor("inativo@x.com")).thenReturn(Optional.of(usuario(false)));
        when(usuarioRepository.findByEmailComSetor("nao@existe.com")).thenReturn(Optional.empty());

        for (LoginRequestDTO tentativa : new LoginRequestDTO[] { new LoginRequestDTO("ana@x.com", "errada"),
                new LoginRequestDTO("inativo@x.com", "Forte@12345"),
                new LoginRequestDTO("nao@existe.com", "Forte@12345") }) {
            assertThatThrownBy(() -> service.login(tentativa)).isInstanceOf(BadCredentialsException.class)
                    .hasMessage("E-mail ou senha inválidos.");
        }
    }

    // ------------------------------------------------------------ foto de perfil

    @Test
    void fotoPngValidaEhSalva() {
        Usuario u = usuario(true);
        when(usuarioRepository.findByIdComSetor(1L)).thenReturn(Optional.of(u));

        assertThat(service.definirFoto(1L, PNG_PIXEL).foto()).isEqualTo(PNG_PIXEL);
        assertThat(u.getFoto()).isEqualTo(PNG_PIXEL);
    }

    @Test
    void fotoQueNaoEhImagemRasterEhRecusada() {
        for (String ruim : new String[] { "data:image/svg+xml;base64,PHN2Zz48L3N2Zz4=",
                "data:text/html;base64,PGgxPg==", "http://x.com/foto.png", "data:image/png;base64,@@@@",
                "<script>alert(1)</script>" }) {
            assertThatThrownBy(() -> service.definirFoto(1L, ruim))
                    .isInstanceOfSatisfying(BusinessException.class,
                            e -> assertThat(e.getCodigo()).isEqualTo("FOTO_INVALIDA"));
        }
        verify(usuarioRepository, never()).findByIdComSetor(any());
    }

    @Test
    void fotoGrandeDemaisEhRecusada() {
        String gigante = "data:image/png;base64," + "A".repeat(300_001);
        assertThatThrownBy(() -> service.definirFoto(1L, gigante))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCodigo()).isEqualTo("FOTO_INVALIDA"));
    }

    @Test
    void removerFotoLimpaOCampo() {
        Usuario u = usuario(true);
        u.setFoto(PNG_PIXEL);
        when(usuarioRepository.findByIdComSetor(1L)).thenReturn(Optional.of(u));

        assertThat(service.removerFoto(1L).foto()).isNull();
    }

    // ------------------------------------------------------------ alterar senha

    @Test
    void alterarSenhaExigeASenhaAtualCorreta() {
        Usuario u = usuario(true);
        when(usuarioRepository.findById(1L)).thenReturn(Optional.of(u));

        assertThatThrownBy(() -> service.alterarSenha(1L, new AlterarSenhaRequestDTO("errada", "Nova@Forte123")))
                .isInstanceOf(BusinessException.class).hasMessageContaining("senha atual");
    }

    @Test
    void alterarSenhaGravaONovoHash() {
        Usuario u = usuario(true);
        when(usuarioRepository.findById(1L)).thenReturn(Optional.of(u));

        service.alterarSenha(1L, new AlterarSenhaRequestDTO("Forte@12345", "Nova@Forte123"));

        assertThat(encoder.matches("Nova@Forte123", u.getSenhaHash())).isTrue();
        assertThat(encoder.matches("Forte@12345", u.getSenhaHash())).isFalse();
    }
}