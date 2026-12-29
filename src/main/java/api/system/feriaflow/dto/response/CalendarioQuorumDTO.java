package api.system.feriaflow.dto.response;

import java.time.LocalDate;
import java.util.List;

/**
 * Visão consolidada do quórum mínimo por classe e por dia no calendário do setor.
 * Inclui em {@code dias} apenas datas com férias aprovadas, pendentes, violação ou risco pendente.
 */
public record CalendarioQuorumDTO(
        Long setorId,
        String setorNome,
        LocalDate inicio,
        LocalDate fim,
        List<ResumoCargoQuorum> cargos,
        List<DiaQuorum> dias) {

    public record ResumoCargoQuorum(
            Long cargoId,
            String cargoNome,
            String cargoSigla,
            int nivelHierarquico,
            int quorumMinimo,
            int totalAtivos,
            int diasAbaixoQuorum,
            int diasRiscoPendente) {
    }

    public record DiaQuorum(
            LocalDate data,
            boolean possuiViolacao,
            boolean possuiRiscoPendente,
            List<CargoNoDia> cargos) {
    }

    public record CargoNoDia(
            Long cargoId,
            String cargoNome,
            String cargoSigla,
            int nivelHierarquico,
            int quorumMinimo,
            int totalAtivos,
            int emFeriasAprovadas,
            int pendentes,
            int ativosRestantes,
            int ativosSeTodasAprovadas,
            boolean abaixoQuorum,
            boolean riscoPendente,
            List<String> ausentesAprovados,
            List<String> ausentesPendentes) {
    }
}