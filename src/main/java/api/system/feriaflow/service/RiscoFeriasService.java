package api.system.feriaflow.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import api.system.feriaflow.dto.response.RiscoFeriasDTO;
import api.system.feriaflow.dto.response.RiscoFeriasDTO.ItemRiscoFerias;
import api.system.feriaflow.dto.response.RiscoFeriasDTO.NivelRisco;
import api.system.feriaflow.dto.response.SaldoFeriasResponseDTO;
import api.system.feriaflow.exception.BusinessException;
import api.system.feriaflow.exception.ResourceNotFoundException;
import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.repository.SetorRepository;
import api.system.feriaflow.security.UsuarioPrincipal;
import jakarta.persistence.EntityManager;

@Service
public class RiscoFeriasService {

    private static final int MIN_DIAS_LIMITE = 1;
    private static final int MAX_DIAS_LIMITE = 365;
    private static final int LIMITE_CRITICO = 30;
    private static final int LIMITE_ALERTA = 60;

    private final EntityManager entityManager;
    private final SetorRepository setorRepository;
    private final AutorizacaoService autorizacao;
    private final RegrasCltService regrasClt;
    private final Clock clock;

    public RiscoFeriasService(EntityManager entityManager, SetorRepository setorRepository,
            AutorizacaoService autorizacao, RegrasCltService regrasClt, Clock clock) {
        this.entityManager = entityManager;
        this.setorRepository = setorRepository;
        this.autorizacao = autorizacao;
        this.regrasClt = regrasClt;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public RiscoFeriasDTO consultar(UsuarioPrincipal principal, Long setorId, int diasLimite, LocalDate referencia) {
        if (diasLimite < MIN_DIAS_LIMITE || diasLimite > MAX_DIAS_LIMITE) {
            throw new BusinessException("A janela de dias limite deve ficar entre "
                    + MIN_DIAS_LIMITE + " e " + MAX_DIAS_LIMITE + ".");
        }

        LocalDate ref = referencia != null ? referencia : LocalDate.now(clock);
        List<Usuario> colaboradores = carregarColaboradoresAutorizados(principal, setorId);
        if (colaboradores.isEmpty()) {
            return new RiscoFeriasDTO(ref, diasLimite, true, 0, 0, 0, 0, 0, 0, 0, 0, List.of());
        }

        boolean cltHabilitada = true;
        int avaliados = 0;
        int semDataAdmissao = 0;
        int vencidos = 0;
        int criticos = 0;
        int alerta = 0;
        int atencao = 0;
        int comPendente = 0;
        List<ItemRiscoFerias> itens = new ArrayList<>();

        for (Usuario u : colaboradores) {
            if (u.getDataAdmissao() == null) {
                semDataAdmissao++;
                continue;
            }

            SaldoFeriasResponseDTO saldoResp = regrasClt.saldo(u, ref);
            if (!saldoResp.cltHabilitada()) {
                cltHabilitada = false;
                break;
            }
            avaliados++;

            for (var p : saldoResp.periodos()) {
                if (p.saldo() <= 0 || p.concessivoFim() == null) {
                    continue;
                }

                long diasParaVencer = ChronoUnit.DAYS.between(ref, p.concessivoFim());
                boolean estaVencido = p.vencido() || diasParaVencer < 0;
                if (!estaVencido && diasParaVencer > diasLimite) {
                    continue;
                }

                NivelRisco nivel;
                if (estaVencido) {
                    nivel = NivelRisco.VENCIDO;
                    vencidos++;
                } else if (diasParaVencer <= LIMITE_CRITICO) {
                    nivel = NivelRisco.CRITICO;
                    criticos++;
                } else if (diasParaVencer <= LIMITE_ALERTA) {
                    nivel = NivelRisco.ALERTA;
                    alerta++;
                } else {
                    nivel = NivelRisco.ATENCAO;
                    atencao++;
                }

                boolean coberturaPendente = p.pendentes() >= p.saldo();
                if (coberturaPendente) {
                    comPendente++;
                }

                itens.add(new ItemRiscoFerias(
                        u.getId(),
                        u.getNome(),
                        u.getEmail(),
                        u.getSetor() != null ? u.getSetor().getId() : null,
                        u.getSetor() != null ? u.getSetor().getNome() : null,
                        u.getCargo() != null ? u.getCargo().getId() : null,
                        u.getCargo() != null ? u.getCargo().getNome() : null,
                        p.inicio(),
                        p.fim(),
                        p.concessivoFim(),
                        diasParaVencer,
                        nivel,
                        p.direitoDias(),
                        p.aprovados(),
                        p.pendentes(),
                        p.saldo(),
                        p.fracoes(),
                        coberturaPendente));
            }
        }

        if (!cltHabilitada) {
            return new RiscoFeriasDTO(ref, diasLimite, false, 0, semDataAdmissao, 0, 0, 0, 0, 0, 0, List.of());
        }

        itens.sort(Comparator
                .comparingInt((ItemRiscoFerias i) -> i.nivel().ordinal())
                .thenComparingLong(ItemRiscoFerias::diasParaVencer)
                .thenComparing(ItemRiscoFerias::usuarioNome, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)));

        return new RiscoFeriasDTO(
                ref,
                diasLimite,
                true,
                avaliados,
                semDataAdmissao,
                vencidos,
                criticos,
                alerta,
                atencao,
                itens.size(),
                comPendente,
                itens);
    }

    private List<Usuario> carregarColaboradoresAutorizados(UsuarioPrincipal principal, Long setorId) {
        if (setorId != null) {
            autorizacao.exigirGestaoDoSetor(principal, setorId);
            if (!setorRepository.existsById(setorId)) {
                throw new ResourceNotFoundException("Setor não encontrado com ID: " + setorId);
            }
            return entityManager.createQuery("""
                    SELECT u FROM Usuario u
                    LEFT JOIN FETCH u.cargo
                    JOIN FETCH u.setor s
                    WHERE u.ativo = true AND s.id = :setorId
                    ORDER BY u.nome ASC
                    """, Usuario.class)
                    .setParameter("setorId", setorId)
                    .getResultList();
        }

        if (principal.isAdmin()) {
            return entityManager.createQuery("""
                    SELECT u FROM Usuario u
                    LEFT JOIN FETCH u.cargo
                    JOIN FETCH u.setor s
                    WHERE u.ativo = true
                    ORDER BY u.nome ASC
                    """, Usuario.class)
                    .getResultList();
        }

        Set<Long> setoresGeridos = autorizacao.setoresGeridos(principal);
        if (setoresGeridos.isEmpty()) {
            return List.of();
        }
        return entityManager.createQuery("""
                SELECT u FROM Usuario u
                LEFT JOIN FETCH u.cargo
                JOIN FETCH u.setor s
                WHERE u.ativo = true AND s.id IN :setorIds
                ORDER BY u.nome ASC
                """, Usuario.class)
                .setParameter("setorIds", setoresGeridos)
                .getResultList();
    }
}