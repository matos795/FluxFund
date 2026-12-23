import type { AccountSummary } from "../accounts/types"
import type {
  FinancialTransaction,
  FiscalDocumentPolicy,
} from "../financial-transactions/financial-transaction-types"

export type CreditCardStatementStatus =
  | "OPEN"
  | "CLOSED"
  | "PAID"
  | "CANCELED"

export type CreditCardStatementPaymentStatus =
  | "UNPAID"
  | "PARTIALLY_PAID"
  | "PAID"

export type CreditCardStatementDocument = {
  originalFilename: string
  contentType: string
  sizeBytes: number
  uploadedAt: string
}

export type CreditCardStatement = {
  id: string
  creditCardAccount: AccountSummary
  paymentAccount: AccountSummary | null
  paymentTransactionId: string | null
  name: string
  closingDate: string | null
  dueDate: string
  paymentDate: string | null
  status: CreditCardStatementStatus
  paymentStatus: CreditCardStatementPaymentStatus
  statementDocument: CreditCardStatementDocument | null
  previousBalanceAmount: number
  previousCreditAmount: number
  totalAmount: number
  paidAmount: number
  outstandingAmount: number
  itemCount: number
  paymentCount: number
  unlinkedPaymentCount: number
  lastPaymentDate: string | null
  createdAt: string
  updatedAt: string | null
}

export type CreditCardStatementPayment = {
  id: string
  paymentAccount: AccountSummary | null
  paymentTransactionId: string | null
  statementExternalId: string | null
  paymentDate: string
  amount: number
  appliedAmount: number
  advanceCreditAmount: number
  description: string | null
  linked: boolean
  openingBalance: boolean
  createdAt: string
}

export type CreateCreditCardStatementRequest = {
  creditCardAccountId: string
  name: string
  closingDate?: string | null
  dueDate: string
}

export type CreateCreditCardItemRequest = {
  purchaseDate: string
  description: string
  amount: number
  categoryId?: string | null
  documentNumber?: string | null
  fiscalDocumentPolicy?: FiscalDocumentPolicy
  fiscalDocumentNote?: string | null
  installmentNumber?: number | null
  installmentCount?: number | null
  allocations?: {
    fundId: string
    beneficiaryId?: string | null
    sourcePartyId?: string | null
    recipientPartyId?: string | null
    amount: number
    referenceMonth: string | null
  }[]
}

export type PayCreditCardStatementRequest = {
  paymentAccountId: string
  paymentDate: string
  amount: number
  paymentTransactionId?: string | null
}

export type LinkCreditCardStatementPaymentRequest = {
  paymentAccountId: string
  paymentTransactionId: string
}

export type CreditCardStatementWithItems = CreditCardStatement & {
  items?: FinancialTransaction[]
}

export type CreditCardStatementImportResponse = {
  importedCount: number
  detectedPaymentCount: number
  reconciledPaymentCount: number
  ignoredPreviousStatementPaymentCount: number
  ignoredDuplicateCount: number
  importedItems: FinancialTransaction[]
  reviewRequiredCount: number
  failedCount: number
  warnings: string[]
  errors: string[]
}

export type CreditCardStatementLibraryDocument = {
  id: string
  accountId: string
  accountName: string
  statementName: string
  closingDate: string | null
  dueDate: string
  status: CreditCardStatementStatus
  originalFilename: string
  contentType: string
  sizeBytes: number
  uploadedAt: string
}

export type GetCreditCardStatementLibraryParams = {
  page?: number
  size?: number
  accountId?: string
  periodStartDate?: string
  periodEndDate?: string
  filename?: string
}

export type BradescoInstallmentRepairPreviewItem = {
  transactionId: string
  creditCardStatementId: string
  description: string
  currentDate: string
  proposedDate: string
  installmentNumber: number
  installmentCount: number
  status: string
  classified: boolean
  allocationCount: number
  attachmentCount: number
  receiptCount: number
  modified: boolean
  safeToRepair: boolean
  blockers: string[]
}

export type BradescoInstallmentRepairResponse = {
  repairedCount: number
  skippedCount: number
  repairedTransactionIds: string[]
  skippedTransactionIds: string[]
}

export type CreditCardPaymentReversalType =
  | "UNLINK_BANK_TRANSACTION"
  | "UNDO_PAYMENT_REGISTRATION"
  | "UNMARK_OPENING_BALANCE"

export type CreditCardPaymentReversalBlocker =
  | "PAYMENT_NOT_LINKED"
  | "PAYMENT_NOT_OPENING_BALANCE"
  | "MANUAL_TRANSACTION_REQUIRES_PAYMENT_UNDO"
  | "IMPORTED_STATEMENT_PAYMENT"
  | "ORIGINAL_TRANSACTION_STATE_UNAVAILABLE"
  | "ATTACHMENTS"
  | "RECEIPTS"
  | "TRANSACTION_CHANGED"
  | "SHARED_PAYMENT_TRANSACTION"

export type CreditCardPaymentReversalCheck = {
  statementId: string
  paymentId: string
  paymentTransactionId: string | null
  type: CreditCardPaymentReversalType
  paymentAmount: number
  appliedAmount: number
  advanceCreditAmount: number
  projectedPaidAmount: number
  projectedOutstandingAmount: number
  attachmentCount: number
  receiptCount: number
  canReverse: boolean
  blockers: CreditCardPaymentReversalBlocker[]
  willReverse: string[]
  willPreserve: string[]
  expectedResult: string
}

export type CreditCardPaymentReversalResponse = {
  statementId: string
  paymentId: string
  paymentTransactionId: string | null
  type: CreditCardPaymentReversalType
  paidAmountAfter: number
  outstandingAmountAfter: number
  removedAdvanceCreditAmount: number
  statementStatusAfter: CreditCardStatementStatus
}
