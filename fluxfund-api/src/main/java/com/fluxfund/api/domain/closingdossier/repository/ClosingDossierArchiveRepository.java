package com.fluxfund.api.domain.closingdossier.repository;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.fluxfund.api.domain.closingdossier.ClosingDossierArchive;

public interface ClosingDossierArchiveRepository extends JpaRepository<ClosingDossierArchive, UUID> {

    Optional<ClosingDossierArchive> findByIdAndOrganizationId(UUID id, UUID organizationId);

    @Query("""
            select archive
            from ClosingDossierArchive archive
            where archive.organization.id = :organizationId
              and (:periodStart is null or archive.periodEndDate >= :periodStart)
              and (:periodEnd is null or archive.periodStartDate <= :periodEnd)
            """)
    Page<ClosingDossierArchive> findLibrary(
            @Param("organizationId") UUID organizationId,
            @Param("periodStart") LocalDate periodStart,
            @Param("periodEnd") LocalDate periodEnd,
            Pageable pageable);
}
