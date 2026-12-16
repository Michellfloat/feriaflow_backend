package api.system.feriaflow.model;

import java.time.LocalDateTime;

import api.system.feriaflow.model.enums.AcaoAuditoria;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Registro imutável de uma ação relevante. Não estende BaseEntity: nunca é atualizado. */
@Entity
@Table(name = "auditoria")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Auditoria {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "ocorrido_em", nullable = false)
    private LocalDateTime ocorridoEm;

    @Column(name = "ator_id")
    private Long atorId;

    @Column(name = "ator_nome", nullable = false, length = 150)
    private String atorNome;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private AcaoAuditoria acao;

    @Column(nullable = false, length = 40)
    private String entidade;

    @Column(name = "entidade_id")
    private Long entidadeId;

    @Column(name = "setor_id")
    private Long setorId;

    @Column(columnDefinition = "TEXT")
    private String detalhes;

    @Column(name = "ip_origem", length = 64)
    private String ipOrigem;

    @Column(name = "user_agent", length = 300)
    private String userAgent;
}