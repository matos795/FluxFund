import { useQuery } from "@tanstack/react-query"

import { getClassificationUndoCheck } from "../financial-transaction-api"

export function useClassificationUndoCheck(
  transactionId: string | null,
  enabled: boolean,
) {
  return useQuery({
    queryKey: ["financial-transaction-classification-undo-check", transactionId],
    enabled: Boolean(transactionId) && enabled,
    queryFn: () => getClassificationUndoCheck(transactionId!),
  })
}
