import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"

import { deleteClosingDossierArchive, getClosingDossierArchives } from "../closing-dossier-api"

export function useClosingDossierArchives(params: {
  page: number
  periodStart?: string
  periodEnd?: string
}) {
  return useQuery({
    queryKey: ["closing-dossier-archives", params],
    queryFn: () => getClosingDossierArchives(params),
  })
}

export function useDeleteClosingDossierArchive() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: deleteClosingDossierArchive,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ["closing-dossier-archives"] }),
  })
}
