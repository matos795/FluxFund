package com.fluxfund.api.domain.financialtransaction;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import com.fluxfund.api.domain.account.Account;
import com.fluxfund.api.domain.organization.Organization;
import com.fluxfund.api.shared.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "financial_transaction_classification_snapshot")
@Getter
@Setter
@NoArgsConstructor
public class FinancialTransactionClassificationSnapshot extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "organization_id", nullable = false)
    private Organization organization;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "financial_transaction_id", nullable = false, unique = true)
    private FinancialTransaction financialTransaction;

    @Enumerated(EnumType.STRING)
    @Column(name = "original_status", nullable = false)
    private FinancialTransactionStatus originalStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "original_type", nullable = false)
    private FinancialTransactionType originalType;

    @Column(name = "original_due_date")
    private LocalDate originalDueDate;

    @Column(name = "original_settlement_date")
    private LocalDate originalSettlementDate;

    @Column(name = "original_expected_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal originalExpectedAmount;

    @Column(name = "original_settled_amount", precision = 15, scale = 2)
    private BigDecimal originalSettledAmount;

    @Column(name = "original_interest_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal originalInterestAmount;

    @Column(name = "original_discount_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal originalDiscountAmount;

    @Column(name = "original_description", columnDefinition = "TEXT")
    private String originalDescription;

    @Column(name = "original_document_number")
    private String originalDocumentNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "original_fiscal_document_policy", nullable = false)
    private FiscalDocumentPolicy originalFiscalDocumentPolicy;

    @Column(name = "original_fiscal_document_note", length = 500)
    private String originalFiscalDocumentNote;

    @Column(name = "original_classified_at")
    private LocalDateTime originalClassifiedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "original_transfer_direction")
    private TransferDirection originalTransferDirection;

    @Column(name = "original_transfer_group_id")
    private java.util.UUID originalTransferGroupId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "original_transfer_counterparty_account_id")
    private Account originalTransferCounterpartyAccount;

    public static FinancialTransactionClassificationSnapshot capture(FinancialTransaction transaction) {
        FinancialTransactionClassificationSnapshot snapshot = new FinancialTransactionClassificationSnapshot();
        snapshot.setOrganization(transaction.getOrganization());
        snapshot.setFinancialTransaction(transaction);
        snapshot.setOriginalStatus(transaction.getStatus());
        snapshot.setOriginalType(transaction.getType());
        snapshot.setOriginalDueDate(transaction.getDueDate());
        snapshot.setOriginalSettlementDate(transaction.getSettlementDate());
        snapshot.setOriginalExpectedAmount(transaction.getExpectedAmount());
        snapshot.setOriginalSettledAmount(transaction.getSettledAmount());
        snapshot.setOriginalInterestAmount(transaction.getInterestAmount());
        snapshot.setOriginalDiscountAmount(transaction.getDiscountAmount());
        snapshot.setOriginalDescription(transaction.getDescription());
        snapshot.setOriginalDocumentNumber(transaction.getDocumentNumber());
        snapshot.setOriginalFiscalDocumentPolicy(transaction.getFiscalDocumentPolicy());
        snapshot.setOriginalFiscalDocumentNote(transaction.getFiscalDocumentNote());
        snapshot.setOriginalClassifiedAt(transaction.getClassifiedAt());
        snapshot.setOriginalTransferDirection(transaction.getTransferDirection());
        snapshot.setOriginalTransferGroupId(transaction.getTransferGroupId());
        snapshot.setOriginalTransferCounterpartyAccount(transaction.getTransferCounterpartyAccount());
        return snapshot;
    }

    public void restore(FinancialTransaction transaction) {
        transaction.setStatus(originalStatus);
        transaction.setType(originalType);
        transaction.setCategory(null);
        transaction.setDueDate(originalDueDate);
        transaction.setSettlementDate(originalSettlementDate);
        transaction.setExpectedAmount(originalExpectedAmount);
        transaction.setSettledAmount(originalSettledAmount);
        transaction.setInterestAmount(originalInterestAmount);
        transaction.setDiscountAmount(originalDiscountAmount);
        transaction.setDescription(originalDescription);
        transaction.setDocumentNumber(originalDocumentNumber);
        transaction.setFiscalDocumentPolicy(originalFiscalDocumentPolicy);
        transaction.setFiscalDocumentNote(originalFiscalDocumentNote);
        transaction.setClassifiedAt(originalClassifiedAt);
        transaction.setTransferDirection(originalTransferDirection);
        transaction.setTransferGroupId(originalTransferGroupId);
        transaction.setTransferCounterpartyAccount(originalTransferCounterpartyAccount);
    }
}
