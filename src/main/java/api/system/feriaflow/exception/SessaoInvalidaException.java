package api.system.feriaflow.exception;

/** Refresh token ausente, expirado, revogado ou reutilizado. Sempre 401; o front volta para o login. */
public class SessaoInvalidaException extends RuntimeException {

    public SessaoInvalidaException(String mensagem) {
        super(mensagem);
    }
}