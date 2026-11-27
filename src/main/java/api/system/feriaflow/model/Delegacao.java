package api.system.feriaflow.model;

import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

/** DelegaÃ§Ã£o temporÃ¡ria do poder de aprovar/rejeitar fÃ©rias de um setor. */
@Entity
@Table(name = "delegacoes")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@SuperBuilder
public class Delegacao extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "setor_id", nullable = false)
    private Setor setor;

    /** Gestor do setor no momento da concessÃ£o. A delegaÃ§Ã£o perde efeito se o gestor do setor mudar. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "gestor_id", nullable = false)
    private Usuario gestor;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "substituto_id", nullable = false)
    private Usuario substituto;

    @Column(name = "data_inicio", nullable = false)
    private LocalDate dataInicio;

    @Column(name = "data_fim", nullable = false)
    private LocalDate dataFim;

    @Column(nullable = false)
    @Builder.Default
    private Boolean ativa = true;

    public boolean vigenteEm(LocalDate data) {
        return Boolean.TRUE.equals(ativa) && !data.isBefore(dataInicio) && !data.isAfter(dataFim);
    }
}