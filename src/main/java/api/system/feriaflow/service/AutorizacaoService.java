package api.system.feriaflow.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import api.system.feriaflow.model.Setor;
import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.repository.DelegacaoRepository;
import api.system.feriaflow.repository.SetorRepository;
import api.system.feriaflow.security.UsuarioPrincipal;

/**
 * Regras de "quem pode o quÃª" que dependem de dados.
 *
 * Gerir um setor (aprovar/rejeitar, ver fila e calendÃ¡rio) = ADMIN, gestor do setor OU substituto com delegaÃ§Ã£o
 * vigente. AÃ§Ãµes estruturais (alterar o limite, delegar) exigem o gestor de fato ou ADMIN.
 */
@Service
public class AutorizacaoService {

    private final SetorRepository setorRepository;
    private final DelegacaoRepository delegacaoRepository;
    private final Clock clock;

    public AutorizacaoService(SetorRepository setorRepository, DelegacaoRepository delegacaoRepository, Clock clock) {
        this.setorRepository = setorRepository;
        this.delegacaoRepository = delegacaoRepository;
        this.clock = clock;
    }

    public boolean ehGestorOuAdmin(UsuarioPrincipal usuario, Long setorId) {
        return usuario.isAdmin() || setorRepository.existsByIdAndGestorId(setorId, usuario.id());
    }

    public boolean podeGerirSetor(UsuarioPrincipal usuario, Long setorId) {
        return ehGestorOuAdmin(usuario, setorId)
                || delegacaoRepository.existeVigente(setorId, usuario.id(), LocalDate.now(clock));
    }

    public void exigirGestaoDoSetor(UsuarioPrincipal usuario, Long setorId) {
        if (!podeGerirSetor(usuario, setorId)) {
            throw new AccessDeniedException("UsuÃ¡rio nÃ£o gere o setor " + setorId);
        }
    }

    /** Estrito: o substituto NÃƒO passa (ex.: alterar limite, conceder delegaÃ§Ã£o). */
    public void exigirGestorOuAdmin(UsuarioPrincipal usuario, Long setorId) {
        if (!ehGestorOuAdmin(usuario, setorId)) {
            throw new AccessDeniedException("Apenas o gestor do setor " + setorId + " ou um ADMIN pode fazer isto");
        }
    }

    /** Setores que o usuÃ¡rio gere por ser gestor ou substituto vigente (ADMIN gere todos: tratar Ã  parte). */
    public Set<Long> setoresGeridos(UsuarioPrincipal usuario) {
        Set<Long> ids = new LinkedHashSet<>(setorRepository.findIdsByGestorId(usuario.id()));
        ids.addAll(delegacaoRepository.setorIdsVigentesDoSubstituto(usuario.id(), LocalDate.now(clock)));
        return ids;
    }

    /** Quem deve ser avisado/decidir pedidos do setor: o gestor e os substitutos vigentes. */
    public List<Usuario> responsaveis(Setor setor) {
        List<Usuario> lista = new ArrayList<>();
        if (setor.getGestor() != null) {
            lista.add(setor.getGestor());
        }
        for (Usuario substituto : delegacaoRepository.substitutosVigentes(setor.getId(), LocalDate.now(clock))) {
            if (lista.stream().noneMatch(u -> u.getId().equals(substituto.getId()))) {
                lista.add(substituto);
            }
        }
        return lista;
    }
}