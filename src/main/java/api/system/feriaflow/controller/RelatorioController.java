package api.system.feriaflow.controller;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import api.system.feriaflow.dto.response.LinhaRelatorioFeriasDTO;
import api.system.feriaflow.security.UsuarioPrincipal;
import api.system.feriaflow.service.RelatorioService;
import api.system.feriaflow.service.RelatorioService.Arquivo;
import api.system.feriaflow.service.RelatorioService.Formato;

@RestController
@RequestMapping("/api/relatorios")
public class RelatorioController {

    private final RelatorioService relatorioService;

    public RelatorioController(RelatorioService relatorioService) {
        this.relatorioService = relatorioService;
    }

    /** PrÃ©-visualizaÃ§Ã£o (JSON) das fÃ©rias aprovadas do mÃªs. Sem setorId: todos os setores (ADMIN). */
    @GetMapping("/ferias")
    public ResponseEntity<java.util.List<LinhaRelatorioFeriasDTO>> previa(
            @AuthenticationPrincipal UsuarioPrincipal usuario, @RequestParam int ano, @RequestParam int mes,
            @RequestParam(required = false) Long setorId) {
        return ResponseEntity.ok(relatorioService.linhas(usuario, ano, mes, setorId));
    }

    /** ExportaÃ§Ã£o em PDF ou XLSX para contabilidade/RH. */
    @GetMapping("/ferias/exportar")
    public ResponseEntity<byte[]> exportar(@AuthenticationPrincipal UsuarioPrincipal usuario,
            @RequestParam int ano, @RequestParam int mes, @RequestParam(required = false) Long setorId,
            @RequestParam Formato formato) {
        Arquivo arquivo = relatorioService.gerar(usuario, ano, mes, setorId, formato);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(arquivo.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(arquivo.nome()).build().toString())
                .body(arquivo.conteudo());
    }
}