package com.fluxfund.api.domain.financialtransaction.service;

import org.springframework.stereotype.Service;

import com.fluxfund.api.domain.financialtransaction.FinancialTransaction;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionClassificationSnapshot;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionSource;
import com.fluxfund.api.domain.financialtransaction.repository.FinancialTransactionClassificationSnapshotRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class FinancialTransactionClassificationSnapshotService {

    private final FinancialTransactionClassificationSnapshotRepository repository;

    public void captureIfEligible(FinancialTransaction transaction) {
        if (transaction.getSource() == FinancialTransactionSource.MANUAL
                || transaction.isTechnicalMovement()
                || transaction.getCategory() != null
                || transaction.getClassifiedAt() != null
                || transaction.getAllocations() != null && !transaction.getAllocations().isEmpty()
                || repository.existsByOrganizationIdAndFinancialTransactionId(
                        transaction.getOrganization().getId(), transaction.getId())) {
            return;
        }
        repository.save(FinancialTransactionClassificationSnapshot.capture(transaction));
    }
}
