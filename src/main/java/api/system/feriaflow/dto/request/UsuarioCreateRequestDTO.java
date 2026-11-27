package api.system.feriaflow.dto.request;

import java.time.LocalDate;

import api.system.feriaflow.model.enums.Perfil;
import api.system.feriaflow.validation.SenhaForte;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;

public record UsuarioCreateRequestDTO(
        @NotBlank(message = "O nome é obrigatório")
        @Size(max = 150, message = "O nome deve ter no máximo 150 caracteres")
        String nome,

        @NotBlank(message = "O e-mail é obrigatório")
        @Email(message = "E-mail inválido")
        @Size(max = 150, message = "O e-mail deve ter no máximo 150 caracteres")
        String email,

        @NotBlank(message = "A senha é obrigatória")
        @Size(min = 8, max = 72, message = "A senha deve ter entre 8 e 72 caracteres")
        @SenhaForte
        String senha,

        @NotNull(message = "O perfil é obrigatório")
        Perfil perfil,

        Long setorId,

        @PastOrPresent(message = "A data de admissÃ£o nÃ£o pode ser futura")
        LocalDate dataAdmissao) {
}
