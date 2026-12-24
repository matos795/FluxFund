import { httpClient } from "@/api/http-client"

type ImportStatus =
  | "READY" | "RESTORE" | "PAYMENT" | "RECONCILE"
  | "DUPLICATE" | "PREVIOUS_PAYMENT" | "REVIEW" | "INVALID"

export type ImportPreviewItem = {
  index: number
  date: string | null
  description: string
  amount: number | null
  externalId: string | null
  documentNumber: string | null
  installmentNumber: number | null
  installmentCount: number | null
  status: ImportStatus
  reason: string | null
}

export type FileImportPreview = {
  items: ImportPreviewItem[]
  version: string
  openingBalance: { previousBalance: number; previousCredit: number } | null
}

export type ImportSelection = { version: string; indexes: number[] }

export function isSelectableImportItem(item: ImportPreviewItem) {
  return ["READY", "RESTORE", "PAYMENT", "RECONCILE"].includes(item.status)
}

export function fileImportForm(file: File, selection?: ImportSelection) {
  const form = new FormData()
  form.append("file", file)
  if (selection) {
    form.append("selection", new Blob([JSON.stringify(selection)], { type: "application/json" }))
  }
  return form
}

export async function previewImportFile({ path, file, params }: {
  path: string
  file: File
  params?: Record<string, string>
}) {
  const response = await httpClient.post<FileImportPreview>(`${path}/preview`, fileImportForm(file), { params })
  return response.data
}
