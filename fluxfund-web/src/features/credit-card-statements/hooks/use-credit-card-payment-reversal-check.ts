import { useQuery } from "@tanstack/react-query"

import { getCreditCardPaymentReversalCheck } from "../credit-card-statement-api"
import type { CreditCardPaymentReversalType } from "../credit-card-statement-types"

export function useCreditCardPaymentReversalCheck(
  statementId: string,
  paymentId: string | null,
  type: CreditCardPaymentReversalType | null,
) {
  return useQuery({
    queryKey: ["credit-card-payment-reversal-check", statementId, paymentId, type],
    enabled: Boolean(statementId && paymentId && type),
    queryFn: () => getCreditCardPaymentReversalCheck(statementId, paymentId!, type!),
  })
}
