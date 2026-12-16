package api.system.feriaflow.dto.response;

/** Candidato hierarquicamente elegível para substituir um titular no setor. */
public record ElegivelRodizioDTO(
        Long usuarioId,
        String nome,
        String email,
        String cargoNome,
        String cargoSigla,
        Integer cargoNivel,
        boolean jaAssumiuNoCiclo,
        boolean disponivelNoPeriodo,
        String motivoIndisponibilidade) {
}