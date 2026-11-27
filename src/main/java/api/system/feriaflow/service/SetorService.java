package api.system.feriaflow.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import api.system.feriaflow.dto.request.GestorSetorRequestDTO;
import api.system.feriaflow.dto.request.LimiteSetorRequestDTO;
import api.system.feriaflow.dto.request.SetorRequestDTO;
import api.system.feriaflow.dto.response.SetorResponseDTO;
import api.system.feriaflow.exception.BusinessException;
import api.system.feriaflow.exception.ResourceNotFoundException;
import api.system.feriaflow.mapper.SetorMapper;
import api.system.feriaflow.model.Setor;
import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.model.enums.AcaoAuditoria;
import api.system.feriaflow.model.enums.Perfil;
import api.system.feriaflow.repository.SetorRepository;
import api.system.feriaflow.repository.SolicitacaoFeriasRepository;
import api.system.feriaflow.repository.UsuarioRepository;
import api.system.feriaflow.security.UsuarioPrincipal;

@Service
public class SetorService {

    private static final String ENTIDADE = "Setor";

    private final SetorRepository setorRepository;
    private final UsuarioRepository usuarioRepository;
    private final SolicitacaoFeriasRepository feriasRepository;
    private final AutorizacaoService autorizacao;
    private final AuditoriaService auditoria;

    public SetorService(SetorRepository setorRepository, UsuarioRepository usuarioRepository,
            SolicitacaoFeriasRepository feriasRepository, AutorizacaoService autorizacao,
            AuditoriaService auditoria) {
        this.setorRepository = setorRepository;
        this.usuarioRepository = usuarioRepository;
        this.feriasRepository = feriasRepository;
        this.autorizacao = autorizacao;
        this.auditoria = auditoria;
    }

    @Transactional
    public SetorResponseDTO criar(UsuarioPrincipal ator, SetorRequestDTO dto) {
        String nome = dto.nome().trim();
        if (setorRepository.existsByNomeIgnoreCase(nome)) {
            throw BusinessException.conflito("SETOR_DUPLICADO", "JÃ¡ existe um setor cadastrado com o nome: " + nome);
        }
        Setor salvo = setorRepository.save(SetorMapper.toEntity(dto));
        auditoria.registrar(ator, AcaoAuditoria.SETOR_CRIADO, ENTIDADE, salvo.getId(), salvo.getId(),
                nome + " (limite " + dto.limiteSimultaneo() + ")");
        return SetorMapper.toResponse(salvo);
    }

    @Transactional(readOnly = true)
    public List<SetorResponseDTO> listarTodos() {
        return setorRepository.listarComGestor().stream().map(SetorMapper::toResponse).toList();
    }

    /** Setores que o usuÃ¡rio gere (gestor ou substituto vigente; ADMIN: todos). */
    @Transactional(readOnly = true)
    public List<SetorResponseDTO> listarGeridos(UsuarioPrincipal usuario) {
        if (usuario.isAdmin()) {
            return listarTodos();
        }
        return carregarPorIds(autorizacao.setoresGeridos(usuario)).stream().map(SetorMapper::toResponse).toList();
    }

    /** Setores que o usuÃ¡rio gere e o setor ao qual pertence (sem duplicar). */
    @Transactional(readOnly = true)
    public List<SetorResponseDTO> listarMeus(UsuarioPrincipal usuario) {
        if (usuario.isAdmin()) {
            return listarTodos();
        }
        Set<Long> ids = new LinkedHashSet<>(autorizacao.setoresGeridos(usuario));
        if (usuario.setorId() != null) {
            ids.add(usuario.setorId());
        }
        return carregarPorIds(ids).stream().map(SetorMapper::toResponse).toList();
    }

    private List<Setor> carregarPorIds(Set<Long> ids) {
        List<Setor> setores = new ArrayList<>();
        for (Long id : ids) {
            setorRepository.findByIdComGestor(id).ifPresent(setores::add);
        }
        setores.sort(Comparator.comparing(Setor::getNome));
        return setores;
    }

    @Transactional(readOnly = true)
    public SetorResponseDTO buscarPorId(UsuarioPrincipal usuario, Long id) {
        boolean pertence = id.equals(usuario.setorId());
        if (!pertence && !autorizacao.podeGerirSetor(usuario, id)) {
            throw new AccessDeniedException("Sem acesso ao setor " + id);
        }
        return SetorMapper.toResponse(carregar(id));
    }

    @Transactional
    public SetorResponseDTO atualizar(UsuarioPrincipal ator, Long id, SetorRequestDTO dto) {
        Setor setor = setorRepository.findByIdWithLock(id)
                .orElseThrow(() -> new ResourceNotFoundException("Setor nÃ£o encontrado com ID: " + id));
        String nome = dto.nome().trim();
        if (setorRepository.existsByNomeIgnoreCaseAndIdNot(nome, id)) {
            throw BusinessException.conflito("SETOR_DUPLICADO", "JÃ¡ existe um setor cadastrado com o nome: " + nome);
        }
        String antes = setor.getNome() + " (limite " + setor.getLimiteSimultaneo() + ")";
        setor.setNome(nome);
        setor.setLimiteSimultaneo(dto.limiteSimultaneo());
        auditoria.registrar(ator, AcaoAuditoria.SETOR_ATUALIZADO, ENTIDADE, id, id,
                antes + " -> " + nome + " (limite " + dto.limiteSimultaneo() + ")");
        return SetorMapper.toResponse(setor);
    }

    /**
     * Altera o limite de fÃ©rias simultÃ¢neas. Vale para as prÃ³ximas decisÃµes: fÃ©rias jÃ¡ aprovadas nÃ£o sÃ£o
     * desfeitas, mesmo que o novo limite seja menor que a ocupaÃ§Ã£o atual.
     */
    @Transactional
    public SetorResponseDTO alterarLimite(UsuarioPrincipal usuario, Long id, LimiteSetorRequestDTO dto) {
        autorizacao.exigirGestorOuAdmin(usuario, id); // substituto (delegaÃ§Ã£o) nÃ£o altera o limite
        Setor setor = setorRepository.findByIdWithLock(id)
                .orElseThrow(() -> new ResourceNotFoundException("Setor nÃ£o encontrado com ID: " + id));
        int anterior = setor.getLimiteSimultaneo();
        setor.setLimiteSimultaneo(dto.limiteSimultaneo());
        auditoria.registrar(usuario, AcaoAuditoria.LIMITE_ALTERADO, ENTIDADE, id, id,
                "Limite de " + anterior + " para " + dto.limiteSimultaneo() + " (" + setor.getNome() + ")");
        return SetorMapper.toResponse(setor);
    }

    @Transactional
    public SetorResponseDTO definirGestor(UsuarioPrincipal ator, Long id, GestorSetorRequestDTO dto) {
        Setor setor = setorRepository.findByIdWithLock(id)
                .orElseThrow(() -> new ResourceNotFoundException("Setor nÃ£o encontrado com ID: " + id));
        Usuario gestor = usuarioRepository.findById(dto.gestorId())
                .orElseThrow(() -> new ResourceNotFoundException("UsuÃ¡rio nÃ£o encontrado com ID: " + dto.gestorId()));
        if (!Boolean.TRUE.equals(gestor.getAtivo())) {
            throw new BusinessException("O gestor informado estÃ¡ inativo.");
        }
        if (gestor.getPerfil() != Perfil.GESTOR) {
            throw new BusinessException("O usuÃ¡rio informado nÃ£o possui o perfil GESTOR.");
        }
        setor.setGestor(gestor);
        auditoria.registrar(ator, AcaoAuditoria.GESTOR_DEFINIDO, ENTIDADE, id, id,
                gestor.getNome() + " Ã© o gestor de " + setor.getNome());
        return SetorMapper.toResponse(setor);
    }

    @Transactional
    public void excluir(UsuarioPrincipal ator, Long id) {
        Setor setor = setorRepository.findByIdWithLock(id)
                .orElseThrow(() -> new ResourceNotFoundException("Setor nÃ£o encontrado com ID: " + id));
        if (usuarioRepository.existsBySetorId(id)) {
            throw BusinessException.conflito("SETOR_COM_USUARIOS",
                    "O setor possui colaboradores vinculados. Transfira-os antes de excluir.");
        }
        if (feriasRepository.existsBySetorId(id)) {
            throw BusinessException.conflito("SETOR_COM_HISTORICO",
                    "O setor possui histÃ³rico de fÃ©rias e nÃ£o pode ser excluÃ­do.");
        }
        setorRepository.delete(setor);
        auditoria.registrar(ator, AcaoAuditoria.SETOR_EXCLUIDO, ENTIDADE, id, id, setor.getNome());
    }

    private Setor carregar(Long id) {
        return setorRepository.findByIdComGestor(id)
                .orElseThrow(() -> new ResourceNotFoundException("Setor nÃ£o encontrado com ID: " + id));
    }
}