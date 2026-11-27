package api.system.feriaflow.dto.request;

import api.system.feriaflow.validation.SenhaForte;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Cadastro pÃºblico: sempre cria um COLABORADOR sem setor. */
public record RegistroRequestDTO(
        @NotBlank(message = "O nome Ã© obrigatÃ³rio")
        @Size(min = 2, max = 150, message = "O nome deve ter entre 2 e 150 caracteres")
        String nome,

        @NotBlank(message = "O e-mail Ã© obrigatÃ³rio")
        @Email(message = "E-mail invÃ¡lido")
        @Size(max = 150, message = "O e-mail deve ter no mÃ¡ximo 150 caracteres")
        String email,

        @NotBlank(message = "A senha Ã© obrigatÃ³ria")
        @Size(min = 8, max = 72, message = "A senha deve ter entre 8 e 72 caracteres")
        @SenhaForte
        String senha,

        @NotBlank(message = "Confirme a senha")
        String confirmarSenha) {
}