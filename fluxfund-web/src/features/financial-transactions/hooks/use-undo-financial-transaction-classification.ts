import { useMutation, useQueryClient } from "@tanstack/react-query"

import { undoFinancialTransactionClassification } from "../financial-transaction-api"
import { invalidateFinancialData } from "./invalidate-financial-data"

export function useUndoFinancialTransactionClassification() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: undoFinancialTransactionClassification,
    onSuccess: (_response, transactionId) => {
      invalidateFinancialData(queryClient)
      queryClient.invalidateQueries({
        queryKey: ["financial-transaction", transactionId],
      })
      queryClient.removeQueries({
        queryKey: ["financial-transaction-classification-undo-check", transactionId],
      })
    },
  })
}
