package api.system.feriaflow.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import api.system.feriaflow.dto.response.RiscoFeriasDTO;
import api.system.feriaflow.dto.response.RiscoFeriasDTO.NivelRisco;
import api.system.feriaflow.dto.response.SaldoFeriasResponseDTO;
import api.system.feriaflow.dto.response.SaldoFeriasResponseDTO.PeriodoSaldo;
import api.system.feriaflow.exception.BusinessException;
import api.system.feriaflow.model.Cargo;
import api.system.feriaflow.model.Setor;
import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.model.enums.Perfil;
import api.system.feriaflow.repository.SetorRepository;
import api.system.feriaflow.security.UsuarioPrincipal;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;

class RiscoFeriasServiceTest {

    private EntityManager entityManager;
    private SetorRepository setorRepository;
    private AutorizacaoService autorizacao;
    private RegrasCltService regrasClt;
    private RiscoFeriasService service;
    private LocalDate ref;

    @BeforeEach
    void setUp() {
        entityManager = mock(EntityManager.class);
        setorRepository = mock(SetorRepository.class);
        autorizacao = mock(AutorizacaoService.class);
        regrasClt = mock(RegrasCltService.class);
        Clock clock = Clock.fixed(Instant.parse("2026-12-29T12:00:00Z"), ZoneOffset.UTC);
        ref = LocalDate.of(2026, 12, 29);
        service = new RiscoFeriasService(entityManager, setorRepository, autorizacao, regrasClt, clock);
    }

    @Test
    @SuppressWarnings("unchecked")
    void classificaNiveisOrdenaPorUrgenciaEContabilizaSemAdmissao() {
        UsuarioPrincipal gestor = new UsuarioPrincipal(1L, "Gestor", "gestor@empresa.com", "hash", Perfil.GESTOR, 10L, true);
        Setor setor = comId(Setor.builder().nome("Operações").limiteSimultaneo(3).build(), 10L);
        Cargo classe1 = comId(Cargo.builder().nome("Classe I").sigla("CLASSE_I").nivelHierarquico(1).ativo(true).build(), 1L);

        Usuario ana = comId(Usuario.builder().nome("Ana").email("ana@e.com").setor(setor).cargo(classe1).ativo(true).dataAdmissao(LocalDate.of(2024, 12, 20)).build(), 101L);
        Usuario bruno = comId(Usuario.builder().nome("Bruno").email("bruno@e.com").setor(setor).cargo(classe1).ativo(true).dataAdmissao(LocalDate.of(2025, 1, 20)).build(), 102L);
        Usuario carla = comId(Usuario.builder().nome("Carla").email("carla@e.com").setor(setor).cargo(null).ativo(true).dataAdmissao(LocalDate.of(2025, 2, 15)).build(), 103L);
        Usuario diego = comId(Usuario.builder().nome("Diego").email("diego@e.com").setor(setor).cargo(classe1).ativo(true).dataAdmissao(LocalDate.of(2025, 3, 20)).build(), 104L);
        Usuario eva = comId(Usuario.builder().nome("Eva").email("eva@e.com").setor(setor).cargo(classe1).ativo(true).dataAdmissao(LocalDate.of(2025, 5, 1)).build(), 105L);
        Usuario fabio = comId(Usuario.builder().nome("Fabio").email("fabio@e.com").setor(setor).cargo(classe1).ativo(true).dataAdmissao(LocalDate.of(2025, 1, 10)).build(), 106L);
        Usuario gabi = comId(Usuario.builder().nome("Gabi").email("gabi@e.com").setor(setor).cargo(classe1).ativo(true).dataAdmissao(null).build(), 107L);

        TypedQuery<Usuario> query = mock(TypedQuery.class);
        when(setorRepository.existsById(10L)).thenReturn(true);
        when(entityManager.createQuery(anyString(), eq(Usuario.class))).thenReturn(query);
        when(query.setParameter(anyString(), any())).thenReturn(query);
        when(query.getResultList()).thenReturn(List.of(ana, bruno, carla, diego, eva, fabio, gabi));

        when(regrasClt.saldo(ana, ref)).thenReturn(saldoDe(ana, LocalDate.of(2026, 12, 20), 15, 0, true));
        when(regrasClt.saldo(bruno, ref)).thenReturn(saldoDe(bruno, LocalDate.of(2027, 1, 20), 20, 20, false));
        when(regrasClt.saldo(carla, ref)).thenReturn(saldoDe(carla, LocalDate.of(2027, 2, 15), 10, 0, false));
        when(regrasClt.saldo(diego, ref)).thenReturn(saldoDe(diego, LocalDate.of(2027, 3, 20), 30, 0, false));
        when(regrasClt.saldo(eva, ref)).thenReturn(saldoDe(eva, LocalDate.of(2027, 5, 1), 30, 0, false));
        when(regrasClt.saldo(fabio, ref)).thenReturn(saldoDe(fabio, LocalDate.of(2027, 1, 10), 0, 0, false));

        RiscoFeriasDTO dto = service.consultar(gestor, 10L, 90, null);

        verify(autorizacao).exigirGestaoDoSetor(gestor, 10L);
        assertTrue(dto.cltHabilitada());
        assertEquals(6, dto.totalColaboradoresAvaliados());
        assertEquals(1, dto.totalSemDataAdmissao());
        assertEquals(1, dto.totalVencidos());
        assertEquals(1, dto.totalCriticos());
        assertEquals(1, dto.totalAlerta());
        assertEquals(1, dto.totalAtencao());
        assertEquals(4, dto.totalEmRisco());
        assertEquals(1, dto.totalComPendente());

        assertEquals(NivelRisco.VENCIDO, dto.itens().get(0).nivel());
        assertEquals("Ana", dto.itens().get(0).usuarioNome());
        assertEquals(-9L, dto.itens().get(0).diasParaVencer());
        assertFalse(dto.itens().get(0).coberturaPendente());

        assertEquals(NivelRisco.CRITICO, dto.itens().get(1).nivel());
        assertEquals("Bruno", dto.itens().get(1).usuarioNome());
        assertEquals(22L, dto.itens().get(1).diasParaVencer());
        assertTrue(dto.itens().get(1).coberturaPendente());

        assertEquals(NivelRisco.ALERTA, dto.itens().get(2).nivel());
        assertEquals("Carla", dto.itens().get(2).usuarioNome());
        assertEquals(48L, dto.itens().get(2).diasParaVencer());

        assertEquals(NivelRisco.ATENCAO, dto.itens().get(3).nivel());
        assertEquals("Diego", dto.itens().get(3).usuarioNome());
        assertEquals(81L, dto.itens().get(3).diasParaVencer());
    }

    @Test
    @SuppressWarnings("unchecked")
    void retornaListaVaziaQuandoCltDesabilitada() {
        UsuarioPrincipal admin = new UsuarioPrincipal(1L, "Admin", "admin@e.com", "hash", Perfil.ADMIN, null, true);
        Setor setor = comId(Setor.builder().nome("Operações").limiteSimultaneo(3).build(), 10L);
        Usuario ana = comId(Usuario.builder().nome("Ana").email("ana@e.com").setor(setor).ativo(true).dataAdmissao(LocalDate.of(2024, 12, 20)).build(), 101L);

        TypedQuery<Usuario> query = mock(TypedQuery.class);
        when(entityManager.createQuery(anyString(), eq(Usuario.class))).thenReturn(query);
        when(query.getResultList()).thenReturn(List.of(ana));
        when(regrasClt.saldo(ana, ref)).thenReturn(new SaldoFeriasResponseDTO(false, ana.getDataAdmissao(), ref, null, List.of()));

        RiscoFeriasDTO dto = service.consultar(admin, null, 90, ref);

        assertFalse(dto.cltHabilitada());
        assertTrue(dto.itens().isEmpty());
        assertEquals(0, dto.totalEmRisco());
    }

    @Test
    void rejeitaDiasLimiteForaDaFaixaPermitida() {
        UsuarioPrincipal admin = new UsuarioPrincipal(1L, "Admin", "admin@e.com", "hash", Perfil.ADMIN, null, true);
        assertThrows(BusinessException.class, () -> service.consultar(admin, null, 0, ref));
        assertThrows(BusinessException.class, () -> service.consultar(admin, null, 400, ref));
    }

    private SaldoFeriasResponseDTO saldoDe(Usuario u, LocalDate concessivoFim, int saldo, int pendentes, boolean vencido) {
        return new SaldoFeriasResponseDTO(
                true,
                u.getDataAdmissao(),
                ref,
                u.getDataAdmissao().plusYears(1),
                List.of(new PeriodoSaldo(
                        concessivoFim.minusYears(2),
                        concessivoFim.minusYears(1).minusDays(1),
                        concessivoFim,
                        30,
                        30 - saldo,
                        pendentes,
                        saldo,
                        0,
                        vencido)));
    }

    private static <T> T comId(T entidade, Long id) {
        for (Class<?> c = entidade.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField("id");
                f.setAccessible(true);
                f.set(entidade, id);
            } catch (NoSuchFieldException ignored) {
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
        return entidade;
    }
}