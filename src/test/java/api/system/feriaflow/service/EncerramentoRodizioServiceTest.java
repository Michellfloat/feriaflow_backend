package api.system.feriaflow.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.Test;

import api.system.feriaflow.model.SubstituicaoRodizio;
import api.system.feriaflow.model.enums.StatusSubstituicao;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;

class EncerramentoRodizioServiceTest {

    @Test
    @SuppressWarnings("unchecked")
    void concluiSubstituicoesAtivasComDataFimAnteriorAHoje() {
        EntityManager entityManager = mock(EntityManager.class);
        TypedQuery<SubstituicaoRodizio> query = mock(TypedQuery.class);
        Clock clock = Clock.fixed(Instant.parse("2026-12-29T12:00:00Z"), ZoneOffset.UTC);

        SubstituicaoRodizio vencida = SubstituicaoRodizio.builder()
                .dataInicio(LocalDate.of(2026, 12, 10))
                .dataFim(LocalDate.of(2026, 12, 28))
                .status(StatusSubstituicao.ATIVA)
                .build();

        when(entityManager.createQuery(anyString(), eq(SubstituicaoRodizio.class))).thenReturn(query);
        when(query.setParameter(anyString(), any())).thenReturn(query);
        when(query.getResultList()).thenReturn(List.of(vencida));

        EncerramentoRodizioService service = new EncerramentoRodizioService(entityManager, clock);
        int total = service.concluirEncerradas();

        assertEquals(1, total);
        assertEquals(StatusSubstituicao.CONCLUIDA, vencida.getStatus());
        verify(query).setParameter("statusAtiva", StatusSubstituicao.ATIVA);
        verify(query).setParameter("hoje", LocalDate.of(2026, 12, 29));
    }

    @Test
    @SuppressWarnings("unchecked")
    void retornaZeroQuandoNaoHaSubstituicoesVencidas() {
        EntityManager entityManager = mock(EntityManager.class);
        TypedQuery<SubstituicaoRodizio> query = mock(TypedQuery.class);
        Clock clock = Clock.fixed(Instant.parse("2026-12-29T12:00:00Z"), ZoneOffset.UTC);

        when(entityManager.createQuery(anyString(), eq(SubstituicaoRodizio.class))).thenReturn(query);
        when(query.setParameter(anyString(), any())).thenReturn(query);
        when(query.getResultList()).thenReturn(List.of());

        EncerramentoRodizioService service = new EncerramentoRodizioService(entityManager, clock);
        assertEquals(0, service.concluirEncerradas());
    }
}