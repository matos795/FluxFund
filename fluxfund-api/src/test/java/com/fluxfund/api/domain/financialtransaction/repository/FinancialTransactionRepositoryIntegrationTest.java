package com.fluxfund.api.domain.financialtransaction.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.fluxfund.api.domain.account.Account;
import com.fluxfund.api.domain.account.AccountType;
import com.fluxfund.api.domain.creditcardstatement.CreditCardStatement;
import com.fluxfund.api.domain.creditcardstatement.CreditCardStatementStatus;
import com.fluxfund.api.domain.financialtransaction.FinancialTransaction;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionSource;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionStatus;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionType;
import com.fluxfund.api.domain.financialtransaction.TechnicalMovementType;
import com.fluxfund.api.domain.organization.Organization;

@DataJpaTest
@Testcontainers
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class FinancialTransactionRepositoryIntegrationTest {

        @Container
        static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

        @DynamicPropertySource
        static void configureDatabase(DynamicPropertyRegistry registry) {

                registry.add("spring.datasource.url", postgres::getJdbcUrl);
                registry.add("spring.datasource.username", postgres::getUsername);
                registry.add("spring.datasource.password", postgres::getPassword);
        }

        @Autowired
        private TestEntityManager entityManager;

        @Autowired
        private FinancialTransactionRepository repository;

        @Autowired
        private TransactionTemplate transactionTemplate;

        @Test
        void shouldAllowSameFitidWhenImportIdentityIsMateriallyDifferent() {
                Organization organization = createOrganization();
                Account account = createAccount(organization);

                repository.save(newOfxTransaction(organization, account, "N1015F", "identity-old",
                                LocalDate.of(2026, 2, 3), "10.00", "Transferência antiga"));
                repository.saveAndFlush(newOfxTransaction(organization, account, "N1015F", "identity-december",
                                LocalDate.of(2026, 12, 10), "125.40", "Pagamento dezembro"));

                assertThat(repository.findAllByOrganizationIdAndAccountIdAndExternalId(
                                organization.getId(), account.getId(), "N1015F")).hasSize(2);
        }

        @Test
        void shouldIgnoreCanceledTransactionsWhenCheckingOfxDuplicatesAndReleaseImportIdentity() {
                Organization organization = createOrganization();
                Account account = createAccount(organization);
                String identity = "same-canceled-identity";

                FinancialTransaction canceled = newOfxTransaction(
                                organization,
                                account,
                                "N1015F",
                                identity,
                                LocalDate.of(2026, 12, 10),
                                "125.40",
                                "Pagamento dezembro");
                canceled.setStatus(FinancialTransactionStatus.CANCELED);
                repository.saveAndFlush(canceled);

                assertThat(repository.findAllByOrganizationIdAndAccountIdAndExternalId(
                                organization.getId(), account.getId(), "N1015F")).isEmpty();
                assertThat(repository.findFingerprintCandidates(
                                organization.getId(),
                                account.getId(),
                                LocalDate.of(2026, 12, 10),
                                FinancialTransactionType.EXPENSE,
                                new BigDecimal("125.40"))).isEmpty();

                FinancialTransaction reimported = newOfxTransaction(
                                organization,
                                account,
                                "N1015F",
                                identity,
                                LocalDate.of(2026, 12, 10),
                                "125.40",
                                "Pagamento dezembro");

                repository.saveAndFlush(reimported);

                assertThat(repository.findAllByOrganizationIdAndAccountIdAndExternalId(
                                organization.getId(), account.getId(), "N1015F"))
                                .extracting(FinancialTransaction::getId)
                                .containsExactly(reimported.getId());
        }

        @Test
        @Transactional(propagation = Propagation.NOT_SUPPORTED)
        void shouldPreventTwoConcurrentImportsOfSameEconomicOperation() throws Exception {
                var ids = transactionTemplate.execute(status -> {
                        Organization organization = createOrganization();
                        Account account = createAccount(organization);
                        entityManager.flush();
                        return List.of(organization.getId(), account.getId());
                });
                CyclicBarrier startTogether = new CyclicBarrier(2);
                ExecutorService executor = Executors.newFixedThreadPool(2);
                Callable<Boolean> importSameOperation = () -> {
                        try {
                                return transactionTemplate.execute(status -> {
                                        Organization organization = entityManager.find(Organization.class, ids.get(0));
                                        Account account = entityManager.find(Account.class, ids.get(1));
                                        try {
                                                startTogether.await();
                                        } catch (Exception exception) {
                                                throw new IllegalStateException(exception);
                                        }
                                        repository.saveAndFlush(newOfxTransaction(
                                                        organization, account, "N1015F", "same-technical-identity",
                                                        LocalDate.of(2026, 12, 10), "125.40", "Pagamento dezembro"));
                                        return true;
                                });
                        } catch (RuntimeException exception) {
                                return false;
                        }
                };

                try {
                        Future<Boolean> first = executor.submit(importSameOperation);
                        Future<Boolean> second = executor.submit(importSameOperation);
                        assertThat(List.of(first.get(), second.get())).containsExactlyInAnyOrder(true, false);
                } finally {
                        executor.shutdownNow();
                }

                Integer persisted = transactionTemplate.execute(status ->
                                repository.findAllByOrganizationIdAndAccountIdAndExternalId(
                                                ids.get(0), ids.get(1), "N1015F").size());
                assertThat(persisted).isEqualTo(1);
        }

        @Test
        void shouldExcludeTechnicalMovementsFromEconomicMetricsButKeepBankMovement() {

                Organization organization = createOrganization();

                Account account = createAccount(organization);

                createTransaction(
                                organization,
                                account,
                                FinancialTransactionType.INCOME,
                                "100.00",
                                false);

                createTransaction(
                                organization,
                                account,
                                FinancialTransactionType.EXPENSE,
                                "40.00",
                                false);

                createTransaction(
                                organization,
                                account,
                                FinancialTransactionType.INCOME,
                                "50.00",
                                true);

                createTransaction(
                                organization,
                                account,
                                FinancialTransactionType.EXPENSE,
                                "50.00",
                                true);

                entityManager.flush();
                entityManager.clear();

                LocalDate startDate = LocalDate.of(2026, 8, 1);

                LocalDate endDate = LocalDate.of(2026, 8, 31);

                BigDecimal income = repository.sumSettledAmountByTypeAndPeriod(
                                organization.getId(),
                                FinancialTransactionStatus.SETTLED,
                                FinancialTransactionType.INCOME,
                                startDate,
                                endDate);

                BigDecimal expense = repository.sumSettledAmountByTypeAndPeriod(
                                organization.getId(),
                                FinancialTransactionStatus.SETTLED,
                                FinancialTransactionType.EXPENSE,
                                startDate,
                                endDate);

                long unclassified = repository.countUnclassifiedByOrganizationId(
                                organization.getId(),
                                FinancialTransactionStatus.CANCELED,
                                FinancialTransactionType.TRANSFER);

                long dashboardTransactionCount = repository.countByOrganizationIdAndReportDateBetween(
                                organization.getId(),
                                FinancialTransactionStatus.CANCELED,
                                startDate,
                                endDate);

                var bankMovements = repository.findSettledAccountMovementReportTransactions(
                                organization.getId(),
                                account.getId(),
                                startDate,
                                endDate);

                assertThat(income).isEqualByComparingTo("100.00");
                assertThat(expense).isEqualByComparingTo("40.00");
                assertThat(unclassified).isEqualTo(2);
                assertThat(dashboardTransactionCount).isEqualTo(2);
                assertThat(bankMovements).hasSize(4);
        }

        @Test
        void shouldSubtractStatementCreditFromCreditCardStatementTotal() {

                // ARRANGE
                Organization organization = createOrganization();

                Account creditCardAccount = createAccount(organization);

                creditCardAccount.setType(AccountType.CREDIT_CARD);

                CreditCardStatement statement = new CreditCardStatement();
                statement.setOrganization(organization);
                statement.setCreditCardAccount(creditCardAccount);
                statement.setName("Fatura Bradesco Setembro");
                statement.setDueDate(LocalDate.of(2026, 9, 10));
                statement.setStatus(CreditCardStatementStatus.OPEN);
                statement.setPreviousBalanceAmount(BigDecimal.ZERO);
                statement.setPreviousCreditAmount(BigDecimal.ZERO);

                entityManager.persist(statement);

                FinancialTransaction expense = new FinancialTransaction();
                expense.setOrganization(organization);
                expense.setAccount(creditCardAccount);
                expense.setCreditCardStatement(statement);
                expense.setType(FinancialTransactionType.EXPENSE);
                expense.setSource(FinancialTransactionSource.CREDIT_CARD);
                expense.setStatus(FinancialTransactionStatus.SETTLED);
                expense.setPurchaseDate(LocalDate.of(2026, 8, 10));
                expense.setSettlementDate(LocalDate.of(2026, 8, 10));
                expense.setExpectedAmount(new BigDecimal("3073.73"));
                expense.setSettledAmount(new BigDecimal("3073.73"));
                expense.setInterestAmount(BigDecimal.ZERO);
                expense.setDiscountAmount(BigDecimal.ZERO);
                expense.setDescription("Compras da fatura");

                entityManager.persist(expense);

                FinancialTransaction credit = new FinancialTransaction();
                credit.setOrganization(organization);
                credit.setAccount(creditCardAccount);
                credit.setCreditCardStatement(statement);
                credit.setType(FinancialTransactionType.EXPENSE);
                credit.setSource(FinancialTransactionSource.CREDIT_CARD);
                credit.setStatus(FinancialTransactionStatus.SETTLED);
                credit.setPurchaseDate(LocalDate.of(2026, 8, 20));
                credit.setSettlementDate(LocalDate.of(2026, 8, 20));
                credit.setExpectedAmount(new BigDecimal("27.90"));
                credit.setSettledAmount(new BigDecimal("27.90"));
                credit.setInterestAmount(BigDecimal.ZERO);
                credit.setDiscountAmount(BigDecimal.ZERO);
                credit.setDescription("MERCADOLIVRE*MERCADOLIVRE");
                credit.markAsTechnicalMovement(TechnicalMovementType.CREDIT_CARD_STATEMENT_CREDIT);

                entityManager.persist(credit);

                entityManager.flush();
                entityManager.clear();

                // ACT
                BigDecimal total = repository.sumCreditCardStatementTotal(organization.getId(), statement.getId());

                // ASSERT
                assertThat(total).isEqualByComparingTo("3045.83");
        }

        private Organization createOrganization() {

                Organization organization = new Organization();
                organization.setName("Organização Teste");

                entityManager.persist(organization);

                return organization;
        }

        private Account createAccount(Organization organization) {

                Account account = new Account();
                account.setOrganization(organization);
                account.setName("Nubank");
                account.setType(AccountType.BANK);
                account.setInitialBalance(BigDecimal.ZERO);
                account.setInitialBalanceDate(LocalDate.of(2026, 8, 1));
                account.setActive(true);

                entityManager.persist(account);

                return account;
        }

        private void createTransaction(
                        Organization organization,
                        Account account,
                        FinancialTransactionType type,
                        String amount,
                        boolean technical) {

                FinancialTransaction transaction = new FinancialTransaction();
                transaction.setOrganization(organization);
                transaction.setAccount(account);
                transaction.setType(type);
                transaction.setSource(FinancialTransactionSource.OFX);
                transaction.setStatus(FinancialTransactionStatus.SETTLED);
                transaction.setSettlementDate(LocalDate.of(2026, 8, 18));
                transaction.setExpectedAmount(new BigDecimal(amount));
                transaction.setSettledAmount(new BigDecimal(amount));
                transaction.setInterestAmount(BigDecimal.ZERO);
                transaction.setDiscountAmount(BigDecimal.ZERO);
                transaction.setDescription(
                                technical
                                                ? "Movimento técnico"
                                                : "Movimento normal");

                if (technical) {
                        transaction.markAsTechnicalMovement(TechnicalMovementType.NUBANK_PIX_CREDIT_BRIDGE);
                }

                entityManager.persist(transaction);
        }

        private FinancialTransaction newOfxTransaction(
                        Organization organization,
                        Account account,
                        String externalId,
                        String importIdentityKey,
                        LocalDate date,
                        String amount,
                        String description) {
                FinancialTransaction transaction = new FinancialTransaction();
                transaction.setOrganization(organization);
                transaction.setAccount(account);
                transaction.setType(FinancialTransactionType.EXPENSE);
                transaction.setSource(FinancialTransactionSource.OFX);
                transaction.setStatus(FinancialTransactionStatus.SETTLED);
                transaction.setDueDate(date);
                transaction.setSettlementDate(date);
                transaction.setExpectedAmount(new BigDecimal(amount));
                transaction.setSettledAmount(new BigDecimal(amount));
                transaction.setInterestAmount(BigDecimal.ZERO);
                transaction.setDiscountAmount(BigDecimal.ZERO);
                transaction.setRawDescription(description);
                transaction.setDescription("");
                transaction.setExternalId(externalId);
                transaction.setImportIdentityKey(importIdentityKey);
                return transaction;
        }
}
