package com.fluxfund.api.domain.creditcardstatement.importer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

class BradescoCreditCardXlsxParserTest {

    private final BradescoCreditCardXlsxParser parser = new BradescoCreditCardXlsxParser();

    @Test
    void shouldPreserveNegativeCreditAmount() throws Exception {

        byte[] content;

        try (
                XSSFWorkbook workbook = new XSSFWorkbook();

                ByteArrayOutputStream output = new ByteArrayOutputStream()) {

            var sheet = workbook.createSheet("Extrato Fechado");

            var header = sheet.createRow(0);

            header.createCell(1).setCellValue("Data da transação");
            header.createCell(2).setCellValue("Lançamentos");
            header.createCell(7).setCellValue("Valor em R$");

            var expense = sheet.createRow(1);

            expense.createCell(1)
                    .setCellValue(
                            Date.valueOf(
                                    LocalDate.of(
                                            2026,
                                            8,
                                            10)));

            expense.createCell(2).setCellValue("COMPRA TESTE");

            expense.createCell(7).setCellValue(100.00);

            var credit = sheet.createRow(2);

            credit.createCell(1)
                    .setCellValue(
                            Date.valueOf(
                                    LocalDate.of(
                                            2026,
                                            8,
                                            11)));

            credit.createCell(2).setCellValue("ESTORNO TESTE");

            credit.createCell(7).setCellValue(-27.90);

            workbook.write(output);

            content = output.toByteArray();
        }

        MockMultipartFile file = new MockMultipartFile(
                "file",
                "fatura-bradesco.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                content);

        var rows = parser.parse(file);

        assertThat(rows)
                .hasSize(2);

        assertThat(
                rows.get(0).amount())
                .isEqualByComparingTo(
                        new BigDecimal("100.00"));

        assertThat(
                rows.get(1).amount())
                .isEqualByComparingTo(
                        new BigDecimal("-27.90"));
    }

    @Test
    void shouldRecognizeOnlyUnambiguousInstallmentDescriptions() throws Exception {
        var rows = parser.parse(fileWithRows(
                new RowData("COMPRA Parcela 1 de 12", 100),
                new RowData("COMPRA Parcela 6 de 12", 100),
                new RowData("COMPRA Parcela 12 de 12", 100),
                new RowData("ANUIDADE 04/12", 20),
                new RowData("COMPRA À VISTA", 50)));

        assertThat(rows).hasSize(5);
        assertThat(rows.get(0).installmentNumber()).isEqualTo(1);
        assertThat(rows.get(0).installmentCount()).isEqualTo(12);
        assertThat(rows.get(1).installmentNumber()).isEqualTo(6);
        assertThat(rows.get(2).installmentNumber()).isEqualTo(12);
        assertThat(rows.get(3).installmentNumber()).isNull();
        assertThat(rows.get(3).installmentCount()).isNull();
        assertThat(rows.get(4).installmentNumber()).isNull();
    }

    @Test
    void shouldRejectInvalidInstallment() throws Exception {
        var file = fileWithRows(new RowData("COMPRA Parcela 13 de 12", 100));

        assertThatThrownBy(() -> parser.parse(file))
                .hasMessageContaining("Parcela inválida");
    }

    private MockMultipartFile fileWithRows(RowData... rows) throws Exception {
        try (XSSFWorkbook workbook = new XSSFWorkbook();
                ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet("Extrato Fechado");
            var header = sheet.createRow(0);
            header.createCell(1).setCellValue("Data da transação");
            header.createCell(2).setCellValue("Lançamentos");
            header.createCell(7).setCellValue("Valor em R$");

            for (int index = 0; index < rows.length; index++) {
                var row = sheet.createRow(index + 1);
                row.createCell(1).setCellValue(Date.valueOf(LocalDate.of(2025, 9, 20)));
                row.createCell(2).setCellValue(rows[index].description());
                row.createCell(7).setCellValue(rows[index].amount());
            }

            workbook.write(output);
            return new MockMultipartFile(
                    "file",
                    "fatura-bradesco.xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    output.toByteArray());
        }
    }

    private record RowData(String description, double amount) {
    }
}
