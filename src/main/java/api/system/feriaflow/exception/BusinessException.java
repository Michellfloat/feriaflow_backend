package api.system.feriaflow.exception;

import org.springframework.http.HttpStatus;

/**
 * Violação de regra de negócio. Carrega um código estável (para o front tratar sem depender do texto).
 */
public class BusinessException extends RuntimeException {

    private final HttpStatus status;
    private final String codigo;

    public BusinessException(String message) {
        this(HttpStatus.BAD_REQUEST, "REGRA_DE_NEGOCIO", message);
    }

    public BusinessException(HttpStatus status, String codigo, String message) {
        super(message);
        this.status = status;
        this.codigo = codigo;
    }

    /** Conflito com o estado atual do sistema (HTTP 409). */
    public static BusinessException conflito(String codigo, String message) {
        return new BusinessException(HttpStatus.CONFLICT, codigo, message);
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCodigo() {
        return codigo;
    }
}
