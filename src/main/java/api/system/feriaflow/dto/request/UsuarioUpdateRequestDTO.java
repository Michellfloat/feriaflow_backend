package api.system.feriaflow.dto.request;

import java.time.LocalDate;

import api.system.feriaflow.model.enums.Perfil;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;

/** Atualização completa (PUT): setorId/cargoId nulos desvinculam o usuário. */
public record UsuarioUpdateRequestDTO(
        @NotBlank(message = "O nome é obrigatório")
        @Size(max = 150, message = "O nome deve ter no máximo 150 caracteres")
        String nome,

        @NotBlank(message = "O e-mail é obrigatório")
        @Email(message = "E-mail inválido")
        @Size(max = 150, message = "O e-mail deve ter no máximo 150 caracteres")
        String email,

        @NotNull(message = "O perfil é obrigatório")
        Perfil perfil,

        Long setorId,

        Long cargoId,

        @NotNull(message = "O campo ativo é obrigatório")
        Boolean ativo,

        @PastOrPresent(message = "A data de admissão não pode ser futura")
        LocalDate dataAdmissao) {

    /** Retrocompatibilidade com chamadas anteriores à V5 (sem cargoId). */
    public UsuarioUpdateRequestDTO(String nome, String email, Perfil perfil, Long setorId, Boolean ativo,
            LocalDate dataAdmissao) {
        this(nome, email, perfil, setorId, null, ativo, dataAdmissao);
    }

    /** Retrocompatibilidade com chamadas anteriores à V3. */
    public UsuarioUpdateRequestDTO(String nome, String email, Perfil perfil, Long setorId, Boolean ativo) {
        this(nome, email, perfil, setorId, null, ativo, null);
    }
}