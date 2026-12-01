package api.system.feriaflow.dto.response;

import api.system.feriaflow.model.enums.Perfil;

/** Dados mínimos de um integrante do setor (sem e-mail pessoal sensível além do necessário para identificar). */
public record MembroResponseDTO(Long id, String nome, String email, Perfil perfil) {
}