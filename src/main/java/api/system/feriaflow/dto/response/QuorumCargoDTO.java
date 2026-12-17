package api.system.feriaflow.dto.response;

public record QuorumCargoDTO(
        Long cargoId,
        String cargoNome,
        String cargoSigla,
        Integer nivelHierarquico,
        Integer quorumMinimo,
        Integer totalAtivos,
        Integer emFeriasHoje,
        Integer ativosHoje,
        boolean abaixoDoQuorumHoje) {
}