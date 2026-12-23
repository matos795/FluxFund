import type { TransactionClassificationUndoBlocker } from "./financial-transaction-types"

export const classificationUndoBlockerLabels: Record<TransactionClassificationUndoBlocker, string> = {
  NOT_IMPORTED: "Somente transações importadas podem voltar ao estado de conferência.",
  TECHNICAL_MOVEMENT: "Movimentos técnicos não podem ter a classificação desfeita.",
  NOT_CLASSIFIED: "A transação não possui classificação para desfazer.",
  ORIGINAL_STATE_UNAVAILABLE:
    "O estado original não foi registrado. Classificações anteriores a esta versão não podem ser revertidas com segurança.",
  ATTACHMENTS: "Há anexos vinculados à transação.",
  RECEIPTS: "Há recibos vinculados à transação.",
  CREDIT_CARD_PAYMENT: "A transação está vinculada a um pagamento de cartão.",
  PAIRED_TRANSFER: "A transferência possui outra ponta vinculada.",
  CREDIT_CARD_STATEMENT_LOCKED: "A fatura vinculada está paga ou cancelada.",
}
