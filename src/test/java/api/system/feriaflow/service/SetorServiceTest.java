package api.system.feriaflow.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import api.system.feriaflow.dto.request.GestorSetorRequestDTO;
import api.system.feriaflow.dto.request.LimiteSetorRequestDTO;
import api.system.feriaflow.dto.request.SetorRequestDTO;
import api.system.feriaflow.dto.response.SetorResponseDTO;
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
class SetorServiceTest {

    @Mock SetorRepository setorRepository;
    @Mock UsuarioRepository usuarioRepository;
    @Mock SolicitacaoFeriasRepository feriasRepository;
    @Mock AutorizacaoService autorizacao;
    @Mock AuditoriaService auditoria;

    private SetorService service;
    private Setor ti;
    private final UsuarioPrincipal admin = new UsuarioPrincipal(99L, "Admin", "a@x", "h", Perfil.ADMIN, null, true);
    private final UsuarioPrincipal gestor = new UsuarioPrincipal(2L, "Gil", "g@x", "h", Perfil.GESTOR, 10L, true);

    @BeforeEach
    void setUp() {
        service = new SetorService(setorRepository, usuarioRepository, feriasRepository, autorizacao, auditoria);
        ti = Setor.builder().id(10L).nome("TI").limiteSimultaneo(2).build();
        lenient().when(setorRepository.findByIdWithLock(10L)).thenReturn(Optional.of(ti));
        lenient().when(setorRepository.save(any(Setor.class))).thenAnswer(i -> i.getArgument(0));
    }

    // ------------------------------------------------------------ criar / atualizar

    @Test
    void criarSetorComNomeDuplicadoEhConflito() {
        when(setorRepository.existsByNomeIgnoreCase("TI")).thenReturn(true);

        assertThatThrownBy(() -> service.criar(admin, new SetorRequestDTO(" TI ", 2)))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCodigo()).isEqualTo("SETOR_DUPLICADO"));
        verify(setorRepository, never()).save(any());
    }

    @Test
    void criarSetorAudita() {
        SetorResponseDTO r = service.criar(admin, new SetorRequestDTO("Financeiro", 3));

        assertThat(r.nome()).isEqualTo("Financeiro");
        assertThat(r.limiteSimultaneo()).isEqualTo(3);
        verify(auditoria).registrar(eq(admin), eq(AcaoAuditoria.SETOR_CRIADO), eq("Setor"), any(), any(), any());
    }

    // ------------------------------------------------------------ limite

    @Test
    void alterarLimiteExigeGestorTitularOuAdminEAuditaAntesEDepois() {
        SetorResponseDTO r = service.alterarLimite(gestor, 10L, new LimiteSetorRequestDTO(5));

        assertThat(r.limiteSimultaneo()).isEqualTo(5);
        verify(autorizacao).exigirGestorOuAdmin(gestor, 10L); // substituto por delegação NÃO altera limite
        ArgumentCaptor<String> detalhes = ArgumentCaptor.forClass(String.class);
        verify(auditoria).registrar(eq(gestor), eq(AcaoAuditoria.LIMITE_ALTERADO), eq("Setor"), eq(10L), eq(10L),
                detalhes.capture());
        assertThat(detalhes.getValue()).contains("2").contains("5");
    }

    @Test
    void alterarLimiteSemPermissaoNaoTravaNemAltera() {
        doThrow(new AccessDeniedException("x")).when(autorizacao).exigirGestorOuAdmin(any(), eq(10L));

        assertThatThrownBy(() -> service.alterarLimite(gestor, 10L, new LimiteSetorRequestDTO(9)))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(ti.getLimiteSimultaneo()).isEqualTo(2);
        verify(setorRepository, never()).findByIdWithLock(any());
    }

    // ------------------------------------------------------------ gestor

    @Test
    void soUmUsuarioComPerfilGestorPodeSerGestorDeSetor() {
        Usuario colab = Usuario.builder().id(5L).nome("Sue").perfil(Perfil.COLABORADOR).ativo(true).build();
        when(usuarioRepository.findById(5L)).thenReturn(Optional.of(colab));

        assertThatThrownBy(() -> service.definirGestor(admin, 10L, new GestorSetorRequestDTO(5L)))
                .isInstanceOf(BusinessException.class).hasMessageContaining("GESTOR");
        assertThat(ti.getGestor()).isNull();
    }

    @Test
    void gestorInativoNaoPodeSerDefinido() {
        Usuario inativo = Usuario.builder().id(5L).nome("Sue").perfil(Perfil.GESTOR).ativo(false).build();
        when(usuarioRepository.findById(5L)).thenReturn(Optional.of(inativo));

        assertThatThrownBy(() -> service.definirGestor(admin, 10L, new GestorSetorRequestDTO(5L)))
                .isInstanceOf(BusinessException.class).hasMessageContaining("inativo");
    }

    @Test
    void definirGestorValidoVinculaEAudita() {
        Usuario g = Usuario.builder().id(2L).nome("Gil").perfil(Perfil.GESTOR).ativo(true).build();
        when(usuarioRepository.findById(2L)).thenReturn(Optional.of(g));

        SetorResponseDTO r = service.definirGestor(admin, 10L, new GestorSetorRequestDTO(2L));

        assertThat(r.gestorId()).isEqualTo(2L);
        assertThat(r.gestorNome()).isEqualTo("Gil");
        verify(auditoria).registrar(eq(admin), eq(AcaoAuditoria.GESTOR_DEFINIDO), eq("Setor"), eq(10L), eq(10L),
                any());
    }

    @Test
    void umMesmoGestorPodeGerirMaisDeUmSetor() {
        Usuario g = Usuario.builder().id(2L).nome("Gil").perfil(Perfil.GESTOR).ativo(true).build();
        Setor rh = Setor.builder().id(11L).nome("RH").limiteSimultaneo(1).build();
        when(usuarioRepository.findById(2L)).thenReturn(Optional.of(g));
        when(setorRepository.findByIdWithLock(11L)).thenReturn(Optional.of(rh));

        service.definirGestor(admin, 10L, new GestorSetorRequestDTO(2L));
        service.definirGestor(admin, 11L, new GestorSetorRequestDTO(2L));

        assertThat(ti.getGestor()).isSameAs(g);
        assertThat(rh.getGestor()).isSameAs(g);
    }

    // ------------------------------------------------------------ excluir

    @Test
    void naoExcluiSetorComColaboradores() {
        when(usuarioRepository.existsBySetorId(10L)).thenReturn(true);

        assertThatThrownBy(() -> service.excluir(admin, 10L))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCodigo()).isEqualTo("SETOR_COM_USUARIOS"));
        verify(setorRepository, never()).delete(any(Setor.class));
    }

    @Test
    void naoExcluiSetorComHistoricoDeFerias() {
        when(feriasRepository.existsBySetorId(10L)).thenReturn(true);

        assertThatThrownBy(() -> service.excluir(admin, 10L))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCodigo()).isEqualTo("SETOR_COM_HISTORICO"));
    }

    @Test
    void excluiSetorVazioEAudita() {
        service.excluir(admin, 10L);

        verify(setorRepository).delete(ti);
        verify(auditoria).registrar(eq(admin), eq(AcaoAuditoria.SETOR_EXCLUIDO), eq("Setor"), eq(10L), eq(10L),
                any());
    }

    // ------------------------------------------------------------ membros

    @Test
    void listarMembrosExigeGestaoDoSetorEDevolveSoOsAtivosOrdenados() {
        Usuario ana = Usuario.builder().id(3L).nome("Ana").email("ana@x.com").perfil(Perfil.COLABORADOR).build();
        when(usuarioRepository.findBySetorIdAndAtivoTrueOrderByNomeAsc(10L)).thenReturn(java.util.List.of(ana));

        var membros = service.listarMembros(gestor, 10L);

        verify(autorizacao).exigirGestaoDoSetor(gestor, 10L);
        assertThat(membros).hasSize(1);
        assertThat(membros.get(0).nome()).isEqualTo("Ana");
        assertThat(membros.get(0).perfil()).isEqualTo(Perfil.COLABORADOR);
    }

    @Test
    void listarMembrosSemPermissaoNaoConsultaOBanco() {
        doThrow(new AccessDeniedException("x")).when(autorizacao).exigirGestaoDoSetor(any(), eq(10L));

        assertThatThrownBy(() -> service.listarMembros(gestor, 10L)).isInstanceOf(AccessDeniedException.class);
        verify(usuarioRepository, never()).findBySetorIdAndAtivoTrueOrderByNomeAsc(any());
    }
}