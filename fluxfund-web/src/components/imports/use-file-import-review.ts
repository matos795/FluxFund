import { useMutation } from "@tanstack/react-query"
import { useState } from "react"
import { toast } from "sonner"

import { getApiErrorMessage } from "@/utils/api-error"
import { previewImportFile, type FileImportPreview } from "@/utils/imports/file-import-preview"

export function useFileImportReview() {
  const [preview, setPreview] = useState<FileImportPreview | null>(null)
  const [selected, setSelected] = useState<number[]>([])
  const mutation = useMutation({ mutationFn: previewImportFile })

  function generate(args: Parameters<typeof previewImportFile>[0]) {
    mutation.mutate(args, {
      onSuccess: (result) => {
        setPreview(result)
        setSelected(result.items.filter((item) => item.status === "READY").map((item) => item.index))
      },
      onError: (error) => toast.error(getApiErrorMessage(error, "Não foi possível gerar a prévia.")),
    })
  }

  function reset() {
    setPreview(null)
    setSelected([])
  }

  return {
    preview,
    selected,
    setSelected,
    generate,
    reset,
    isPending: mutation.isPending,
    selection: preview && selected.length > 0 ? { version: preview.version, indexes: selected } : undefined,
  }
}
