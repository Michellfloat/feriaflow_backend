package api.system.feriaflow.security;

import java.util.Collection;
import java.util.List;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.model.enums.Perfil;

/** Usuário autenticado da requisição. Carregado do banco a cada request (perfil/ativo sempre atuais). */
public record UsuarioPrincipal(Long id, String nome, String email, String senhaHash, Perfil perfil, Long setorId,
        boolean ativo) implements UserDetails {

    public static UsuarioPrincipal de(Usuario u) {
        Long setorId = u.getSetor() != null ? u.getSetor().getId() : null;
        return new UsuarioPrincipal(u.getId(), u.getNome(), u.getEmail(), u.getSenhaHash(), u.getPerfil(), setorId,
                Boolean.TRUE.equals(u.getAtivo()));
    }

    public boolean isAdmin() {
        return perfil == Perfil.ADMIN;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + perfil.name()));
    }

    @Override
    public String getPassword() {
        return senhaHash;
    }

    @Override
    public String getUsername() {
        return email;
    }

    @Override
    public boolean isEnabled() {
        return ativo;
    }
}
