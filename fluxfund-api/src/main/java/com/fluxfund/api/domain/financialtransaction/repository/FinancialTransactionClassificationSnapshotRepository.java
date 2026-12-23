package com.fluxfund.api.domain.financialtransaction.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.fluxfund.api.domain.financialtransaction.FinancialTransactionClassificationSnapshot;

public interface FinancialTransactionClassificationSnapshotRepository
        extends JpaRepository<FinancialTransactionClassificationSnapshot, UUID> {

    Optional<FinancialTransactionClassificationSnapshot> findByOrganizationIdAndFinancialTransactionId(
            UUID organizationId,
            UUID financialTransactionId);

    boolean existsByOrganizationIdAndFinancialTransactionId(
            UUID organizationId,
            UUID financialTransactionId);
}
