import { useState } from "react"
import { AlertTriangle, ShieldCheck, Undo2 } from "lucide-react"
import { toast } from "sonner"

import { ConfirmActionDialog } from "@/components/layout/confirm-action-dialog"
import { Checkbox } from "@/components/ui/checkbox"
import { getApiErrorMessage } from "@/utils/api-error"

import { classificationUndoBlockerLabels } from "../classification-undo-labels"
import { useBulkClassificationUndoCheck } from "../hooks/use-bulk-classification-undo-check"
import { useBulkUndoFinancialTransactionClassifications } from "../hooks/use-bulk-undo-financial-transaction-classifications"

type BulkUndoClassificationDialogProps = {
  transactionIds: string[]
  open: boolean
  onOpenChange: (open: boolean) => void
  onComplete: () => void
}

export function BulkUndoClassificationDialog({
  transactionIds,
  open,
  onOpenChange,
  onComplete,
}: BulkUndoClassificationDialogProps) {
  const checkQuery = useBulkClassificationUndoCheck(transactionIds, open)
  const undoMutation = useBulkUndoFinancialTransactionClassifications()
  const [excludedIds, setExcludedIds] = useState<Set<string>>(() => new Set())
  const confirmedIds = new Set(
    (checkQuery.data?.items ?? [])
      .filter((item) => item.canUndo && !excludedIds.has(item.transactionId))
      .map((item) => item.transactionId),
  )

  function toggle(transactionId: string, checked: boolean) {
    setExcludedIds((current) => {
      const next = new Set(current)
      if (checked) next.delete(transactionId)
      else next.add(transactionId)
      return next
    })
  }

  function handleOpenChange(nextOpen: boolean) {
    if (!nextOpen) setExcludedIds(new Set())
    onOpenChange(nextOpen)
  }

  function handleConfirm() {
    undoMutation.mutate(Array.from(confirmedIds), {
      onSuccess: (response) => {
        toast.success(
          response.undoneCount === 1
            ? "1 classificação desfeita com segurança."
            : `${response.undoneCount} classificações desfeitas com segurança.`,
        )
        handleOpenChange(false)
        onComplete()
      },
      onError: (error) => {
        toast.error(getApiErrorMessage(
          error,
          "Nenhuma classificação foi desfeita. Revise novamente os bloqueadores.",
        ))
        void checkQuery.refetch()
      },
    })
  }

  const preview = checkQuery.data

  return (
    <ConfirmActionDialog
      open={open}
      onOpenChange={handleOpenChange}
      title="Desfazer classificações em bloco?"
      description={
        <>
          Ação original: <strong>classificação de transações importadas</strong>.
          Somente os itens confirmados abaixo serão enviados e o conjunto é atômico.
        </>
      }
      confirmLabel={`Desfazer ${confirmedIds.size} classificação(ões)`}
      pendingLabel="Desfazendo..."
      cancelLabel="Voltar"
      isPending={undoMutation.isPending}
      isDisabled={checkQuery.isLoading || checkQuery.isError || confirmedIds.size === 0}
      isDestructive
      icon={<Undo2 className="size-5" />}
      errorMessage={checkQuery.isError
        ? "Não foi possível verificar as dependências das transações selecionadas."
        : null}
      onConfirm={handleConfirm}
    >
      {checkQuery.isLoading ? (
        <p className="text-sm text-muted-foreground">
          Verificando documentos, pagamentos, transferências e snapshots...
        </p>
      ) : preview && (
        <div className="space-y-3">
          <div className="grid grid-cols-3 gap-2 text-center text-sm">
            <div className="rounded-lg border p-2"><strong>{preview.requestedCount}</strong><br />selecionadas</div>
            <div className="rounded-lg border border-emerald-500/30 p-2"><strong>{preview.reversibleCount}</strong><br />reversíveis</div>
            <div className="rounded-lg border border-destructive/30 p-2"><strong>{preview.blockedCount}</strong><br />bloqueadas</div>
          </div>

          <div className="max-h-72 space-y-2 overflow-y-auto pr-1">
            {preview.items.map((item) => (
              <label
                key={item.transactionId}
                className="flex gap-3 rounded-lg border p-3 text-sm"
              >
                <Checkbox
                  checked={confirmedIds.has(item.transactionId)}
                  disabled={!item.canUndo}
                  onCheckedChange={(checked) => toggle(item.transactionId, checked === true)}
                  aria-label={`Selecionar ${item.currentDescription ?? item.rawDescription ?? item.transactionId}`}
                />
                <span className="min-w-0 flex-1">
                  <span className="block truncate font-medium">
                    {item.currentDescription ?? item.rawDescription ?? "Transação importada"}
                  </span>
                  <span className="mt-1 block text-xs text-muted-foreground">
                    {item.canUndo
                      ? `${item.allocationCount} alocação(ões) serão removidas; dados bancários serão preservados.`
                      : item.blockers.map((blocker) => classificationUndoBlockerLabels[blocker]).join(" ")}
                  </span>
                </span>
                {item.canUndo
                  ? <ShieldCheck className="size-4 shrink-0 text-emerald-600" />
                  : <AlertTriangle className="size-4 shrink-0 text-destructive" />}
              </label>
            ))}
          </div>

          <p className="rounded-lg bg-muted/40 p-3 text-xs text-muted-foreground">
            Resultado esperado: cada transação confirmada volta ao estado importado de pendência/conferência.
            A transação bancária, FITID, conta, origem, datas e valores originais são preservados.
          </p>
        </div>
      )}
    </ConfirmActionDialog>
  )
}
