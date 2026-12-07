package api.system.feriaflow.security;

import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import api.system.feriaflow.config.AppProperties;
import api.system.feriaflow.exception.BusinessException;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Defesa contra CSRF nos endpoints autenticados por cookie (/refresh e /logout): o navegador sempre envia o
 * cabeÃ§alho Origin em POST entre origens, e ele precisa estar na lista de origens permitidas (CORS). Soma-se ao
 * SameSite do cookie e ao Path restrito.
 */
@Component
public class OrigemConfiavel {

    private final Set<String> permitidas;

    public OrigemConfiavel(AppProperties props) {
        this.permitidas = props.cors().allowedOrigins().stream().map(o -> o.trim().replaceAll("/+$", ""))
                .collect(Collectors.toUnmodifiableSet());
    }

    public void exigir(HttpServletRequest request) {
        String origem = request.getHeader("Origin");
        // Sem Origin = cliente que nÃ£o Ã© navegador (ele nÃ£o carrega o cookie da vÃ­tima); com Origin, tem de bater.
        if (origem != null && !permitidas.contains(origem.trim().replaceAll("/+$", ""))) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "ORIGEM_NAO_PERMITIDA",
                    "Origem nÃ£o autorizada para esta operaÃ§Ã£o.");
        }
    }
}