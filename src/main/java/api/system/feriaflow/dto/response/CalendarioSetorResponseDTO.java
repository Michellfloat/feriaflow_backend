package api.system.feriaflow.dto.response;

import java.time.LocalDate;
import java.util.List;

/** Dados para a visão timeline/Gantt do gestor. */
public record CalendarioSetorResponseDTO(
        Long setorId,
        String setorNome,
        Integer limiteSimultaneo,
        LocalDate inicio,
        LocalDate fim,
        List<FeriasResponseDTO> ferias,
        List<OcupacaoDia> ocupacao,
        List<FeriadoResponseDTO> feriados) {

    /**
     * Ocupação de um dia (só dias com alguém fora).
     * limiteAtingido: aprovadas >= limite. conflitoPotencial: aprovadas + pendentes > limite
     * (aprovar todos os pendentes estouraria o limite).
     */
    public record OcupacaoDia(LocalDate data, int aprovadas, int pendentes, boolean limiteAtingido,
            boolean conflitoPotencial) {
    }
}