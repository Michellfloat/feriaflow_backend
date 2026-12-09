package api.system.feriaflow.dto.request;

import jakarta.validation.constraints.NotBlank;

/** {@code lembrar}: "Manter conectado" (cookie persistente de até 30 dias em vez de cookie de sessão). */
public record LoginRequestDTO(
        @NotBlank(message = "O e-mail é obrigatório") String email,
        @NotBlank(message = "A senha é obrigatória") String senha,
        Boolean lembrar) {

    /** Retrocompatibilidade: chamadas que não informam "manter conectado". */
    public LoginRequestDTO(String email, String senha) {
        this(email, senha, false);
    }
}