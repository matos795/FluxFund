export type AttachmentType =
  | "RECEIPT"
  | "INVOICE"
  | "PROOF_OF_PAYMENT"
  | "CONTRACT"
  | "OTHER"

export type Attachment = {
  id: string
  type: AttachmentType
  originalFilename: string
  contentType: string | null
  sizeBytes: number | null
  uploadedAt: string
  createdAt: string
  updatedAt: string | null
}

export type AttachmentLibraryItem = Attachment & {
  transactionId: string
  transactionDescription: string
  transactionDate: string | null
  accountId: string
  accountName: string
}
