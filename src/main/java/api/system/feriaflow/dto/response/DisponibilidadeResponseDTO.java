package api.system.feriaflow.dto.response;

import java.time.LocalDate;

/**
 * Pré-validação para a tela "Solicitar Férias": mostra a quantidade de dias e se o pedido seria aceito,
 * sem criar nada. {@code codigo}/{@code mensagem} vêm preenchidos quando {@code disponivel} é falso.
 * {@code alertaQuorum} indica violação contra férias já aprovadas; {@code alertaConcorrencia} indica risco
 * somando outras solicitações pendentes da mesma classe no período.
 */
public record DisponibilidadeResponseDTO(
        LocalDate dataInicio,
        LocalDate dataFim,
        long dias,
        boolean disponivel,
        String codigo,
        String mensagem,
        String alertaQuorum,
        String alertaConcorrencia) {

    /** Retrocompatibilidade com chamadas da V7/P1. */
    public DisponibilidadeResponseDTO(LocalDate dataInicio, LocalDate dataFim, long dias,
            boolean disponivel, String codigo, String mensagem, String alertaQuorum) {
        this(dataInicio, dataFim, dias, disponivel, codigo, mensagem, alertaQuorum, null);
    }

    /** Retrocompatibilidade com chamadas anteriores à V7. */
    public DisponibilidadeResponseDTO(LocalDate dataInicio, LocalDate dataFim, long dias,
            boolean disponivel, String codigo, String mensagem) {
        this(dataInicio, dataFim, dias, disponivel, codigo, mensagem, null, null);
    }
}