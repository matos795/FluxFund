import { useMutation, useQueryClient } from "@tanstack/react-query"

import { invalidateFinancialData } from "@/features/financial-transactions/hooks/invalidate-financial-data"

import { reverseCreditCardPayment } from "../credit-card-statement-api"
import type { CreditCardPaymentReversalType } from "../credit-card-statement-types"

type ReverseCreditCardPaymentData = {
  statementId: string
  paymentId: string
  type: CreditCardPaymentReversalType
}

export function useReverseCreditCardPayment() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: ({
      statementId,
      paymentId,
      type,
    }: ReverseCreditCardPaymentData) =>
      reverseCreditCardPayment(statementId, paymentId, type),
    onSuccess: (_response, variables) => {
      queryClient.invalidateQueries({ queryKey: ["credit-card-statements"] })
      queryClient.invalidateQueries({
        queryKey: ["credit-card-statement-payments", variables.statementId],
      })
      queryClient.removeQueries({
        queryKey: [
          "credit-card-payment-reversal-check",
          variables.statementId,
          variables.paymentId,
        ],
      })
      invalidateFinancialData(queryClient)
    },
  })
}
