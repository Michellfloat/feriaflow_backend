package api.system.feriaflow.model;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

import api.system.feriaflow.exception.BusinessException;
import api.system.feriaflow.model.enums.StatusFerias;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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

@Entity
@Table(name = "solicitacoes_ferias")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@SuperBuilder
public class SolicitacaoFerias extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    /** Snapshot do setor do colaborador no momento do pedido. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "setor_id", nullable = false)
    private Setor setor;

    @Column(name = "data_inicio", nullable = false)
    private LocalDate dataInicio;

    @Column(name = "data_fim", nullable = false)
    private LocalDate dataFim;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private StatusFerias status = StatusFerias.PENDENTE;

    @Column(name = "motivo_rejeicao")
    private String motivoRejeicao;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "decidido_por_id")
    private Usuario decididoPor;

    @Column(name = "decidido_em")
    private LocalDateTime decididoEm;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cancelado_por_id")
    private Usuario canceladoPor;

    @Column(name = "cancelado_em")
    private LocalDateTime canceladoEm;

    @Column(name = "motivo_cancelamento")
    private String motivoCancelamento;

    /** Início do período aquisitivo (CLT) ao qual os dias foram debitados; nulo se a CLT estava desligada. */
    @Column(name = "periodo_aquisitivo_inicio")
    private LocalDate periodoAquisitivoInicio;

    /** Dias corridos, incluindo o primeiro e o último. */
    public long totalDias() {
        return ChronoUnit.DAYS.between(dataInicio, dataFim) + 1;
    }

    public void aprovar(Usuario por, LocalDateTime agora) {
        exigirPendente();
        this.status = StatusFerias.APROVADA;
        this.decididoPor = por;
        this.decididoEm = agora;
        this.motivoRejeicao = null;
    }

    public void rejeitar(Usuario por, String motivo, LocalDateTime agora) {
        exigirPendente();
        this.status = StatusFerias.REJEITADA;
        this.decididoPor = por;
        this.decididoEm = agora;
        this.motivoRejeicao = motivo;
    }

    public void cancelar() {
        exigirPendente();
        this.status = StatusFerias.CANCELADA;
    }

    /** Cancelamento exclusivo da gestão para férias já aprovadas que ainda não começaram. */
    public void cancelarAprovada(Usuario por, String motivo, LocalDateTime agora, LocalDate hoje) {
        if (status != StatusFerias.APROVADA) {
            throw BusinessException.conflito("FERIAS_STATUS_INVALIDO",
                    "Apenas solicitações aprovadas podem ser canceladas por esta ação (status atual: " + status + ").");
        }
        if (!dataInicio.isAfter(hoje)) {
            throw BusinessException.conflito("PERIODO_JA_INICIADO",
                    "Não é possível cancelar férias já iniciadas ou com início na data de hoje.");
        }
        this.status = StatusFerias.CANCELADA;
        this.canceladoPor = por;
        this.canceladoEm = agora;
        this.motivoCancelamento = motivo;
    }

    private void exigirPendente() {
        if (status != StatusFerias.PENDENTE) {
            throw BusinessException.conflito("FERIAS_STATUS_INVALIDO",
                    "Apenas solicitações pendentes podem ser alteradas (status atual: " + status + ").");
        }
    }
}