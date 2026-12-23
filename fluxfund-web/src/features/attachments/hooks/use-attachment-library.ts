import { useQuery } from "@tanstack/react-query"

import { getAttachmentLibrary } from "../attachment-api"
import type { AttachmentType } from "../attachment-types"

export function useAttachmentLibrary({
  page,
  type,
  search,
}: {
  page: number
  type?: AttachmentType
  search?: string
}) {
  return useQuery({
    queryKey: ["attachment-library", { page, type, search }],
    queryFn: () => getAttachmentLibrary({ page, size: 10, type, search }),
  })
}
