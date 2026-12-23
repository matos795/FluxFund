import { AlertTriangle, CheckCircle2, ShieldCheck, Undo2 } from "lucide-react"

import { ConfirmActionDialog } from "@/components/layout/confirm-action-dialog"

type SafeReversalDialogProps = {
  open: boolean
  onOpenChange: (open: boolean) => void
  title: string
  actionOriginal: string
  willReverse: string[]
  willPreserve: string[]
  blockers: string[]
  expectedResult?: string | null
  isLoading?: boolean
  isPending?: boolean
  errorMessage?: string | null
  confirmLabel: string
  pendingLabel: string
  onConfirm: () => void
}

function ReversalList({ items }: { items: string[] }) {
  return (
    <ul className="mt-2 space-y-1 text-sm text-muted-foreground">
      {items.map((item) => (
        <li key={item} className="flex gap-2">
          <span aria-hidden="true">•</span>
          <span>{item}</span>
        </li>
      ))}
    </ul>
  )
}

export function SafeReversalDialog({
  open,
  onOpenChange,
  title,
  actionOriginal,
  willReverse,
  willPreserve,
  blockers,
  expectedResult,
  isLoading = false,
  isPending = false,
  errorMessage,
  confirmLabel,
  pendingLabel,
  onConfirm,
}: SafeReversalDialogProps) {
  return (
    <ConfirmActionDialog
      open={open}
      onOpenChange={onOpenChange}
      title={title}
      description={
        <>
          Ação original: <strong>{actionOriginal}</strong>. Confira o preview
          antes de confirmar.
        </>
      }
      confirmLabel={confirmLabel}
      pendingLabel={pendingLabel}
      cancelLabel="Voltar"
      isPending={isPending}
      isDisabled={isLoading || blockers.length > 0 || Boolean(errorMessage)}
      isDestructive
      errorMessage={errorMessage}
      icon={<Undo2 className="size-5" />}
      onConfirm={onConfirm}
    >
      {isLoading ? (
        <p className="text-sm text-muted-foreground">
          Verificando dependências e calculando o resultado...
        </p>
      ) : (
        <div className="space-y-3">
          <section className="rounded-lg border p-3">
            <div className="flex items-center gap-2 text-sm font-medium">
              <Undo2 className="size-4" />
              O que será revertido
            </div>
            <ReversalList items={willReverse} />
          </section>

          <section className="rounded-lg border p-3">
            <div className="flex items-center gap-2 text-sm font-medium">
              <ShieldCheck className="size-4 text-emerald-600" />
              O que será preservado
            </div>
            <ReversalList items={willPreserve} />
          </section>

          {blockers.length > 0 && (
            <section className="rounded-lg border border-destructive/30 bg-destructive/5 p-3">
              <div className="flex items-center gap-2 text-sm font-medium text-destructive">
                <AlertTriangle className="size-4" />
                Reversão bloqueada
              </div>
              <ReversalList items={blockers} />
            </section>
          )}

          {expectedResult && blockers.length === 0 && (
            <section className="rounded-lg border bg-muted/30 p-3">
              <div className="flex items-center gap-2 text-sm font-medium">
                <CheckCircle2 className="size-4" />
                Resultado esperado
              </div>
              <p className="mt-2 text-sm text-muted-foreground">
                {expectedResult}
              </p>
            </section>
          )}
        </div>
      )}
    </ConfirmActionDialog>
  )
}
