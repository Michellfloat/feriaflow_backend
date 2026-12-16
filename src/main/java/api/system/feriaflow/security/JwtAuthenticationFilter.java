package api.system.feriaflow.security;

import java.io.IOException;
import java.util.Set;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.filter.OncePerRequestFilter;

import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.repository.UsuarioRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import tools.jackson.databind.ObjectMapper;

/**
 * Autentica o JWT Bearer e bloqueia endpoints de negócio enquanto o usuário não concluir
 * a troca obrigatória de senha no primeiro acesso.
 */
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String PREFIXO = "Bearer ";
    private static final Set<String> ROTAS_LIBERADAS_PRIMEIRO_ACESSO = Set.of(
            "/api/auth/me",
            "/api/auth/refresh",
            "/api/auth/logout",
            "/api/auth/primeiro-acesso",
            "/api/auth/alterar-senha",
            "/api/auth/config");

    private final JwtService jwtService;
    private final UsuarioRepository usuarioRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public JwtAuthenticationFilter(JwtService jwtService, UsuarioRepository usuarioRepository) {
        this.jwtService = jwtService;
        this.usuarioRepository = usuarioRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        boolean deveTrocarSenha = false;

        if (header != null && header.startsWith(PREFIXO)
                && SecurityContextHolder.getContext().getAuthentication() == null) {

            Usuario usuario = jwtService.validar(header.substring(PREFIXO.length()).trim())
                    .flatMap(usuarioRepository::findByIdComSetor)
                    .filter(Usuario::getAtivo)
                    .orElse(null);

            if (usuario != null) {
                deveTrocarSenha = Boolean.TRUE.equals(usuario.getDeveTrocarSenha());
                UsuarioPrincipal principal = UsuarioPrincipal.de(usuario);
                var auth = UsernamePasswordAuthenticationToken.authenticated(principal, null,
                        principal.getAuthorities());
                auth.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                SecurityContextHolder.getContext().setAuthentication(auth);
            }
        }

        if (deveTrocarSenha && !HttpMethod.OPTIONS.matches(request.getMethod())) {
            String path = request.getRequestURI();
            if (!ROTAS_LIBERADAS_PRIMEIRO_ACESSO.contains(path) && !path.startsWith("/actuator/health")) {
                ProblemDetail problema = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN,
                        "É obrigatório definir uma nova senha no primeiro acesso antes de utilizar o sistema.");
                problema.setTitle("Troca de senha obrigatória");
                problema.setProperty("codigo", "TROCA_SENHA_OBRIGATORIA");
                response.setStatus(HttpStatus.FORBIDDEN.value());
                response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
                response.setCharacterEncoding("UTF-8");
                objectMapper.writeValue(response.getWriter(), problema);
                return;
            }
        }

        chain.doFilter(request, response);
    }
}