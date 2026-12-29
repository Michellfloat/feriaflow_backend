package api.system.feriaflow.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import api.system.feriaflow.model.SubstituicaoRodizio;
import api.system.feriaflow.model.enums.StatusSubstituicao;
import jakarta.persistence.EntityManager;

/**
 * Conclui automaticamente substituições da Escala Rodízio cuja data final já encerrou (dataFim < hoje).
 */
@Service
public class EncerramentoRodizioService {

    private static final Logger log = LoggerFactory.getLogger(EncerramentoRodizioService.class);

    private final EntityManager entityManager;
    private final Clock clock;

    public EncerramentoRodizioService(EntityManager entityManager, Clock clock) {
        this.entityManager = entityManager;
        this.clock = clock;
    }

    @Transactional
    public int concluirEncerradas() {
        LocalDate hoje = LocalDate.now(clock);
        List<SubstituicaoRodizio> vencidas = entityManager.createQuery("""
                SELECT s FROM SubstituicaoRodizio s
                WHERE s.status = :statusAtiva
                  AND s.dataFim < :hoje
                ORDER BY s.dataFim ASC, s.id ASC
                """, SubstituicaoRodizio.class)
                .setParameter("statusAtiva", StatusSubstituicao.ATIVA)
                .setParameter("hoje", hoje)
                .getResultList();

        for (SubstituicaoRodizio sub : vencidas) {
            sub.setStatus(StatusSubstituicao.CONCLUIDA);
        }

        if (!vencidas.isEmpty()) {
            log.info("Escala Rodízio: {} substituição(ões) marcada(s) como CONCLUIDA (referência {}).",
                    vencidas.size(), hoje);
        }
        return vencidas.size();
    }
}