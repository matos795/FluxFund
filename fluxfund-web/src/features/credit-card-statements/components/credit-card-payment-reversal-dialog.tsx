import { toast } from "sonner"

import { SafeReversalDialog } from "@/components/layout/safe-reversal-dialog"
import { getApiErrorMessage } from "@/utils/api-error"
import { formatCurrency } from "@/utils/formatters"

import type {
  CreditCardPaymentReversalBlocker,
  CreditCardPaymentReversalType,
  CreditCardStatementPayment,
} from "../credit-card-statement-types"
import { useCreditCardPaymentReversalCheck } from "../hooks/use-credit-card-payment-reversal-check"
import { useReverseCreditCardPayment } from "../hooks/use-reverse-credit-card-payment"

const blockerLabels: Record<CreditCardPaymentReversalBlocker, string> = {
  PAYMENT_NOT_LINKED: "Este pagamento não está vinculado a uma saída bancária.",
  PAYMENT_NOT_OPENING_BALANCE: "Este pagamento não está marcado como saldo inicial.",
  MANUAL_TRANSACTION_REQUIRES_PAYMENT_UNDO:
    "A transferência foi criada manualmente; desfaça o registro completo do pagamento.",
  IMPORTED_STATEMENT_PAYMENT:
    "O pagamento veio da fatura importada e não pode ser apagado; apenas o vínculo bancário pode ser corrigido.",
  ORIGINAL_TRANSACTION_STATE_UNAVAILABLE:
    "O estado original da transação bancária não foi registrado e não pode ser restaurado com segurança.",
  ATTACHMENTS: "Há anexos vinculados à transação de pagamento.",
  RECEIPTS: "Há recibos vinculados à transação de pagamento.",
  TRANSACTION_CHANGED: "A transação vinculada foi alterada depois da conciliação.",
  SHARED_PAYMENT_TRANSACTION: "A mesma transação está vinculada a mais de um pagamento.",
}

const actionLabels: Record<CreditCardPaymentReversalType, string> = {
  UNLINK_BANK_TRANSACTION: "conciliação com uma saída bancária",
  UNDO_PAYMENT_REGISTRATION: "registro de pagamento da fatura",
  UNMARK_OPENING_BALANCE: "marcação como pagamento anterior ao início",
}

const titleLabels: Record<CreditCardPaymentReversalType, string> = {
  UNLINK_BANK_TRANSACTION: "Desvincular saída bancária?",
  UNDO_PAYMENT_REGISTRATION: "Desfazer pagamento?",
  UNMARK_OPENING_BALANCE: "Desfazer marcação histórica?",
}

type CreditCardPaymentReversalDialogProps = {
  statementId: string
  payment: CreditCardStatementPayment | null
  type: CreditCardPaymentReversalType | null
  onOpenChange: (open: boolean) => void
}

export function CreditCardPaymentReversalDialog({
  statementId,
  payment,
  type,
  onOpenChange,
}: CreditCardPaymentReversalDialogProps) {
  const checkQuery = useCreditCardPaymentReversalCheck(
    statementId,
    payment?.id ?? null,
    type,
  )
  const reversalMutation = useReverseCreditCardPayment()
  const check = checkQuery.data
  const open = Boolean(payment && type)

  function handleConfirm() {
    if (!payment || !type) return

    reversalMutation.mutate(
      { statementId, paymentId: payment.id, type },
      {
        onSuccess: (response) => {
          toast.success(
            `Reversão concluída. Restante da fatura: ${response.outstandingAmountAfter.toLocaleString("pt-BR", {
              style: "currency",
              currency: "BRL",
            })}.`,
          )
          onOpenChange(false)
        },
        onError: (error) => {
          toast.error(
            getApiErrorMessage(error, "Não foi possível concluir a reversão."),
          )
        },
      },
    )
  }

  return (
    <SafeReversalDialog
      open={open}
      onOpenChange={onOpenChange}
      title={type ? titleLabels[type] : "Reverter pagamento?"}
      actionOriginal={type ? actionLabels[type] : "operação de pagamento"}
      willReverse={check?.willReverse ?? []}
      willPreserve={check?.willPreserve ?? []}
      blockers={(check?.blockers ?? []).map((blocker) => blockerLabels[blocker])}
      expectedResult={
        check
          ? `${check.expectedResult} Total pago projetado: ${formatCurrency(check.projectedPaidAmount)}. Saldo restante projetado: ${formatCurrency(check.projectedOutstandingAmount)}.`
          : null
      }
      isLoading={checkQuery.isLoading}
      isPending={reversalMutation.isPending}
      errorMessage={
        checkQuery.isError
          ? "Não foi possível verificar as dependências deste pagamento."
          : null
      }
      confirmLabel="Confirmar reversão"
      pendingLabel="Revertendo..."
      onConfirm={handleConfirm}
    />
  )
}
