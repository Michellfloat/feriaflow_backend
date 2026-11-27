package api.system.feriaflow.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import api.system.feriaflow.dto.request.DelegacaoRequestDTO;
import api.system.feriaflow.dto.response.DelegacaoResponseDTO;
import api.system.feriaflow.exception.BusinessException;
import api.system.feriaflow.exception.ResourceNotFoundException;
import api.system.feriaflow.model.Delegacao;
import api.system.feriaflow.model.Setor;
import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.model.enums.AcaoAuditoria;
import api.system.feriaflow.repository.DelegacaoRepository;
import api.system.feriaflow.repository.SetorRepository;
import api.system.feriaflow.repository.UsuarioRepository;
import api.system.feriaflow.security.UsuarioPrincipal;

/**
 * DelegaÃ§Ã£o do poder de aprovaÃ§Ã£o a um substituto (ex.: durante as fÃ©rias do gestor).
 * O substituto aprova/rejeita e vÃª fila e calendÃ¡rio do setor, mas nÃ£o altera limite nem delega de novo.
 */
@Service
public class DelegacaoService {

    private final DelegacaoRepository repository;
    private final SetorRepository setorRepository;
    private final UsuarioRepository usuarioRepository;
    private final AutorizacaoService autorizacao;
    private final AuditoriaService auditoria;
    private final Clock clock;

    public DelegacaoService(DelegacaoRepository repository, SetorRepository setorRepository,
            UsuarioRepository usuarioRepository, AutorizacaoService autorizacao, AuditoriaService auditoria,
            Clock clock) {
        this.repository = repository;
        this.setorRepository = setorRepository;
        this.usuarioRepository = usuarioRepository;
        this.autorizacao = autorizacao;
        this.auditoria = auditoria;
        this.clock = clock;
    }

    @Transactional
    public DelegacaoResponseDTO criar(UsuarioPrincipal ator, DelegacaoRequestDTO dto) {
        autorizacao.exigirGestorOuAdmin(ator, dto.setorId());
        Setor setor = setorRepository.findByIdComGestor(dto.setorId())
                .orElseThrow(() -> new ResourceNotFoundException("Setor nÃ£o encontrado com ID: " + dto.setorId()));
        if (setor.getGestor() == null) {
            throw new BusinessException("O setor nÃ£o possui gestor para delegar.");
        }
        LocalDate hoje = LocalDate.now(clock);
        if (dto.dataFim().isBefore(dto.dataInicio())) {
            throw new BusinessException("A data final nÃ£o pode ser anterior Ã  data inicial.");
        }
        if (dto.dataFim().isBefore(hoje)) {
            throw new BusinessException("A delegaÃ§Ã£o deve terminar hoje ou no futuro.");
        }
        Usuario substituto = usuarioRepository.findById(dto.substitutoId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "UsuÃ¡rio nÃ£o encontrado com ID: " + dto.substitutoId()));
        if (!Boolean.TRUE.equals(substituto.getAtivo())) {
            throw new BusinessException("O substituto informado estÃ¡ inativo.");
        }
        if (substituto.getId().equals(setor.getGestor().getId())) {
            throw new BusinessException("O gestor nÃ£o pode ser o prÃ³prio substituto.");
        }

        Delegacao salva = repository.save(Delegacao.builder()
                .setor(setor)
                .gestor(setor.getGestor())
                .substituto(substituto)
                .dataInicio(dto.dataInicio())
                .dataFim(dto.dataFim())
                .build());
        auditoria.registrar(ator, AcaoAuditoria.DELEGACAO_CRIADA, "Delegacao", salva.getId(), setor.getId(),
                substituto.getNome() + " substitui " + setor.getGestor().getNome() + " de " + dto.dataInicio()
                        + " a " + dto.dataFim());
        return paraDto(salva, hoje);
    }

    @Transactional
    public void revogar(UsuarioPrincipal ator, Long id) {
        Delegacao delegacao = repository.findDetalhadaById(id)
                .orElseThrow(() -> new ResourceNotFoundException("DelegaÃ§Ã£o nÃ£o encontrada com ID: " + id));
        autorizacao.exigirGestorOuAdmin(ator, delegacao.getSetor().getId());
        if (!Boolean.TRUE.equals(delegacao.getAtiva())) {
            return; // idempotente
        }
        delegacao.setAtiva(false);
        auditoria.registrar(ator, AcaoAuditoria.DELEGACAO_REVOGADA, "Delegacao", id, delegacao.getSetor().getId(),
                "DelegaÃ§Ã£o de " + delegacao.getSubstituto().getNome() + " revogada");
    }

    /** ADMIN vÃª todas; os demais veem as que concederam ou receberam. */
    @Transactional(readOnly = true)
    public List<DelegacaoResponseDTO> listar(UsuarioPrincipal usuario) {
        LocalDate hoje = LocalDate.now(clock);
        List<Delegacao> lista = usuario.isAdmin() ? repository.listarTodas()
                : repository.listarDoUsuario(usuario.id());
        return lista.stream().map(d -> paraDto(d, hoje)).toList();
    }

    private DelegacaoResponseDTO paraDto(Delegacao d, LocalDate hoje) {
        boolean gestorAtual = d.getSetor().getGestor() != null
                && d.getSetor().getGestor().getId().equals(d.getGestor().getId());
        return new DelegacaoResponseDTO(d.getId(), d.getSetor().getId(), d.getSetor().getNome(),
                d.getGestor().getId(), d.getGestor().getNome(), d.getSubstituto().getId(),
                d.getSubstituto().getNome(), d.getDataInicio(), d.getDataFim(),
                Boolean.TRUE.equals(d.getAtiva()), gestorAtual && d.vigenteEm(hoje));
    }
}