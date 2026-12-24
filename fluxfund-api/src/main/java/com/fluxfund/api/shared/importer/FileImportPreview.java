package com.fluxfund.api.shared.importer;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.IntStream;

import org.springframework.web.multipart.MultipartFile;

import com.fluxfund.api.shared.exception.BusinessException;

public record FileImportPreview(List<Item> items, String version, OpeningBalance openingBalance) {

    public enum Status {
        READY, RESTORE, PAYMENT, RECONCILE, DUPLICATE, PREVIOUS_PAYMENT, REVIEW, INVALID;

        public boolean selectable() {
            return this == READY || this == RESTORE || this == PAYMENT || this == RECONCILE;
        }
    }

    public record Item(int index, LocalDate date, String description, BigDecimal amount,
            String externalId, String documentNumber, Integer installmentNumber, Integer installmentCount,
            Status status, String reason, UUID existingId) {
    }

    public record OpeningBalance(BigDecimal previousBalance, BigDecimal previousCredit) {
    }

    public record Selection(String version, List<Integer> indexes) {
    }

    public static List<Item> rows(List<ImportedTransactionRow> rows, Function<ImportedTransactionRow, Status> check) {
        Set<String> seen = new HashSet<>();
        return IntStream.range(0, rows.size()).mapToObj(index -> {
            var row = rows.get(index);
            Status status = row.amount() == null || row.amount().signum() == 0
                    ? Status.INVALID
                    : seen.add(row.externalId()) ? check.apply(row) : Status.DUPLICATE;
            String reason = switch (status) {
                case INVALID -> "Valor ausente ou igual a zero.";
                case DUPLICATE -> "Identificador já registrado no destino ou repetido no arquivo.";
                case REVIEW -> "Já existe um item cancelado com este identificador na fatura.";
                default -> null;
            };
            return new Item(index, row.date(), row.description(), row.amount(), row.externalId(),
                    row.documentNumber(), row.installmentNumber(), row.installmentCount(), status, reason, null);
        }).toList();
    }

    public static FileImportPreview create(
            UUID organizationId, UUID destinationId, String format, MultipartFile file,
            List<Item> items, OpeningBalance openingBalance) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            try (var input = new DigestInputStream(file.getInputStream(), digest)) {
                input.transferTo(OutputStream.nullOutputStream());
            }
            String fileVersion = HexFormat.of().formatHex(digest.digest());
            String state = organizationId + "/" + destinationId + "/" + format + "/" + openingBalance + "/" + items;
            String version = HexFormat.of().formatHex(digest.digest((fileVersion + state).getBytes(StandardCharsets.UTF_8)));
            return new FileImportPreview(List.copyOf(items), version, openingBalance);
        } catch (IOException exception) {
            throw new BusinessException("Não foi possível verificar o arquivo da importação.");
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    public Set<Integer> validate(Selection selection) {
        if (selection == null || !version.equals(selection.version())) {
            throw new BusinessException("O arquivo ou os dados de importação mudaram. Gere uma nova prévia.");
        }
        List<Integer> indexes = selection.indexes();
        if (indexes == null || indexes.isEmpty()) {
            throw new BusinessException("Selecione pelo menos um lançamento para importar.");
        }
        Set<Integer> selected = new HashSet<>();
        for (Integer index : indexes) {
            if (index == null || index < 0 || index >= items.size()
                    || !items.get(index).status().selectable() || !selected.add(index)) {
                throw new BusinessException("A seleção contém um lançamento inválido ou bloqueado.");
            }
        }
        return selected;
    }
}
