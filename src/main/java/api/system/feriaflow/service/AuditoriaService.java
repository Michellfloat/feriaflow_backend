package api.system.feriaflow.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import api.system.feriaflow.dto.response.AuditoriaResponseDTO;
import api.system.feriaflow.dto.response.PageResponse;
import api.system.feriaflow.model.Auditoria;
import api.system.feriaflow.model.enums.AcaoAuditoria;
import api.system.feriaflow.repository.AuditoriaRepository;
import api.system.feriaflow.security.UsuarioPrincipal;
import jakarta.persistence.criteria.Predicate;

/**
 * Registra aÃ§Ãµes relevantes. {@link #registrar} participa da transaÃ§Ã£o de quem chama: ou a aÃ§Ã£o e o seu registro
 * sÃ£o gravados juntos, ou nenhum dos dois.
 */
@Service
public class AuditoriaService {

    private static final int TAMANHO_MAXIMO_PAGINA = 100;

    private final AuditoriaRepository repository;
    private final Clock clock;

    public AuditoriaService(AuditoriaRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /** {@code ator} nulo = aÃ§Ã£o do prÃ³prio sistema (ex.: cadastro pÃºblico ainda sem autenticaÃ§Ã£o). */
    @Transactional
    public void registrar(UsuarioPrincipal ator, AcaoAuditoria acao, String entidade, Long entidadeId, Long setorId,
            String detalhes) {
        repository.save(Auditoria.builder()
                .ocorridoEm(LocalDateTime.now(clock))
                .atorId(ator != null ? ator.id() : null)
                .atorNome(ator != null ? ator.nome() : "Sistema")
                .acao(acao)
                .entidade(entidade)
                .entidadeId(entidadeId)
                .setorId(setorId)
                .detalhes(detalhes)
                .build());
    }

    @Transactional(readOnly = true)
    public PageResponse<AuditoriaResponseDTO> consultar(AcaoAuditoria acao, Long setorId, String entidade,
            LocalDate de, LocalDate ate, int page, int size) {
        Specification<Auditoria> spec = (root, query, cb) -> {
            List<Predicate> filtros = new ArrayList<>();
            if (acao != null) {
                filtros.add(cb.equal(root.get("acao"), acao));
            }
            if (setorId != null) {
                filtros.add(cb.equal(root.get("setorId"), setorId));
            }
            if (entidade != null && !entidade.isBlank()) {
                filtros.add(cb.equal(root.get("entidade"), entidade.trim()));
            }
            if (de != null) {
                filtros.add(cb.greaterThanOrEqualTo(root.<LocalDateTime>get("ocorridoEm"), de.atStartOfDay()));
            }
            if (ate != null) {
                filtros.add(cb.lessThan(root.<LocalDateTime>get("ocorridoEm"), ate.plusDays(1).atStartOfDay()));
            }
            return cb.and(filtros.toArray(new Predicate[0]));
        };
        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), TAMANHO_MAXIMO_PAGINA),
                Sort.by(Sort.Direction.DESC, "ocorridoEm").and(Sort.by(Sort.Direction.DESC, "id")));
        Page<Auditoria> resultado = repository.findAll(spec, pageable);
        return PageResponse.de(resultado, a -> new AuditoriaResponseDTO(a.getId(), a.getOcorridoEm(), a.getAtorId(),
                a.getAtorNome(), a.getAcao(), a.getEntidade(), a.getEntidadeId(), a.getSetorId(), a.getDetalhes()));
    }
}