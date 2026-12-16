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
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import api.system.feriaflow.dto.response.AuditoriaResponseDTO;
import api.system.feriaflow.dto.response.PageResponse;
import api.system.feriaflow.model.Auditoria;
import api.system.feriaflow.model.enums.AcaoAuditoria;
import api.system.feriaflow.repository.AuditoriaRepository;
import api.system.feriaflow.security.UsuarioPrincipal;
import jakarta.persistence.criteria.Predicate;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Registra ações relevantes com IP de origem e User-Agent extraídos da requisição HTTP atual.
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

    /** Participa da transação atual: ou a ação e o registro são gravados juntos, ou nenhum dos dois. */
    @Transactional
    public void registrar(UsuarioPrincipal ator, AcaoAuditoria acao, String entidade, Long entidadeId, Long setorId,
            String detalhes) {
        registrarInterno(ator != null ? ator.id() : null, ator != null ? ator.nome() : "Sistema",
                acao, entidade, entidadeId, setorId, detalhes);
    }

    /**
     * Grava evento em transação independente (REQUIRES_NEW), útil para registrar falhas de autenticação
     * antes do lançamento de exceções que causam rollback da transação chamadora.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void registrarEventoSeguranca(Long atorId, String atorNome, AcaoAuditoria acao, String entidade,
            Long entidadeId, String detalhes) {
        String nome = (atorNome != null && !atorNome.isBlank()) ? limitar(atorNome.trim(), 150) : "Sistema";
        registrarInterno(atorId, nome, acao, entidade, entidadeId, null, detalhes);
    }

    private void registrarInterno(Long atorId, String atorNome, AcaoAuditoria acao, String entidade,
            Long entidadeId, Long setorId, String detalhes) {
        ContextoRede rede = extrairContextoRede();
        repository.save(Auditoria.builder()
                .ocorridoEm(LocalDateTime.now(clock))
                .atorId(atorId)
                .atorNome(atorNome)
                .acao(acao)
                .entidade(entidade)
                .entidadeId(entidadeId)
                .setorId(setorId)
                .detalhes(detalhes)
                .ipOrigem(rede.ip())
                .userAgent(rede.userAgent())
                .build());
    }

    @Transactional(readOnly = true)
    public PageResponse<AuditoriaResponseDTO> consultar(AcaoAuditoria acao, Long setorId, String entidade,
            LocalDate de, LocalDate ate, int page, int size) {
        return consultar(acao, setorId, entidade, null, de, ate, page, size);
    }

    @Transactional(readOnly = true)
    public PageResponse<AuditoriaResponseDTO> consultar(AcaoAuditoria acao, Long setorId, String entidade,
            String busca, LocalDate de, LocalDate ate, int page, int size) {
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
            if (busca != null && !busca.isBlank()) {
                String like = "%" + busca.trim().toLowerCase() + "%";
                filtros.add(cb.or(
                        cb.like(cb.lower(root.get("atorNome")), like),
                        cb.like(cb.lower(cb.coalesce(root.get("detalhes"), "")), like),
                        cb.like(cb.lower(cb.coalesce(root.get("ipOrigem"), "")), like)));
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
                a.getAtorNome(), a.getAcao(), a.getEntidade(), a.getEntidadeId(), a.getSetorId(), a.getDetalhes(),
                a.getIpOrigem()));
    }

    public static String obterIpAtual() {
        return extrairContextoRede().ip();
    }

    private static ContextoRede extrairContextoRede() {
        var attrs = RequestContextHolder.getRequestAttributes();
        if (!(attrs instanceof ServletRequestAttributes servletAttrs)) {
            return new ContextoRede(null, null);
        }
        HttpServletRequest req = servletAttrs.getRequest();
        String ip = req.getHeader("X-Real-IP");
        if (ip == null || ip.isBlank()) {
            String xff = req.getHeader("X-Forwarded-For");
            if (xff != null && !xff.isBlank()) {
                ip = xff.split(",")[0].trim();
            }
        }
        if (ip == null || ip.isBlank()) {
            ip = req.getRemoteAddr();
        }
        String ua = req.getHeader(HttpHeaders.USER_AGENT);
        return new ContextoRede(limitar(ip, 64), limitar(ua, 300));
    }

    private static String limitar(String valor, int max) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        String limpo = valor.trim();
        return limpo.length() <= max ? limpo : limpo.substring(0, max);
    }

    private record ContextoRede(String ip, String userAgent) {
    }
}