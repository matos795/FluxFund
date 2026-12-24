import { useMutation, useQueryClient } from "@tanstack/react-query"
import type { ImportSelection } from "@/utils/imports/file-import-preview"

import { invalidateFinancialData } from "@/features/financial-transactions/hooks/invalidate-financial-data"
import { importCreditCardStatementOfx } from "../credit-card-statement-api"

type ImportCreditCardStatementOfxData = {
  statementId: string
  file: File
  selection?: ImportSelection
}

export function useImportCreditCardStatementOfx() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: ({ statementId, file, selection }: ImportCreditCardStatementOfxData) =>
      importCreditCardStatementOfx({ statementId, file, selection }),
    onSuccess: (_result, variables) => {
      queryClient.invalidateQueries({ queryKey: ["credit-card-statements"] })
      queryClient.invalidateQueries({
        queryKey: [
          "credit-card-statement-payments",
          variables.statementId,
        ],
      })
      invalidateFinancialData(queryClient)
    },
  })
}
