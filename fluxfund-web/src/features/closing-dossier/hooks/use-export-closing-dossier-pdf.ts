import { useMutation, useQueryClient } from "@tanstack/react-query"

import { exportClosingDossierPdf } from "../closing-dossier-api"

export function useExportClosingDossierPdf() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: exportClosingDossierPdf,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ["closing-dossier-archives"] }),
  })
}
