package api.system.feriaflow.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import api.system.feriaflow.dto.request.CargoRequestDTO;
import api.system.feriaflow.dto.response.CargoResponseDTO;
import api.system.feriaflow.exception.BusinessException;
import api.system.feriaflow.exception.ResourceNotFoundException;
import api.system.feriaflow.model.Cargo;
import api.system.feriaflow.model.enums.AcaoAuditoria;
import api.system.feriaflow.repository.CargoRepository;
import api.system.feriaflow.security.UsuarioPrincipal;

@Service
public class CargoService {

    private static final String ENTIDADE = "Cargo";

    private final CargoRepository cargoRepository;
    private final AuditoriaService auditoria;

    public CargoService(CargoRepository cargoRepository, AuditoriaService auditoria) {
        this.cargoRepository = cargoRepository;
        this.auditoria = auditoria;
    }

    @Transactional(readOnly = true)
    public List<CargoResponseDTO> listarAtivos() {
        return cargoRepository.findByAtivoTrueOrderByNivelHierarquicoAscNomeAsc().stream()
                .map(CargoResponseDTO::de)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<CargoResponseDTO> listarTodos() {
        return cargoRepository.findAllByOrderByNivelHierarquicoAscNomeAsc().stream()
                .map(CargoResponseDTO::de)
                .toList();
    }

    @Transactional
    public CargoResponseDTO criar(UsuarioPrincipal ator, CargoRequestDTO dto) {
        String nome = dto.nome().trim();
        String sigla = dto.sigla().trim().toUpperCase();

        if (cargoRepository.existsByNomeIgnoreCase(nome)) {
            throw BusinessException.conflito("CARGO_DUPLICADO", "Já existe um cargo com o nome: " + nome);
        }
        if (cargoRepository.existsBySiglaIgnoreCase(sigla)) {
            throw BusinessException.conflito("SIGLA_CARGO_DUPLICADA", "Já existe um cargo com a sigla: " + sigla);
        }

        Cargo salvo = cargoRepository.save(Cargo.builder()
                .nome(nome)
                .sigla(sigla)
                .nivelHierarquico(dto.nivelHierarquico())
                .descricao(dto.descricao() != null && !dto.descricao().isBlank() ? dto.descricao().trim() : null)
                .ativo(dto.ativo() != null ? dto.ativo() : true)
                .build());

        auditoria.registrar(ator, AcaoAuditoria.CARGO_CRIADO, ENTIDADE, salvo.getId(), null,
                salvo.getNome() + " (" + salvo.getSigla() + ", nível " + salvo.getNivelHierarquico() + ")");
        return CargoResponseDTO.de(salvo);
    }

    @Transactional
    public CargoResponseDTO atualizar(UsuarioPrincipal ator, Long id, CargoRequestDTO dto) {
        Cargo cargo = cargoRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Cargo não encontrado com ID: " + id));

        String nome = dto.nome().trim();
        String sigla = dto.sigla().trim().toUpperCase();

        if (cargoRepository.existsByNomeIgnoreCaseAndIdNot(nome, id)) {
            throw BusinessException.conflito("CARGO_DUPLICADO", "Já existe outro cargo com o nome: " + nome);
        }
        if (cargoRepository.existsBySiglaIgnoreCaseAndIdNot(sigla, id)) {
            throw BusinessException.conflito("SIGLA_CARGO_DUPLICADA", "Já existe outro cargo com a sigla: " + sigla);
        }

        cargo.setNome(nome);
        cargo.setSigla(sigla);
        cargo.setNivelHierarquico(dto.nivelHierarquico());
        cargo.setDescricao(dto.descricao() != null && !dto.descricao().isBlank() ? dto.descricao().trim() : null);
        if (dto.ativo() != null) {
            cargo.setAtivo(dto.ativo());
        }

        auditoria.registrar(ator, AcaoAuditoria.CARGO_ATUALIZADO, ENTIDADE, id, null,
                cargo.getNome() + " (" + cargo.getSigla() + ", nível " + cargo.getNivelHierarquico() + ", ativo="
                        + cargo.getAtivo() + ")");
        return CargoResponseDTO.de(cargo);
    }
}