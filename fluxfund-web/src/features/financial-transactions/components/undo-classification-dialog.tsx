import { toast } from "sonner"

import { SafeReversalDialog } from "@/components/layout/safe-reversal-dialog"
import { getApiErrorMessage } from "@/utils/api-error"

import type {
  FinancialTransaction,
} from "../financial-transaction-types"
import { classificationUndoBlockerLabels } from "../classification-undo-labels"
import { useClassificationUndoCheck } from "../hooks/use-classification-undo-check"
import { useUndoFinancialTransactionClassification } from "../hooks/use-undo-financial-transaction-classification"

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
      blockers={(check?.blockers ?? []).map((blocker) => classificationUndoBlockerLabels[blocker])}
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
