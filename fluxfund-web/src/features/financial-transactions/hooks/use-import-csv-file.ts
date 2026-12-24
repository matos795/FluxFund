import { useMutation, useQueryClient } from "@tanstack/react-query"
import type { ImportSelection } from "@/utils/imports/file-import-preview"

import { importCsvFile } from "../financial-transaction-api"
import { invalidateFinancialData } from "./invalidate-financial-data"
import type { ImportProfile } from "@/utils/imports/import-profile"

type ImportCsvFileMutationData = {
  accountId: string
  profile: ImportProfile
  file: File
  selection?: ImportSelection
}

export function useImportCsvFile() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: ({ accountId, profile, file, selection }: ImportCsvFileMutationData) =>
      importCsvFile({
        accountId,
        profile,
        file,
        selection,
      }),

    onSuccess: () => {
      invalidateFinancialData(queryClient)
    },
  })
}
