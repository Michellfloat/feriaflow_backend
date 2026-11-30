package api.system.feriaflow.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import api.system.feriaflow.dto.request.RedefinirSenhaRequestDTO;
import api.system.feriaflow.dto.request.UsuarioCreateRequestDTO;
import api.system.feriaflow.dto.request.UsuarioUpdateRequestDTO;
import api.system.feriaflow.dto.response.UsuarioResponseDTO;
import api.system.feriaflow.exception.BusinessException;
import api.system.feriaflow.model.Setor;
import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.model.enums.AcaoAuditoria;
import api.system.feriaflow.model.enums.Perfil;
import api.system.feriaflow.repository.SetorRepository;
import api.system.feriaflow.repository.SolicitacaoFeriasRepository;
import api.system.feriaflow.repository.UsuarioRepository;
import api.system.feriaflow.security.UsuarioPrincipal;

@ExtendWith(MockitoExtension.class)
class UsuarioServiceTest {

    @Mock UsuarioRepository usuarioRepository;
    @Mock SetorRepository setorRepository;
    @Mock SolicitacaoFeriasRepository feriasRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock AuditoriaService auditoria;

    private UsuarioService service;
    private Setor ti;
    private Setor rh;
    private final UsuarioPrincipal admin = new UsuarioPrincipal(99L, "Admin", "a@x", "h", Perfil.ADMIN, null, true);

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-11-24T15:00:00Z"), ZoneId.of("America/Sao_Paulo"));
        service = new UsuarioService(usuarioRepository, setorRepository, feriasRepository, passwordEncoder, clock,
                auditoria);
        ti = Setor.builder().id(10L).nome("TI").limiteSimultaneo(2).build();
        rh = Setor.builder().id(11L).nome("RH").limiteSimultaneo(1).build();
        lenient().when(passwordEncoder.encode(any())).thenReturn("hash");
        lenient().when(usuarioRepository.save(any(Usuario.class))).thenAnswer(i -> i.getArgument(0));
        lenient().when(setorRepository.findById(10L)).thenReturn(Optional.of(ti));
        lenient().when(setorRepository.findById(11L)).thenReturn(Optional.of(rh));
    }

    private Usuario existente(long id, Perfil perfil, Setor setor, boolean ativo) {
        Usuario u = Usuario.builder().id(id).nome("Fulano " + id).email("f" + id + "@x.com").perfil(perfil)
                .setor(setor).ativo(ativo).build();
        lenient().when(usuarioRepository.findByIdComSetor(id)).thenReturn(Optional.of(u));
        return u;
    }

    private static UsuarioUpdateRequestDTO update(Perfil perfil, Long setorId, boolean ativo) {
        return new UsuarioUpdateRequestDTO("Fulano", "novo@x.com", perfil, setorId, ativo,
                LocalDate.of(2020, 1, 15));
    }

    // ------------------------------------------------------------ criar

    @Test
    void criarNormalizaOEmailGravaAdmissaoEHashEAudita() {
        UsuarioResponseDTO r = service.criar(admin, new UsuarioCreateRequestDTO("  Ana ", " ANA@X.com ",
                "Forte@12345", Perfil.COLABORADOR, 10L, LocalDate.of(2020, 1, 15)));

        assertThat(r.email()).isEqualTo("ana@x.com");
        assertThat(r.nome()).isEqualTo("Ana");
        assertThat(r.dataAdmissao()).isEqualTo(LocalDate.of(2020, 1, 15));
        assertThat(r.setorId()).isEqualTo(10L);
        verify(passwordEncoder).encode("Forte@12345");
        verify(auditoria).registrar(eq(admin), eq(AcaoAuditoria.USUARIO_CRIADO), eq("Usuario"), any(), eq(10L), any());
    }

    @Test
    void criarComEmailDuplicadoEhConflito() {
        when(usuarioRepository.existsByEmailIgnoreCase("ana@x.com")).thenReturn(true);

        assertThatThrownBy(() -> service.criar(admin, new UsuarioCreateRequestDTO("Ana", "ana@x.com",
                "Forte@12345", Perfil.COLABORADOR, null, null)))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCodigo()).isEqualTo("EMAIL_DUPLICADO"));
        verify(usuarioRepository, never()).save(any());
    }

    // ------------------------------------------------------------ atualizar: proteções

    @Test
    void naoPermiteRebaixarOUnicoAdminAtivo() {
        existente(1L, Perfil.ADMIN, null, true);
        when(usuarioRepository.countByPerfilAndAtivoTrue(Perfil.ADMIN)).thenReturn(1L);

        assertThatThrownBy(() -> service.atualizar(admin, 1L, update(Perfil.COLABORADOR, null, true)))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCodigo()).isEqualTo("ULTIMO_ADMIN"));
    }

    @Test
    void naoPermiteDesativarOUnicoAdminAtivo() {
        existente(1L, Perfil.ADMIN, null, true);
        when(usuarioRepository.countByPerfilAndAtivoTrue(Perfil.ADMIN)).thenReturn(1L);

        assertThatThrownBy(() -> service.atualizar(admin, 1L, update(Perfil.ADMIN, null, false)))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCodigo()).isEqualTo("ULTIMO_ADMIN"));
    }

    @Test
    void comDoisAdminsAtivosPodeRebaixarUm() {
        existente(1L, Perfil.ADMIN, null, true);
        when(usuarioRepository.countByPerfilAndAtivoTrue(Perfil.ADMIN)).thenReturn(2L);

        UsuarioResponseDTO r = service.atualizar(admin, 1L, update(Perfil.COLABORADOR, null, true));

        assertThat(r.perfil()).isEqualTo(Perfil.COLABORADOR);
    }

    @Test
    void usuarioNaoPodeDesativarASiMesmo() {
        existente(99L, Perfil.ADMIN, null, true);

        assertThatThrownBy(() -> service.atualizar(admin, 99L, update(Perfil.ADMIN, null, false)))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCodigo()).isEqualTo("AUTO_DESATIVACAO"));
    }

    @Test
    void gestorDeSetorNaoPodeSerRebaixadoNemDesativado() {
        existente(2L, Perfil.GESTOR, ti, true);
        when(setorRepository.existsByGestorId(2L)).thenReturn(true);

        assertThatThrownBy(() -> service.atualizar(admin, 2L, update(Perfil.COLABORADOR, 10L, true)))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCodigo()).isEqualTo("USUARIO_E_GESTOR"));
        assertThatThrownBy(() -> service.atualizar(admin, 2L, update(Perfil.GESTOR, 10L, false)))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCodigo()).isEqualTo("USUARIO_E_GESTOR"));
    }

    @Test
    void naoTrocaDeSetorComFeriasPendentesOuAprovadasFuturas() {
        existente(3L, Perfil.COLABORADOR, ti, true);
        when(feriasRepository.existeAtivaAPartirDe(eq(3L), any(), eq(LocalDate.of(2026, 11, 24)))).thenReturn(true);

        assertThatThrownBy(() -> service.atualizar(admin, 3L, update(Perfil.COLABORADOR, 11L, true)))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCodigo()).isEqualTo("USUARIO_COM_FERIAS_ATIVAS"));
    }

    @Test
    void trocaDeSetorSemFeriasAtivasFuncionaEAudita() {
        Usuario u = existente(3L, Perfil.COLABORADOR, ti, true);

        UsuarioResponseDTO r = service.atualizar(admin, 3L, update(Perfil.COLABORADOR, 11L, true));

        assertThat(r.setorId()).isEqualTo(11L);
        assertThat(u.getSetor()).isSameAs(rh);
        verify(auditoria).registrar(eq(admin), eq(AcaoAuditoria.USUARIO_ATUALIZADO), eq("Usuario"), eq(3L), eq(11L),
                any());
    }

    @Test
    void semMudarDeSetorNaoConsultaAsFerias() {
        existente(3L, Perfil.COLABORADOR, ti, true);

        service.atualizar(admin, 3L, update(Perfil.COLABORADOR, 10L, true));

        verify(feriasRepository, never()).existeAtivaAPartirDe(any(), any(), any());
    }

    @Test
    void atualizarComEmailDeOutroUsuarioEhConflito() {
        existente(3L, Perfil.COLABORADOR, ti, true);
        when(usuarioRepository.existsByEmailIgnoreCaseAndIdNot("novo@x.com", 3L)).thenReturn(true);

        assertThatThrownBy(() -> service.atualizar(admin, 3L, update(Perfil.COLABORADOR, 10L, true)))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCodigo()).isEqualTo("EMAIL_DUPLICADO"));
    }

    @Test
    void atualizarGravaDataDeAdmissao() {
        Usuario u = existente(3L, Perfil.COLABORADOR, ti, true);

        service.atualizar(admin, 3L, update(Perfil.COLABORADOR, 10L, true));

        assertThat(u.getDataAdmissao()).isEqualTo(LocalDate.of(2020, 1, 15));
    }

    @Test
    void redefinirSenhaAuditaSemExporASenha() {
        Usuario u = existente(3L, Perfil.COLABORADOR, ti, true);

        service.redefinirSenha(admin, 3L, new RedefinirSenhaRequestDTO("Nova@Forte123"));

        assertThat(u.getSenhaHash()).isEqualTo("hash");
        verify(auditoria).registrar(eq(admin), eq(AcaoAuditoria.SENHA_REDEFINIDA), eq("Usuario"), eq(3L), any(),
                org.mockito.ArgumentMatchers.argThat(d -> d != null && !d.contains("Nova@Forte123")));
    }
}