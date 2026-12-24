import { useMutation, useQueryClient } from "@tanstack/react-query"
import type { ImportSelection } from "@/utils/imports/file-import-preview"

import { invalidateFinancialData } from "@/features/financial-transactions/hooks/invalidate-financial-data"
import { importCreditCardStatementFile } from "../credit-card-statement-api"
import type { ImportProfile } from "@/utils/imports/import-profile"

type ImportCreditCardStatementFileData = {
  statementId: string
  profile: ImportProfile
  file: File
  selection?: ImportSelection
}

export function useImportCreditCardStatementFile() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: ({ statementId, profile, file, selection }: ImportCreditCardStatementFileData) =>
      importCreditCardStatementFile({
        statementId,
        profile,
        file,
        selection,
      }),

    onSuccess: (_data, variables) => {
      queryClient.invalidateQueries({ queryKey: ["credit-card-statements"] })
      queryClient.invalidateQueries({
        queryKey: ["credit-card-statement-items", variables.statementId],
      })
      invalidateFinancialData(queryClient)
    },
  })
}
