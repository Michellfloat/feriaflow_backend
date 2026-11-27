package api.system.feriaflow.dto.response;

import java.time.LocalDateTime;

public record SetorResponseDTO(
    Long id,
    String nome,
    Integer limiteSimultaneo,
    Long gestorId,
    String gestorNome,
    LocalDateTime criadoEm
) {}
