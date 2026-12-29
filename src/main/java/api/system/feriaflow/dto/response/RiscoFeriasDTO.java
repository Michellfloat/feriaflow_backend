package api.system.feriaflow.dto.response;

import java.time.LocalDate;
import java.util.List;

/**
 * Consolida colaboradores ativos com saldo em aberto cujo período concessivo está vencido
 * ou prestes a vencer dentro da janela {@code diasLimite}.
 */
public record RiscoFeriasDTO(
        LocalDate referencia,
        int diasLimite,
        boolean cltHabilitada,
        int totalColaboradoresAvaliados,
        int totalSemDataAdmissao,
        int totalVencidos,
        int totalCriticos,
        int totalAlerta,
        int totalAtencao,
        int totalEmRisco,
        int totalComPendente,
        List<ItemRiscoFerias> itens) {

    public enum NivelRisco {
        VENCIDO,
        CRITICO,
        ALERTA,
        ATENCAO
    }

    public record ItemRiscoFerias(
            Long usuarioId,
            String usuarioNome,
            String usuarioEmail,
            Long setorId,
            String setorNome,
            Long cargoId,
            String cargoNome,
            LocalDate aquisitivoInicio,
            LocalDate aquisitivoFim,
            LocalDate concessivoFim,
            long diasParaVencer,
            NivelRisco nivel,
            long direitoDias,
            long aprovados,
            long pendentes,
            long saldo,
            long fracoes,
            boolean coberturaPendente) {
    }
}