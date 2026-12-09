package api.system.feriaflow.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import api.system.feriaflow.dto.request.CancelarSubstituicaoRequestDTO;
import api.system.feriaflow.dto.request.DesignarSubstitutoRequestDTO;
import api.system.feriaflow.dto.response.SubstituicaoRodizioResponseDTO;
import api.system.feriaflow.exception.BusinessException;
import api.system.feriaflow.model.Cargo;
import api.system.feriaflow.model.Setor;
import api.system.feriaflow.model.SolicitacaoFerias;
import api.system.feriaflow.model.SubstituicaoRodizio;
import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.model.enums.AcaoAuditoria;
import api.system.feriaflow.model.enums.Perfil;
import api.system.feriaflow.model.enums.StatusFerias;
import api.system.feriaflow.model.enums.StatusSubstituicao;
import api.system.feriaflow.repository.CargoRepository;
import api.system.feriaflow.repository.SetorRepository;
import api.system.feriaflow.repository.SolicitacaoFeriasRepository;
import api.system.feriaflow.repository.SubstituicaoRodizioRepository;
import api.system.feriaflow.repository.UsuarioRepository;
import api.system.feriaflow.security.UsuarioPrincipal;
import jakarta.persistence.EntityManager;

@ExtendWith(MockitoExtension.class)
class EscalaRodizioServiceTest {

    private static final LocalDate HOJE = LocalDate.of(2026, 12, 9);
    private static final Long SETOR_ID = 10L;

    @Mock SubstituicaoRodizioRepository substituicaoRepository;
    @Mock SolicitacaoFeriasRepository feriasRepository;
    @Mock UsuarioRepository usuarioRepository;
    @Mock SetorRepository setorRepository;
    @Mock CargoRepository cargoRepository;
    @Mock AutorizacaoService autorizacao;
    @Mock AuditoriaService auditoria;
    @Mock EntityManager entityManager;

    private final Clock clock = Clock.fixed(Instant.parse("2026-12-09T14:00:00Z"), ZoneId.of("America/Sao_Paulo"));
    private EscalaRodizioService service;

    private Setor setor;
    private Cargo classe1;
    private Cargo classe2;
    private Cargo classe3;

    private Usuario o;
    private Usuario anc;
    private Usuario r;
    private Usuario bat;
    private Usuario pr;
    private Usuario i;
    private Usuario anl;
    private Usuario ale;

    private UsuarioPrincipal gestorPrincipal;

    @BeforeEach
    void setup() {
        service = new EscalaRodizioService(substituicaoRepository, feriasRepository, usuarioRepository,
                setorRepository, cargoRepository, autorizacao, auditoria, entityManager, clock);

        setor = Setor.builder().id(SETOR_ID).nome("Coordenação Operacional").limiteSimultaneo(3).build();
        classe1 = Cargo.builder().id(1L).nome("Classe I").sigla("CLASSE_I").nivelHierarquico(1).ativo(true).build();
        classe2 = Cargo.builder().id(2L).nome("Classe II").sigla("CLASSE_II").nivelHierarquico(2).ativo(true).build();
        classe3 = Cargo.builder().id(3L).nome("Classe III").sigla("CLASSE_III").nivelHierarquico(3).ativo(true).build();

        o = servidor(1L, "O", Perfil.GESTOR, classe1);
        anc = servidor(2L, "ANC", Perfil.COLABORADOR, classe1);
        r = servidor(3L, "R", Perfil.COLABORADOR, classe2);
        bat = servidor(4L, "BAT", Perfil.COLABORADOR, classe2);
        pr = servidor(5L, "PR", Perfil.COLABORADOR, classe3);
        i = servidor(6L, "I", Perfil.COLABORADOR, classe3);
        anl = servidor(7L, "ANL", Perfil.COLABORADOR, classe3);
        ale = servidor(8L, "ALE", Perfil.COLABORADOR, classe3);

        gestorPrincipal = new UsuarioPrincipal(1L, "O", "o@feriaflow.local", "hash", Perfil.GESTOR, SETOR_ID, true);

        lenient().when(setorRepository.findByIdWithLock(SETOR_ID)).thenReturn(Optional.of(setor));
        lenient().when(usuarioRepository.findAtivosPorSetorComCargo(SETOR_ID))
                .thenReturn(List.of(o, anc, r, bat, pr, i, anl, ale));
        lenient().when(usuarioRepository.findById(1L)).thenReturn(Optional.of(o));
        lenient().when(substituicaoRepository.save(any())).thenAnswer(inv -> {
            SubstituicaoRodizio s = inv.getArgument(0);
            if (s.getId() == null) {
                s.setId(999L);
            }
            return s;
        });
    }

    private Usuario servidor(Long id, String nome, Perfil perfil, Cargo cargo) {
        Usuario u = Usuario.builder()
                .id(id)
                .nome(nome)
                .email(nome.toLowerCase() + "@feriaflow.local")
                .senhaHash("hash")
                .perfil(perfil)
                .setor(setor)
                .cargo(cargo)
                .ativo(true)
                .build();
        lenient().when(usuarioRepository.findByIdComSetor(id)).thenReturn(Optional.of(u));
        return u;
    }

    private SolicitacaoFerias feriasAprovadas(Long id, Usuario titular, LocalDate inicio, LocalDate fim) {
        SolicitacaoFerias f = SolicitacaoFerias.builder()
                .id(id)
                .usuario(titular)
                .setor(setor)
                .dataInicio(inicio)
                .dataFim(fim)
                .status(StatusFerias.APROVADA)
                .build();
        when(feriasRepository.findDetalhadaById(id)).thenReturn(Optional.of(f));
        return f;
    }

    @Test
    void classeInferiorAssumeFeriasDeClasseSuperiorERegistraAuditoria() {
        feriasAprovadas(100L, o, HOJE.plusDays(10), HOJE.plusDays(23));
        when(substituicaoRepository.findCicloAtualPorTitular(o.getId())).thenReturn(1);
        when(substituicaoRepository.findSubstitutosQueAssumiramNoCiclo(o.getId(), 1)).thenReturn(List.of());

        SubstituicaoRodizioResponseDTO resp = service.designar(gestorPrincipal, SETOR_ID,
                new DesignarSubstitutoRequestDTO(100L, pr.getId(), "Cobertura de coordenação"));

        assertThat(resp.titularNome()).isEqualTo("O");
        assertThat(resp.substitutoNome()).isEqualTo("PR");
        assertThat(resp.cargoTitularSigla()).isEqualTo("CLASSE_I");
        assertThat(resp.cargoSubstitutoSigla()).isEqualTo("CLASSE_III");
        assertThat(resp.ciclo()).isEqualTo(1);
        assertThat(resp.status()).isEqualTo(StatusSubstituicao.ATIVA);
        verify(auditoria).registrar(eq(gestorPrincipal), eq(AcaoAuditoria.RODIZIO_DESIGNADO),
                eq("SubstituicaoRodizio"), eq(999L), eq(SETOR_ID), any());
    }

    @Test
    void classeSuperiorNaoPodeAssumirFeriasDeClasseInferior() {
        feriasAprovadas(101L, r, HOJE.plusDays(10), HOJE.plusDays(23));

        assertThatThrownBy(() -> service.designar(gestorPrincipal, SETOR_ID,
                new DesignarSubstitutoRequestDTO(101L, o.getId(), null)))
                .isInstanceOf(BusinessException.class)
                .extracting("codigo")
                .isEqualTo("HIERARQUIA_INVALIDA");
    }

    @Test
    void mesmaClasseNaoPodeAssumirMesmaClasse() {
        feriasAprovadas(102L, o, HOJE.plusDays(10), HOJE.plusDays(23));

        assertThatThrownBy(() -> service.designar(gestorPrincipal, SETOR_ID,
                new DesignarSubstitutoRequestDTO(102L, anc.getId(), null)))
                .isInstanceOf(BusinessException.class)
                .extracting("codigo")
                .isEqualTo("HIERARQUIA_INVALIDA");
    }

    @Test
    void naoPermiteSegundoSubstitutoAtivoNasMesmasFerias() {
        feriasAprovadas(103L, o, HOJE.plusDays(10), HOJE.plusDays(23));
        when(substituicaoRepository.existsByFeriasIdAndStatus(103L, StatusSubstituicao.ATIVA)).thenReturn(true);

        assertThatThrownBy(() -> service.designar(gestorPrincipal, SETOR_ID,
                new DesignarSubstitutoRequestDTO(103L, pr.getId(), null)))
                .isInstanceOf(BusinessException.class)
                .extracting("codigo")
                .isEqualTo("FERIAS_JA_POSSUI_SUBSTITUTO");
    }

    @Test
    void bloqueiaRepeticaoNoMesmoCicloAntesDeTodosElegiveisAssumirem() {
        feriasAprovadas(104L, o, HOJE.plusDays(30), HOJE.plusDays(43));
        when(substituicaoRepository.findCicloAtualPorTitular(o.getId())).thenReturn(1);
        when(substituicaoRepository.findSubstitutosQueAssumiramNoCiclo(o.getId(), 1))
                .thenReturn(List.of(pr.getId()));

        assertThatThrownBy(() -> service.designar(gestorPrincipal, SETOR_ID,
                new DesignarSubstitutoRequestDTO(104L, pr.getId(), null)))
                .isInstanceOf(BusinessException.class)
                .extracting("codigo")
                .isEqualTo("SUBSTITUTO_JA_ASSUMIU_NO_CICLO");
    }

    @Test
    void reiniciaCicloAutomaticamenteQuandoTodosElegiveisAssumiramPeloTitular() {
        feriasAprovadas(105L, o, HOJE.plusDays(50), HOJE.plusDays(63));
        when(substituicaoRepository.findCicloAtualPorTitular(o.getId())).thenReturn(1);
        // Todos os 6 elegíveis de O (R, BAT, PR, I, ANL, ALE) já assumiram no ciclo 1
        when(substituicaoRepository.findSubstitutosQueAssumiramNoCiclo(o.getId(), 1))
                .thenReturn(List.of(r.getId(), bat.getId(), pr.getId(), i.getId(), anl.getId(), ale.getId()));

        SubstituicaoRodizioResponseDTO resp = service.designar(gestorPrincipal, SETOR_ID,
                new DesignarSubstitutoRequestDTO(105L, pr.getId(), "Início do ciclo 2"));

        assertThat(resp.ciclo()).isEqualTo(2);
        assertThat(resp.substitutoNome()).isEqualTo("PR");
    }

    @Test
    void cicloEhIndependentePorTitular_assumirPorONaoImpedeAssumirPorANC() {
        feriasAprovadas(106L, anc, HOJE.plusDays(30), HOJE.plusDays(43));
        when(substituicaoRepository.findCicloAtualPorTitular(anc.getId())).thenReturn(1);
        when(substituicaoRepository.findSubstitutosQueAssumiramNoCiclo(anc.getId(), 1)).thenReturn(List.of());

        SubstituicaoRodizioResponseDTO resp = service.designar(gestorPrincipal, SETOR_ID,
                new DesignarSubstitutoRequestDTO(106L, pr.getId(), null));

        assertThat(resp.titularNome()).isEqualTo("ANC");
        assertThat(resp.substitutoNome()).isEqualTo("PR");
        assertThat(resp.ciclo()).isEqualTo(1);
    }

    @Test
    void bloqueiaSubstitutoQuePossuiFeriasPropriasNoMesmoPeriodo() {
        LocalDate inicio = HOJE.plusDays(10);
        LocalDate fim = HOJE.plusDays(23);
        feriasAprovadas(107L, o, inicio, fim);
        when(feriasRepository.existeSobreposicaoDoUsuario(eq(pr.getId()), any(), eq(inicio), eq(fim)))
                .thenReturn(true);

        assertThatThrownBy(() -> service.designar(gestorPrincipal, SETOR_ID,
                new DesignarSubstitutoRequestDTO(107L, pr.getId(), null)))
                .isInstanceOf(BusinessException.class)
                .extracting("codigo")
                .isEqualTo("SUBSTITUTO_EM_FERIAS");
    }

    @Test
    void bloqueiaSubstitutoQueJaSubstituiOutroTitularNoMesmoPeriodo() {
        LocalDate inicio = HOJE.plusDays(10);
        LocalDate fim = HOJE.plusDays(23);
        feriasAprovadas(108L, o, inicio, fim);
        when(substituicaoRepository.existeSubstituicaoAtivaSobreposta(pr.getId(), inicio, fim)).thenReturn(true);

        assertThatThrownBy(() -> service.designar(gestorPrincipal, SETOR_ID,
                new DesignarSubstitutoRequestDTO(108L, pr.getId(), null)))
                .isInstanceOf(BusinessException.class)
                .extracting("codigo")
                .isEqualTo("SUBSTITUTO_INDISPONIVEL_NO_PERIODO");
    }

    @Test
    void cancelaSubstituicaoAtivaERegistraMotivo() {
        SubstituicaoRodizio ativa = SubstituicaoRodizio.builder()
                .id(55L)
                .setor(setor)
                .ferias(SolicitacaoFerias.builder().id(109L).build())
                .titular(o)
                .substituto(pr)
                .cargoTitular(classe1)
                .cargoSubstituto(classe3)
                .dataInicio(HOJE.plusDays(10))
                .dataFim(HOJE.plusDays(23))
                .ciclo(1)
                .status(StatusSubstituicao.ATIVA)
                .build();
        when(substituicaoRepository.findByIdComDetalhes(55L)).thenReturn(Optional.of(ativa));

        SubstituicaoRodizioResponseDTO resp = service.cancelar(gestorPrincipal, 55L,
                new CancelarSubstituicaoRequestDTO("Substituto entrou de licença médica"));

        assertThat(resp.status()).isEqualTo(StatusSubstituicao.CANCELADA);
        assertThat(resp.motivoCancelamento()).isEqualTo("Substituto entrou de licença médica");
        ArgumentCaptor<AcaoAuditoria> acaoCaptor = ArgumentCaptor.forClass(AcaoAuditoria.class);
        verify(auditoria).registrar(eq(gestorPrincipal), acaoCaptor.capture(), eq("SubstituicaoRodizio"),
                eq(55L), eq(SETOR_ID), any());
        assertThat(acaoCaptor.getValue()).isEqualTo(AcaoAuditoria.RODIZIO_CANCELADO);
    }
}