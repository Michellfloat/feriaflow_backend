package api.system.feriaflow.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Respostas 401/403 geradas pelo filtro de segurança, no mesmo formato (ProblemDetail) do restante da API. */
@Component
public class SecurityErrorHandlers implements AuthenticationEntryPoint, AccessDeniedHandler {

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException ex)
            throws IOException {
        escrever(response, 401, "Unauthorized", "Autenticação necessária ou token inválido/expirado.",
                "NAO_AUTENTICADO");
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException ex)
            throws IOException {
        escrever(response, 403, "Forbidden", "Você não tem permissão para executar esta ação.", "ACESSO_NEGADO");
    }

    // Textos fixos (sem entrada do usuário): seguro montar o JSON diretamente.
    private void escrever(HttpServletResponse response, int status, String title, String detail, String codigo)
            throws IOException {
        response.setStatus(status);
        response.setContentType("application/problem+json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"type\":\"about:blank\",\"title\":\"" + title + "\",\"status\":" + status
                + ",\"detail\":\"" + detail + "\",\"codigo\":\"" + codigo + "\"}");
    }
}
