import { httpClient } from "@/api/http-client"
import type { PageResponse } from "@/types/page-response"
import type { Attachment, AttachmentLibraryItem, AttachmentType } from "./attachment-types"

export async function getTransactionAttachments(transactionId: string) {
  const response = await httpClient.get<Attachment[]>(
    `/api/v1/financial-transactions/${transactionId}/attachments`,
  )

  return response.data
}

export async function uploadAttachment({
  transactionId,
  type,
  file,
}: {
  transactionId: string
  type: AttachmentType
  file: File
}) {
  const formData = new FormData()
  formData.append("type", type)
  formData.append("file", file)

  const response = await httpClient.post<Attachment>(
    `/api/v1/financial-transactions/${transactionId}/attachments`,
    formData,
  )

  return response.data
}

export async function deleteAttachment(attachmentId: string) {
  await httpClient.delete(`/api/v1/attachments/${attachmentId}`)
}

export async function downloadAttachment(attachmentId: string) {
  const response = await httpClient.get<Blob>(
    `/api/v1/attachments/${attachmentId}/download`,
    {
      responseType: "blob",
    },
  )

  return response.data
}

export async function getAttachmentLibrary({
  page = 0,
  size = 10,
  type,
  search,
}: {
  page?: number
  size?: number
  type?: AttachmentType
  search?: string
}) {
  const response = await httpClient.get<PageResponse<AttachmentLibraryItem>>(
    "/api/v1/attachments",
    {
      params: { page, size, type, search: search || undefined, sort: "uploadedAt,desc" },
    },
  )
  return response.data
}
