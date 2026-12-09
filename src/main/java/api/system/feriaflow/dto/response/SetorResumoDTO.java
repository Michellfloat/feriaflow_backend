package api.system.feriaflow.dto.response;

public record SetorResumoDTO(
        Long id,
        String nome,
        Integer limiteSimultaneo,
        boolean podeGerenciar) {
}