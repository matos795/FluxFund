import { httpClient } from "@/api/http-client"
import { fileImportForm, type ImportSelection } from "@/utils/imports/file-import-preview"
import type { PageResponse } from "@/types/page-response"
import type { BulkCancelFinancialTransactionsResponse, BulkClassificationUndoCheck, BulkClassificationUndoResponse, ClassificationUndoCheck, ClassificationUndoResponse, ClassifyFinancialTransactionRequest, CreateAccountTransferRequest, CreateFinancialTransactionRequest, CreateTransactionAllocationRequest, FinancialTransaction, FinancialTransactionClassificationSuggestion, ImportCsvResponse, ImportOfxResponse, OfxImportConfirmRequest, OfxImportPreviewResponse, TransactionAllocation, TransferDirection, TransferMatchSuggestion, UpdateFinancialTransactionRequest, UpdateTransactionAllocationRequest } from "./financial-transaction-types"
import type { ImportProfile } from "@/utils/imports/import-profile"

type GetFinancialTransactionsParams = {
  page?: number
  size?: number
  type?: string
  status?: string
  accountId?: string
  categoryId?: string
  fundId?: string
  description?: string
  settlementDateFrom?: string
  settlementDateTo?: string
  source?: string
  onlyUnclassified?: boolean
  onlyUnallocated?: boolean
  sort?: string
}

export async function getFinancialTransactions({
  page = 0,
  size = 10,
  type,
  status,
  accountId,
  categoryId,
  fundId,
  description,
  settlementDateFrom,
  settlementDateTo,
  source,
  onlyUnclassified,
  onlyUnallocated,
  sort
}: GetFinancialTransactionsParams = {}) {
  const response = await httpClient.get<PageResponse<FinancialTransaction>>(
    "/api/v1/financial-transactions",
    {
      params: {
        page,
        size,
        type: type || undefined,
        status: status || undefined,
        source: source || undefined,
        accountId: accountId || undefined,
        categoryId: categoryId || undefined,
        fundId: fundId || undefined,
        description: description || undefined,
        settlementDateFrom: settlementDateFrom || undefined,
        settlementDateTo: settlementDateTo || undefined,
        onlyUnclassified: onlyUnclassified || undefined,
        onlyUnallocated: onlyUnallocated || undefined,
        sort: sort || undefined,
      },
    },
  )

  return response.data
}

export async function getFinancialTransactionById(id: string) {
  const response = await httpClient.get<FinancialTransaction>(
    `/api/v1/financial-transactions/${id}`,
  )

  return response.data
}

export async function createFinancialTransaction(
  data: CreateFinancialTransactionRequest,
) {
  const response = await httpClient.post<FinancialTransaction>(
    "/api/v1/financial-transactions", data)

  return response.data
}

export async function updateFinancialTransaction(
  id: string,
  data: UpdateFinancialTransactionRequest,
) {
  const response = await httpClient.put<FinancialTransaction>(
    `/api/v1/financial-transactions/${id}`,
    data)

  return response.data
}

export async function cancelFinancialTransaction(id: string) {
  await httpClient.delete(`/api/v1/financial-transactions/${id}`)
}

export async function bulkCancelFinancialTransactions(
  transactionIds:
    string[],
) {
  const response =
    await httpClient.post<BulkCancelFinancialTransactionsResponse>(
      "/api/v1/financial-transactions/bulk-cancel",
      {
        transactionIds,
      },
    )

  return response.data
}

export async function addTransactionAllocation(
  transactionId: string,
  data: CreateTransactionAllocationRequest,
) {
  const response = await httpClient.post<TransactionAllocation>(
    `/api/v1/financial-transactions/${transactionId}/allocations`, data)

  return response.data
}

export async function addTransactionAllocationsBatch(
  transactionId: string,
  allocations: CreateTransactionAllocationRequest[],
) {
  const response = await httpClient.post<TransactionAllocation[]>(
    `/api/v1/financial-transactions/${transactionId}/allocations/batch`,
    {
      allocations,
    },
  )

  return response.data
}

export async function updateTransactionAllocation(
  transactionId: string,
  allocationId: string,
  data: UpdateTransactionAllocationRequest,
) {
  const response = await httpClient.put<TransactionAllocation>(
    `/api/v1/financial-transactions/${transactionId}/allocations/${allocationId}`,
    data)

  return response.data
}

export async function deleteTransactionAllocation(
  transactionId: string,
  allocationId: string,
) {
  await httpClient.delete(
    `/api/v1/financial-transactions/${transactionId}/allocations/${allocationId}`)
}

export async function importOfxFile({
  accountId,
  file,
}: {
  accountId: string
  file: File
}) {
  const formData = new FormData()
  formData.append("file", file)

  const response = await httpClient.post<ImportOfxResponse>(
    "/api/v1/financial-transactions/import/ofx",
    formData,
    {
      params: {
        accountId,
      },
      headers: {
        "Content-Type": "multipart/form-data",
      },
    },
  )

  return response.data
}

export async function previewOfxFile({
  accountId,
  file,
  periodStart,
  periodEnd,
}: {
  accountId: string
  file: File
  periodStart?: string
  periodEnd?: string
}) {
  const formData = new FormData()
  formData.append("file", file)
  const response = await httpClient.post<OfxImportPreviewResponse>(
    "/api/v1/financial-transactions/import/ofx/preview",
    formData,
    {
      params: { accountId, periodStart: periodStart || undefined, periodEnd: periodEnd || undefined },
      headers: { "Content-Type": "multipart/form-data" },
    },
  )
  return response.data
}

export async function confirmOfxImport({
  accountId,
  file,
  request,
}: {
  accountId: string
  file: File
  request: OfxImportConfirmRequest
}) {
  const formData = new FormData()
  formData.append("file", file)
  formData.append("request", new Blob([JSON.stringify(request)], { type: "application/json" }))
  const response = await httpClient.post<ImportOfxResponse>(
    "/api/v1/financial-transactions/import/ofx/confirm",
    formData,
    {
      params: { accountId },
      headers: { "Content-Type": "multipart/form-data" },
    },
  )
  return response.data
}

export async function importCsvFile({
  accountId,
  profile,
  file,
  selection,
}: {
  accountId: string
  profile: ImportProfile
  file: File
  selection?: ImportSelection
}) {
  const formData = fileImportForm(file, selection)

  const response = await httpClient.post<ImportCsvResponse>(
    selection ? "/api/v1/financial-transactions/import/csv/confirm" : "/api/v1/financial-transactions/import/csv",
    formData,
    {
      params: {
        accountId,
        profile,
      },
      headers: {
        "Content-Type": "multipart/form-data",
      },
    },
  )

  return response.data
}

export async function classifyFinancialTransaction({
  transactionId,
  data,
}: {
  transactionId: string
  data: ClassifyFinancialTransactionRequest
}) {
  const response = await httpClient.put<FinancialTransaction>(
    `/api/v1/financial-transactions/${transactionId}/classify`, data)

  return response.data
}

export async function getClassificationUndoCheck(transactionId: string) {
  const response = await httpClient.get<ClassificationUndoCheck>(
    `/api/v1/financial-transactions/${transactionId}/classification/undo-check`,
  )

  return response.data
}

export async function undoFinancialTransactionClassification(
  transactionId: string,
) {
  const response = await httpClient.post<ClassificationUndoResponse>(
    `/api/v1/financial-transactions/${transactionId}/classification/undo`,
  )

  return response.data
}

export async function getBulkClassificationUndoCheck(transactionIds: string[]) {
  const response = await httpClient.post<BulkClassificationUndoCheck>(
    "/api/v1/financial-transactions/classification/bulk-undo-check",
    { transactionIds },
  )

  return response.data
}

export async function undoBulkFinancialTransactionClassifications(
  transactionIds: string[],
) {
  const response = await httpClient.post<BulkClassificationUndoResponse>(
    "/api/v1/financial-transactions/classification/bulk-undo",
    { transactionIds },
  )

  return response.data
}

export type ExportSettledFinancialTransactionsParams = {
  startDate?: string
  endDate?: string
}

export async function exportSettledFinancialTransactionsExcel({
  startDate,
  endDate,
}: ExportSettledFinancialTransactionsParams) {
  const response = await httpClient.get<Blob>(
    "/api/v1/financial-transactions/export/settled.xlsx",
    {
      params: {
        startDate,
        endDate,
      },
      responseType: "blob",
    },
  )

  return response.data
}

export async function createAccountTransfer(
  data: CreateAccountTransferRequest,
) {
  const response = await httpClient.post<FinancialTransaction[]>(
    "/api/v1/financial-transactions/transfers",
    data,
  )

  return response.data
}

export async function cancelAccountTransfer(transactionId: string) {
  await httpClient.delete(
    `/api/v1/financial-transactions/${transactionId}/transfer`,
  )
}

export async function getClassificationSuggestion(transactionId: string) {
  const response =
    await httpClient.get<FinancialTransactionClassificationSuggestion>(
      `/api/v1/financial-transactions/${transactionId}/classification-suggestion`,
    )

  return response.data
}

export async function getTransferMatchSuggestion(
  transactionId: string,
) {
  const response =
    await httpClient.get<TransferMatchSuggestion>(
      `/api/v1/financial-transactions/${transactionId}/transfer-match-suggestion`,
    )

  return response.data
}

export async function pairTransferTransactions(
  transactionId: string,
  matchingTransactionId: string,
) {
  const response =
    await httpClient.post<FinancialTransaction[]>(
      `/api/v1/financial-transactions/${transactionId}/transfer-match/${matchingTransactionId}`,
    )

  return response.data
}

export type GetDraftTransferMatchSuggestionParams = {
  accountId: string
  direction: TransferDirection
  transferDate: string
  amount: number
}

export async function getDraftTransferMatchSuggestion({
  accountId,
  direction,
  transferDate,
  amount,
}: GetDraftTransferMatchSuggestionParams) {
  const response =
    await httpClient.get<TransferMatchSuggestion>(
      "/api/v1/financial-transactions/transfer-match-suggestion/draft",
      {
        params: {
          accountId,
          direction,
          transferDate,
          amount,
        },
      },
    )

  return response.data
}
