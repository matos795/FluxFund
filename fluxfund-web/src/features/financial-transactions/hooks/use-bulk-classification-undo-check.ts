import { useQuery } from "@tanstack/react-query"

import { getBulkClassificationUndoCheck } from "../financial-transaction-api"

export function useBulkClassificationUndoCheck(
  transactionIds: string[],
  enabled: boolean,
) {
  return useQuery({
    queryKey: ["financial-transaction-classification-bulk-undo-check", transactionIds],
    queryFn: () => getBulkClassificationUndoCheck(transactionIds),
    enabled: enabled && transactionIds.length > 0,
  })
}
