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
        @SenhaForte
        String senha,

        @NotNull(message = "O perfil é obrigatório")
        Perfil perfil,

        Long setorId,

        Long cargoId,

        @PastOrPresent(message = "A data de admissão não pode ser futura")
        LocalDate dataAdmissao) {

    /** Retrocompatibilidade com chamadas anteriores à V5 (sem cargoId). */
    public UsuarioCreateRequestDTO(String nome, String email, String senha, Perfil perfil, Long setorId,
            LocalDate dataAdmissao) {
        this(nome, email, senha, perfil, setorId, null, dataAdmissao);
    }

    /** Retrocompatibilidade com chamadas anteriores à V3. */
    public UsuarioCreateRequestDTO(String nome, String email, String senha, Perfil perfil, Long setorId) {
        this(nome, email, senha, perfil, setorId, null, null);
    }
}