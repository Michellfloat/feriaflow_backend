package api.system.feriaflow.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CreationHelper;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;

import api.system.feriaflow.dto.response.LinhaRelatorioFeriasDTO;

/** Gera o relatÃ³rio mensal de fÃ©rias aprovadas em Excel (.xlsx) e PDF. */
public final class RelatorioExporter {

    private static final String[] COLUNAS = { "Colaborador", "E-mail", "Setor", "InÃ­cio", "Fim", "Dias (total)",
            "Dias no mÃªs", "Aprovado por", "Aprovado em" };
    private static final int[] LARGURAS_XLSX = { 30, 32, 22, 12, 12, 13, 12, 24, 18 };
    private static final float[] LARGURAS_PDF = { 20f, 22f, 14f, 9f, 9f, 8f, 8f, 16f, 13f };
    private static final DateTimeFormatter DATA_BR = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DATA_HORA_BR = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private RelatorioExporter() {
    }

    public static byte[] xlsx(String titulo, List<LinhaRelatorioFeriasDTO> linhas) {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("FÃ©rias aprovadas");
            Font negrito = wb.createFont();
            negrito.setBold(true);
            CellStyle cabecalho = wb.createCellStyle();
            cabecalho.setFont(negrito);
            CreationHelper helper = wb.getCreationHelper();
            CellStyle estiloData = wb.createCellStyle();
            estiloData.setDataFormat(helper.createDataFormat().getFormat("dd/mm/yyyy"));
            CellStyle estiloDataHora = wb.createCellStyle();
            estiloDataHora.setDataFormat(helper.createDataFormat().getFormat("dd/mm/yyyy hh:mm"));

            Row tituloRow = sheet.createRow(0);
            tituloRow.createCell(0).setCellValue(titulo);
            tituloRow.getCell(0).setCellStyle(cabecalho);

            Row head = sheet.createRow(2);
            for (int i = 0; i < COLUNAS.length; i++) {
                head.createCell(i).setCellValue(COLUNAS[i]);
                head.getCell(i).setCellStyle(cabecalho);
                sheet.setColumnWidth(i, LARGURAS_XLSX[i] * 256); // largura fixa: autoSize exige fontes AWT no servidor
            }
            int r = 3;
            for (LinhaRelatorioFeriasDTO l : linhas) {
                Row row = sheet.createRow(r++);
                row.createCell(0).setCellValue(l.colaborador());
                row.createCell(1).setCellValue(l.email());
                row.createCell(2).setCellValue(l.setor());
                row.createCell(3).setCellValue(l.inicio());
                row.getCell(3).setCellStyle(estiloData);
                row.createCell(4).setCellValue(l.fim());
                row.getCell(4).setCellStyle(estiloData);
                row.createCell(5).setCellValue(l.diasTotais());
                row.createCell(6).setCellValue(l.diasNoMes());
                row.createCell(7).setCellValue(l.aprovadoPor() != null ? l.aprovadoPor() : "");
                if (l.aprovadoEm() != null) {
                    row.createCell(8).setCellValue(l.aprovadoEm());
                    row.getCell(8).setCellStyle(estiloDataHora);
                }
            }
            sheet.createRow(r + 1).createCell(0).setCellValue("Total de registros: " + linhas.size());
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Falha ao gerar o Excel do relatÃ³rio", e);
        }
    }

    public static byte[] pdf(String titulo, List<LinhaRelatorioFeriasDTO> linhas) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4.rotate(), 28, 28, 32, 28);
            PdfWriter.getInstance(doc, out);
            doc.open();

            doc.add(new Paragraph(titulo, FontFactory.getFont(FontFactory.HELVETICA_BOLD, 14)));
            doc.add(new Paragraph("Total de registros: " + linhas.size(),
                    FontFactory.getFont(FontFactory.HELVETICA, 9)));
            doc.add(new Paragraph(" "));

            PdfPTable tabela = new PdfPTable(COLUNAS.length);
            tabela.setWidthPercentage(100);
            tabela.setWidths(LARGURAS_PDF);
            tabela.setHeaderRows(1);
            for (String c : COLUNAS) {
                PdfPCell cel = new PdfPCell(new Phrase(c, FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8)));
                cel.setBackgroundColor(new java.awt.Color(230, 230, 235));
                cel.setPadding(4);
                tabela.addCell(cel);
            }
            com.lowagie.text.Font corpo = FontFactory.getFont(FontFactory.HELVETICA, 8);
            for (LinhaRelatorioFeriasDTO l : linhas) {
                celula(tabela, l.colaborador(), corpo, Element.ALIGN_LEFT);
                celula(tabela, l.email(), corpo, Element.ALIGN_LEFT);
                celula(tabela, l.setor(), corpo, Element.ALIGN_LEFT);
                celula(tabela, l.inicio().format(DATA_BR), corpo, Element.ALIGN_CENTER);
                celula(tabela, l.fim().format(DATA_BR), corpo, Element.ALIGN_CENTER);
                celula(tabela, String.valueOf(l.diasTotais()), corpo, Element.ALIGN_CENTER);
                celula(tabela, String.valueOf(l.diasNoMes()), corpo, Element.ALIGN_CENTER);
                celula(tabela, l.aprovadoPor() != null ? l.aprovadoPor() : "-", corpo, Element.ALIGN_LEFT);
                celula(tabela, l.aprovadoEm() != null ? l.aprovadoEm().format(DATA_HORA_BR) : "-", corpo,
                        Element.ALIGN_CENTER);
            }
            doc.add(tabela);
            doc.close();
            return out.toByteArray();
        } catch (IOException | DocumentException e) {
            throw new IllegalStateException("Falha ao gerar o PDF do relatÃ³rio", e);
        }
    }

    private static void celula(PdfPTable tabela, String texto, com.lowagie.text.Font fonte, int alinhamento) {
        PdfPCell cel = new PdfPCell(new Phrase(texto != null ? texto : "", fonte));
        cel.setHorizontalAlignment(alinhamento);
        cel.setPadding(3);
        tabela.addCell(cel);
    }
}