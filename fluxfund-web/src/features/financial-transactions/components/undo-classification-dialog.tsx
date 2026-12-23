import { toast } from "sonner"

import { SafeReversalDialog } from "@/components/layout/safe-reversal-dialog"
import { getApiErrorMessage } from "@/utils/api-error"

import type {
  FinancialTransaction,
  TransactionClassificationUndoBlocker,
} from "../financial-transaction-types"
import { useClassificationUndoCheck } from "../hooks/use-classification-undo-check"
import { useUndoFinancialTransactionClassification } from "../hooks/use-undo-financial-transaction-classification"

const blockerLabels: Record<TransactionClassificationUndoBlocker, string> = {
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

type UndoClassificationDialogProps = {
  transaction: FinancialTransaction
  open: boolean
  onOpenChange: (open: boolean) => void
}

export function UndoClassificationDialog({
  transaction,
  open,
  onOpenChange,
}: UndoClassificationDialogProps) {
  const checkQuery = useClassificationUndoCheck(transaction.id, open)
  const undoMutation = useUndoFinancialTransactionClassification()
  const check = checkQuery.data

  function handleConfirm() {
    undoMutation.mutate(transaction.id, {
      onSuccess: () => {
        toast.success("Classificação desfeita. A transação voltou para conferência.")
        onOpenChange(false)
      },
      onError: (error) => {
        toast.error(
          getApiErrorMessage(error, "Não foi possível desfazer a classificação."),
        )
      },
    })
  }

  return (
    <SafeReversalDialog
      open={open}
      onOpenChange={onOpenChange}
      title="Desfazer classificação?"
      actionOriginal="classificação da transação importada"
      willReverse={check?.willRemove ?? []}
      willPreserve={check?.willPreserve ?? []}
      blockers={(check?.blockers ?? []).map((blocker) => blockerLabels[blocker])}
      expectedResult="A transação importada voltará ao estado original de pendência ou conferência."
      isLoading={checkQuery.isLoading}
      isPending={undoMutation.isPending}
      errorMessage={
        checkQuery.isError
          ? "Não foi possível verificar as dependências desta transação."
          : null
      }
      confirmLabel="Desfazer classificação"
      pendingLabel="Desfazendo..."
      onConfirm={handleConfirm}
    />
  )
}
