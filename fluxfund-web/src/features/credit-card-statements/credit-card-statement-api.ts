import { httpClient } from "@/api/http-client"
import { fileImportForm, type ImportSelection } from "@/utils/imports/file-import-preview"
import type { PageResponse } from "@/types/page-response"
import type {
  CreateCreditCardItemRequest,
  CreateCreditCardStatementRequest,
  CreditCardStatement,
  CreditCardStatementDocument,
  CreditCardStatementImportResponse,
  CreditCardStatementPayment,
  LinkCreditCardStatementPaymentRequest,
  CreditCardStatementStatus,
  PayCreditCardStatementRequest,
  CreditCardStatementLibraryDocument,
  GetCreditCardStatementLibraryParams,
  BradescoInstallmentRepairPreviewItem,
  BradescoInstallmentRepairResponse,
  CreditCardPaymentReversalCheck,
  CreditCardPaymentReversalResponse,
  CreditCardPaymentReversalType,
} from "./credit-card-statement-types"
import type { FinancialTransaction } from "../financial-transactions/financial-transaction-types"
import type { ImportProfile } from "@/utils/imports/import-profile"

export async function previewBradescoInstallmentRepair() {
  const response = await httpClient.get<BradescoInstallmentRepairPreviewItem[]>(
    "/api/v1/credit-card-statements/admin/bradesco-installments/repair-preview",
  )
  return response.data
}

export async function executeBradescoInstallmentRepair(transactionIds: string[]) {
  const response = await httpClient.post<BradescoInstallmentRepairResponse>(
    "/api/v1/credit-card-statements/admin/bradesco-installments/repair",
    { transactionIds },
  )
  return response.data
}

type GetCreditCardStatementsParams = {
  page?: number
  size?: number
  creditCardAccountId?: string
  status?: CreditCardStatementStatus
}

export async function getCreditCardStatements({
  page = 0,
  size = 10,
  creditCardAccountId,
  status,
}: GetCreditCardStatementsParams = {}) {
  const response = await httpClient.get<PageResponse<CreditCardStatement>>(
    "/api/v1/credit-card-statements",
    {
      params: {
        page,
        size,
        creditCardAccountId: creditCardAccountId || undefined,
        status: status || undefined,
      },
    },
  )

  return response.data
}

export async function createCreditCardStatement(
  data: CreateCreditCardStatementRequest,
) {
  const response = await httpClient.post<CreditCardStatement>(
    "/api/v1/credit-card-statements",
    data,
  )

  return response.data
}

export async function addCreditCardStatementItem(
  statementId: string,
  data: CreateCreditCardItemRequest,
) {
  const response = await httpClient.post<FinancialTransaction>(
    `/api/v1/credit-card-statements/${statementId}/items`,
    data,
  )

  return response.data
}

export async function payCreditCardStatement(
  statementId: string,
  data: PayCreditCardStatementRequest,
) {
  const response = await httpClient.post<CreditCardStatement>(
    `/api/v1/credit-card-statements/${statementId}/pay`,
    data,
  )

  return response.data
}

export async function cancelCreditCardStatement(statementId: string) {
  await httpClient.delete(`/api/v1/credit-card-statements/${statementId}`)
}

export async function uploadCreditCardStatementDocument({
  statementId,
  file,
}: {
  statementId: string
  file: File
}) {
  const formData = new FormData()

  formData.append("file", file)

  const response = await httpClient.post<CreditCardStatementDocument>(
    `/api/v1/credit-card-statements/${statementId}/document`,
    formData,
    {
      headers: {
        "Content-Type": "multipart/form-data",
      },
    },
  )

  return response.data
}

export async function downloadCreditCardStatementDocument(
  statementId: string,
) {
  const response = await httpClient.get<Blob>(
    `/api/v1/credit-card-statements/${statementId}/document/download`,
    {
      responseType: "blob",
    },
  )

  return response.data
}

export async function deleteCreditCardStatementDocument(
  statementId: string,
) {
  await httpClient.delete(
    `/api/v1/credit-card-statements/${statementId}/document`,
  )
}

export async function importCreditCardStatementOfx({
  statementId,
  file,
  selection,
}: {
  statementId: string
  file: File
  selection?: ImportSelection
}) {
  const formData = fileImportForm(file, selection)

  const response = await httpClient.post<CreditCardStatementImportResponse>(
    selection
      ? `/api/v1/credit-card-statements/${statementId}/import/ofx/confirm`
      : `/api/v1/credit-card-statements/${statementId}/import-ofx`,
    formData,
    {
      headers: {
        "Content-Type": "multipart/form-data",
      },
    },
  )

  return response.data
}

export async function getCreditCardStatementItems(statementId: string) {
  const response = await httpClient.get<FinancialTransaction[]>(
    `/api/v1/credit-card-statements/${statementId}/items`,
  )

  return response.data
}

export async function importCreditCardStatementFile({
  statementId,
  profile,
  file,
  selection,
}: {
  statementId: string
  profile: ImportProfile
  file: File
  selection?: ImportSelection
}) {
  const formData = fileImportForm(file, selection)

  const response = await httpClient.post<CreditCardStatementImportResponse>(
    `/api/v1/credit-card-statements/${statementId}/import/file${selection ? "/confirm" : ""}`,
    formData,
    {
      params: {
        profile,
      },
      headers: {
        "Content-Type": "multipart/form-data",
      },
    },
  )

  return response.data
}

export async function getCreditCardStatementPayments(
  statementId: string,
) {
  const response = await httpClient.get<
    CreditCardStatementPayment[]
  >(
    `/api/v1/credit-card-statements/${statementId}/payments`,
  )

  return response.data
}

export async function linkCreditCardStatementPayment(
  statementId: string,
  paymentId: string,
  data: LinkCreditCardStatementPaymentRequest,
) {
  const response = await httpClient.post<CreditCardStatementPayment>(
    `/api/v1/credit-card-statements/${statementId}/payments/${paymentId}/link`,
    data,
  )

  return response.data
}

export async function markCreditCardStatementPaymentAsOpeningBalance(
  statementId: string,
  paymentId: string,
) {
  const response = await httpClient.post<CreditCardStatementPayment>(
    `/api/v1/credit-card-statements/${statementId}/payments/${paymentId}/opening-balance`,
  )

  return response.data
}

export async function getCreditCardPaymentReversalCheck(
  statementId: string,
  paymentId: string,
  type: CreditCardPaymentReversalType,
) {
  const response = await httpClient.get<CreditCardPaymentReversalCheck>(
    `/api/v1/credit-card-statements/${statementId}/payments/${paymentId}/reversal-check`,
    { params: { type } },
  )

  return response.data
}

export async function reverseCreditCardPayment(
  statementId: string,
  paymentId: string,
  type: CreditCardPaymentReversalType,
) {
  const response = await httpClient.post<CreditCardPaymentReversalResponse>(
    `/api/v1/credit-card-statements/${statementId}/payments/${paymentId}/reverse`,
    undefined,
    { params: { type } },
  )

  return response.data
}

export async function getCreditCardStatementLibrary({
  page = 0,
  size = 20,
  accountId,
  periodStartDate,
  periodEndDate,
  filename,
}: GetCreditCardStatementLibraryParams = {}) {
  const response =
    await httpClient.get<
      PageResponse<CreditCardStatementLibraryDocument>
    >(
      "/api/v1/credit-card-statements/library",
      {
        params: {
          page,
          size,
          accountId:
            accountId || undefined,
          periodStartDate:
            periodStartDate || undefined,
          periodEndDate:
            periodEndDate || undefined,
          filename:
            filename || undefined,
        },
      },
    )

  return response.data
}
