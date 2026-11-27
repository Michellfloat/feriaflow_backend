package api.system.feriaflow.dto.response;

import java.time.Instant;

public record LoginResponseDTO(String token, String tipo, Instant expiraEm, UsuarioResponseDTO usuario) {
}
