package api.system.feriaflow.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import api.system.feriaflow.dto.response.LinhaRelatorioFeriasDTO;

class RelatorioExporterTest {

    private static final LinhaRelatorioFeriasDTO LINHA = new LinhaRelatorioFeriasDTO("Ana Souza Conceição",
            "ana@x.com", "TI", LocalDate.of(2026, 11, 25), LocalDate.of(2026, 12, 5), 11, 5, "Gil Gestor",
            LocalDateTime.of(2026, 11, 1, 10, 30));

    @Test
    void xlsxContemCabecalhoELinhasComDadosCorretos() throws Exception {
        byte[] bytes = RelatorioExporter.xlsx("Férias aprovadas em 12/2026", List.of(LINHA));

        assertThat(bytes[0]).isEqualTo((byte) 'P'); // assinatura ZIP/OOXML
        assertThat(bytes[1]).isEqualTo((byte) 'K');
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet sheet = wb.getSheetAt(0);
            assertThat(sheet.getRow(0).getCell(0).getStringCellValue()).contains("12/2026");
            assertThat(sheet.getRow(2).getCell(0).getStringCellValue()).isEqualTo("Colaborador");
            assertThat(sheet.getRow(3).getCell(0).getStringCellValue()).isEqualTo("Ana Souza Conceição");
            assertThat(sheet.getRow(3).getCell(2).getStringCellValue()).isEqualTo("TI");
            assertThat(sheet.getRow(3).getCell(5).getNumericCellValue()).isEqualTo(11.0);
            assertThat(sheet.getRow(3).getCell(6).getNumericCellValue()).isEqualTo(5.0);
            assertThat(sheet.getRow(3).getCell(7).getStringCellValue()).isEqualTo("Gil Gestor");
        }
    }

    @Test
    void xlsxSemLinhasEhValidoETemOTotalZerado() throws Exception {
        byte[] bytes = RelatorioExporter.xlsx("Vazio", List.of());

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            assertThat(wb.getSheetAt(0).getRow(4).getCell(0).getStringCellValue()).contains("0");
        }
    }

    @Test
    void pdfTemAssinaturaValidaETamanhoRazoavel() {
        byte[] bytes = RelatorioExporter.pdf("Férias aprovadas em 12/2026", List.of(LINHA, LINHA));

        assertThat(new String(bytes, 0, 5, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF-");
        assertThat(bytes.length).isGreaterThan(1000);
    }

    @Test
    void pdfSemLinhasTambemEhGerado() {
        byte[] bytes = RelatorioExporter.pdf("Vazio", List.of());
        assertThat(new String(bytes, 0, 5, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF-");
    }

    @Test
    void aprovadoPorNuloNaoQuebraNenhumFormato() {
        LinhaRelatorioFeriasDTO semDecisor = new LinhaRelatorioFeriasDTO("Beto", "b@x", "RH",
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 3), 3, 3, null, null);

        assertThat(RelatorioExporter.xlsx("t", List.of(semDecisor))).isNotEmpty();
        assertThat(RelatorioExporter.pdf("t", List.of(semDecisor))).isNotEmpty();
    }
}