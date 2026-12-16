package api.system.feriaflow.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import api.system.feriaflow.dto.request.RedefinirSenhaRequestDTO;
import api.system.feriaflow.dto.request.UsuarioCreateRequestDTO;
import api.system.feriaflow.dto.request.UsuarioUpdateRequestDTO;
import api.system.feriaflow.dto.response.PageResponse;
import api.system.feriaflow.dto.response.UsuarioResponseDTO;
import api.system.feriaflow.exception.BusinessException;
import api.system.feriaflow.exception.ResourceNotFoundException;
import api.system.feriaflow.mapper.UsuarioMapper;
import api.system.feriaflow.model.Cargo;
import api.system.feriaflow.model.Setor;
import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.model.enums.AcaoAuditoria;
import api.system.feriaflow.model.enums.Perfil;
import api.system.feriaflow.model.enums.StatusFerias;
import api.system.feriaflow.repository.CargoRepository;
import api.system.feriaflow.repository.SetorRepository;
import api.system.feriaflow.repository.SolicitacaoFeriasRepository;
import api.system.feriaflow.repository.UsuarioRepository;
import api.system.feriaflow.security.UsuarioPrincipal;
import jakarta.persistence.criteria.Predicate;

@Service
public class UsuarioService {

    private static final String ENTIDADE = "Usuario";
    private static final int TAMANHO_MAXIMO_PAGINA = 100;

    private final UsuarioRepository usuarioRepository;
    private final SetorRepository setorRepository;
    private final SolicitacaoFeriasRepository feriasRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    private final AuditoriaService auditoria;
    private final CargoRepository cargoRepository;
    private final SessaoService sessaoService;

    @Autowired
    public UsuarioService(UsuarioRepository usuarioRepository, SetorRepository setorRepository,
            SolicitacaoFeriasRepository feriasRepository, PasswordEncoder passwordEncoder, Clock clock,
            AuditoriaService auditoria, CargoRepository cargoRepository, SessaoService sessaoService) {
        this.usuarioRepository = usuarioRepository;
        this.setorRepository = setorRepository;
        this.feriasRepository = feriasRepository;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
        this.auditoria = auditoria;
        this.cargoRepository = cargoRepository;
        this.sessaoService = sessaoService;
    }

    /** Retrocompatibilidade com testes unitários da V5. */
    public UsuarioService(UsuarioRepository usuarioRepository, SetorRepository setorRepository,
            SolicitacaoFeriasRepository feriasRepository, PasswordEncoder passwordEncoder, Clock clock,
            AuditoriaService auditoria, CargoRepository cargoRepository) {
        this(usuarioRepository, setorRepository, feriasRepository, passwordEncoder, clock, auditoria,
                cargoRepository, null);
    }

    /** Retrocompatibilidade com testes unitários anteriores à V5. */
    public UsuarioService(UsuarioRepository usuarioRepository, SetorRepository setorRepository,
            SolicitacaoFeriasRepository feriasRepository, PasswordEncoder passwordEncoder, Clock clock,
            AuditoriaService auditoria) {
        this(usuarioRepository, setorRepository, feriasRepository, passwordEncoder, clock, auditoria, null, null);
    }

    @Transactional
    public UsuarioResponseDTO criar(UsuarioPrincipal ator, UsuarioCreateRequestDTO dto) {
        String email = normalizarEmail(dto.email());
        if (usuarioRepository.existsByEmailIgnoreCase(email)) {
            throw BusinessException.conflito("EMAIL_DUPLICADO", "Já existe um usuário com o e-mail: " + email);
        }
        Usuario usuario = Usuario.builder()
                .nome(dto.nome().trim())
                .email(email)
                .senhaHash(passwordEncoder.encode(dto.senha()))
                .perfil(dto.perfil())
                .setor(buscarSetor(dto.setorId()))
                .cargo(buscarCargo(dto.cargoId()))
                .dataAdmissao(dto.dataAdmissao())
                .deveTrocarSenha(true)
                .build();
        Usuario salvo = usuarioRepository.save(usuario);
        auditoria.registrar(ator, AcaoAuditoria.USUARIO_CRIADO, ENTIDADE, salvo.getId(), dto.setorId(),
                salvo.getNome() + " <" + salvo.getEmail() + "> perfil " + salvo.getPerfil()
                        + " (primeiro acesso pendente)");
        return UsuarioMapper.toResponse(salvo);
    }

    @Transactional(readOnly = true)
    public PageResponse<UsuarioResponseDTO> listar(String busca, Long setorId, Perfil perfil, Boolean ativo,
            int page, int size) {
        Specification<Usuario> spec = (root, query, cb) -> {
            List<Predicate> filtros = new ArrayList<>();
            if (busca != null && !busca.isBlank()) {
                String like = "%" + busca.trim().toLowerCase() + "%";
                filtros.add(cb.or(cb.like(cb.lower(root.get("nome")), like),
                        cb.like(cb.lower(root.get("email")), like)));
            }
            if (setorId != null) {
                filtros.add(cb.equal(root.get("setor").get("id"), setorId));
            }
            if (perfil != null) {
                filtros.add(cb.equal(root.get("perfil"), perfil));
            }
            if (ativo != null) {
                filtros.add(cb.equal(root.get("ativo"), ativo));
            }
            return cb.and(filtros.toArray(new Predicate[0]));
        };
        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), TAMANHO_MAXIMO_PAGINA),
                Sort.by("nome").ascending().and(Sort.by("id")));
        Page<Usuario> resultado = usuarioRepository.findAll(spec, pageable);
        return PageResponse.de(resultado, UsuarioMapper::toResponse);
    }

    @Transactional(readOnly = true)
    public UsuarioResponseDTO buscarPorId(Long id) {
        return UsuarioMapper.toResponse(carregar(id));
    }

    @Transactional
    public UsuarioResponseDTO atualizar(UsuarioPrincipal ator, Long id, UsuarioUpdateRequestDTO dto) {
        Long usuarioLogadoId = ator.id();
        Usuario usuario = carregar(id);
        String email = normalizarEmail(dto.email());
        if (usuarioRepository.existsByEmailIgnoreCaseAndIdNot(email, id)) {
            throw BusinessException.conflito("EMAIL_DUPLICADO", "Já existe um usuário com o e-mail: " + email);
        }

        Long setorAtualId = usuario.getSetor() != null ? usuario.getSetor().getId() : null;
        boolean mudouSetor = !java.util.Objects.equals(setorAtualId, dto.setorId());
        boolean deixouDeSerGestor = usuario.getPerfil() == Perfil.GESTOR && dto.perfil() != Perfil.GESTOR;
        boolean deixouDeSerAdmin = usuario.getPerfil() == Perfil.ADMIN
                && (dto.perfil() != Perfil.ADMIN || !dto.ativo());
        boolean estaDesativando = Boolean.TRUE.equals(usuario.getAtivo()) && !dto.ativo();

        if (estaDesativando && id.equals(usuarioLogadoId)) {
            throw BusinessException.conflito("AUTO_DESATIVACAO", "Você não pode desativar o seu próprio usuário.");
        }
        if (deixouDeSerAdmin && Boolean.TRUE.equals(usuario.getAtivo())
                && usuarioRepository.countByPerfilAndAtivoTrue(Perfil.ADMIN) <= 1) {
            throw BusinessException.conflito("ULTIMO_ADMIN",
                    "Não é possível remover ou desativar o único ADMIN ativo do sistema.");
        }
        if ((deixouDeSerGestor || estaDesativando) && setorRepository.existsByGestorId(id)) {
            throw BusinessException.conflito("USUARIO_E_GESTOR",
                    "O usuário é gestor de um ou mais setores. Defina outro gestor antes de alterar o perfil "
                            + "ou desativá-lo.");
        }
        if (mudouSetor && feriasRepository.existeAtivaAPartirDe(id,
                EnumSet.of(StatusFerias.PENDENTE, StatusFerias.APROVADA), LocalDate.now(clock))) {
            throw BusinessException.conflito("USUARIO_COM_FERIAS_ATIVAS",
                    "O colaborador possui férias pendentes ou aprovadas em andamento/futuras. "
                            + "Resolva-as antes de trocar o setor.");
        }

        usuario.setNome(dto.nome().trim());
        usuario.setEmail(email);
        usuario.setPerfil(dto.perfil());
        usuario.setAtivo(dto.ativo());
        usuario.setDataAdmissao(dto.dataAdmissao());
        if (mudouSetor) {
            usuario.setSetor(buscarSetor(dto.setorId()));
        }
        if (dto.cargoId() != null || cargoRepository != null) {
            usuario.setCargo(buscarCargo(dto.cargoId()));
        }
        if (estaDesativando && sessaoService != null) {
            sessaoService.revogarTodas(id);
        }
        auditoria.registrar(ator, AcaoAuditoria.USUARIO_ATUALIZADO, ENTIDADE, id, dto.setorId(),
                usuario.getNome() + ": perfil " + usuario.getPerfil() + ", ativo=" + usuario.getAtivo()
                        + ", admissão=" + usuario.getDataAdmissao() + ", setor=" + dto.setorId()
                        + ", cargo=" + dto.cargoId());
        return UsuarioMapper.toResponse(usuario);
    }

    @Transactional
    public void redefinirSenha(UsuarioPrincipal ator, Long id, RedefinirSenhaRequestDTO dto) {
        Usuario usuario = carregar(id);
        usuario.setSenhaHash(passwordEncoder.encode(dto.novaSenha()));
        usuario.setDeveTrocarSenha(true);
        if (sessaoService != null) {
            sessaoService.revogarTodas(id);
        }
        auditoria.registrar(ator, AcaoAuditoria.SENHA_REDEFINIDA, ENTIDADE, id, null,
                "Senha de " + usuario.getNome() + " redefinida pelo administrador (troca obrigatória no próximo login)");
    }

    private Usuario carregar(Long id) {
        return usuarioRepository.findByIdComSetor(id)
                .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado com ID: " + id));
    }

    private Setor buscarSetor(Long setorId) {
        if (setorId == null) {
            return null;
        }
        return setorRepository.findById(setorId)
                .orElseThrow(() -> new ResourceNotFoundException("Setor não encontrado com ID: " + setorId));
    }

    private Cargo buscarCargo(Long cargoId) {
        if (cargoId == null) {
            return null;
        }
        if (cargoRepository == null) {
            throw new IllegalStateException("CargoRepository não configurado.");
        }
        Cargo cargo = cargoRepository.findById(cargoId)
                .orElseThrow(() -> new ResourceNotFoundException("Cargo não encontrado com ID: " + cargoId));
        if (!Boolean.TRUE.equals(cargo.getAtivo())) {
            throw BusinessException.conflito("CARGO_INATIVO", "O cargo selecionado está inativo.");
        }
        return cargo;
    }

    private String normalizarEmail(String email) {
        return email.trim().toLowerCase();
    }
}