import { useMutation, useQueryClient } from "@tanstack/react-query"

import { undoBulkFinancialTransactionClassifications } from "../financial-transaction-api"
import { invalidateFinancialData } from "./invalidate-financial-data"

export function useBulkUndoFinancialTransactionClassifications() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: undoBulkFinancialTransactionClassifications,
    onSuccess: async () => {
      await invalidateFinancialData(queryClient)
      queryClient.removeQueries({
        queryKey: ["financial-transaction-classification-bulk-undo-check"],
      })
      queryClient.removeQueries({
        queryKey: ["financial-transaction-classification-undo-check"],
      })
    },
  })
}
