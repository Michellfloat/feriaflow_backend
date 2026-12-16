package api.system.feriaflow.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.model.enums.Perfil;

public interface UsuarioRepository extends JpaRepository<Usuario, Long>, JpaSpecificationExecutor<Usuario> {

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCaseAndIdNot(String email, Long id);

    boolean existsBySetorId(Long setorId);

    long countByPerfilAndAtivoTrue(Perfil perfil);

    List<Usuario> findBySetorIdAndAtivoTrueOrderByNomeAsc(Long setorId);

    @Query("SELECT u FROM Usuario u LEFT JOIN FETCH u.setor WHERE LOWER(u.email) = LOWER(:email)")
    Optional<Usuario> findByEmailComSetor(@Param("email") String email);

    @Query("SELECT u FROM Usuario u LEFT JOIN FETCH u.setor WHERE u.id = :id")
    Optional<Usuario> findByIdComSetor(@Param("id") Long id);

    @org.springframework.data.jpa.repository.Query("""
            SELECT u FROM Usuario u
            LEFT JOIN FETCH u.setor
            LEFT JOIN FETCH u.cargo
            WHERE u.setor.id = :setorId AND u.ativo = true
            ORDER BY u.nome ASC
            """)
    java.util.List<api.system.feriaflow.model.Usuario> findAtivosPorSetorComCargo(
            @org.springframework.data.repository.query.Param("setorId") Long setorId);
}
