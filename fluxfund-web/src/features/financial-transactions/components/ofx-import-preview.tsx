import { AlertTriangle, CheckCheck, CircleCheck, Copy, Unplug, X } from "lucide-react"

import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import { Checkbox } from "@/components/ui/checkbox"
import { cn } from "@/lib/utils"
import type {
  OfxImportPreviewItem,
  OfxImportPreviewResponse,
} from "../financial-transaction-types"

type OfxImportPreviewProps = {
  preview: OfxImportPreviewResponse
  selectedExternalIds: string[]
  onSelectedExternalIdsChange: (externalIds: string[]) => void
}

const currencyFormatter = new Intl.NumberFormat("pt-BR", {
  style: "currency",
  currency: "BRL",
})

function statusLabel(item: OfxImportPreviewItem) {
  if (item.status === "EXACT_DUPLICATE") return "Duplicata exata"
  if (item.status === "EXTERNAL_ID_COLLISION") return "Colisão de identificador"
  if (item.status === "POSSIBLE_DUPLICATE") return "Possível duplicata"
  return "Pronto para importar"
}

function statusIcon(item: OfxImportPreviewItem) {
  if (item.status === "EXACT_DUPLICATE") return Copy
  if (item.status === "EXTERNAL_ID_COLLISION") return Unplug
  if (item.status === "POSSIBLE_DUPLICATE") return AlertTriangle
  return CircleCheck
}

function statusClasses(item: OfxImportPreviewItem) {
  if (item.status === "EXACT_DUPLICATE") {
    return "border-muted-foreground/20 bg-muted/30"
  }
  if (item.status === "EXTERNAL_ID_COLLISION") {
    return "border-orange-500/50 bg-orange-500/5"
  }
  if (item.status === "POSSIBLE_DUPLICATE") {
    return "border-amber-500/50 bg-amber-500/5"
  }
  if (item.outsideSelectedPeriod) {
    return "border-destructive/40 bg-destructive/5"
  }
  return "border-emerald-500/30 bg-emerald-500/5"
}

function TransactionDetails({
  label,
  date,
  signedAmount,
  description,
  externalId,
  documentNumber,
}: {
  label: string
  date: string
  signedAmount: number
  description: string
  externalId: string | null
  documentNumber: string | null
}) {
  return (
    <div className="min-w-0 rounded-lg border bg-background/80 p-3">
      <p className="mb-2 text-[11px] font-semibold uppercase tracking-wide text-muted-foreground">
        {label}
      </p>
      <div className="flex flex-wrap items-center justify-between gap-2 text-sm font-medium">
        <span>{date}</span>
        <span>{currencyFormatter.format(signedAmount)}</span>
      </div>
      <p className="mt-2 break-words text-sm">{description}</p>
      <dl className="mt-3 grid gap-1 text-xs text-muted-foreground sm:grid-cols-2">
        <div className="min-w-0">
          <dt className="inline font-medium text-foreground">FITID: </dt>
          <dd className="inline break-all">{externalId || "-"}</dd>
        </div>
        <div className="min-w-0">
          <dt className="inline font-medium text-foreground">Documento: </dt>
          <dd className="inline break-all">{documentNumber || "-"}</dd>
        </div>
      </dl>
    </div>
  )
}

export function OfxImportPreview({
  preview,
  selectedExternalIds,
  onSelectedExternalIdsChange,
}: OfxImportPreviewProps) {
  const availableItems = preview.items.filter(
    (item) => item.status !== "EXACT_DUPLICATE",
  )
  const availableIds = [...new Set(availableItems.map((item) => item.externalId))]
  const selectedCount = availableIds.filter((id) =>
    selectedExternalIds.includes(id),
  ).length
  const counts = {
    ready: preview.items.filter(
      (item) => item.status === "NEW" && !item.outsideSelectedPeriod,
    ).length,
    exact: preview.items.filter((item) => item.status === "EXACT_DUPLICATE").length,
    possible: preview.items.filter(
      (item) => item.status === "POSSIBLE_DUPLICATE",
    ).length,
    collision: preview.items.filter(
      (item) => item.status === "EXTERNAL_ID_COLLISION",
    ).length,
    outside: preview.items.filter((item) => item.outsideSelectedPeriod).length,
  }

  function toggleItem(externalId: string, checked: boolean) {
    if (checked) {
      onSelectedExternalIdsChange([
        ...new Set([...selectedExternalIds, externalId]),
      ])
      return
    }
    onSelectedExternalIdsChange(
      selectedExternalIds.filter((id) => id !== externalId),
    )
  }

  return (
    <section className="overflow-hidden rounded-xl border bg-card shadow-sm">
      <div className="space-y-4 border-b bg-muted/20 p-4">
        <div className="flex flex-col gap-3 lg:flex-row lg:items-start lg:justify-between">
          <div className="space-y-1">
            <h3 className="text-sm font-semibold">Prévia da importação</h3>
            <p className="max-w-3xl text-xs leading-relaxed text-muted-foreground">
              Itens seguros vêm marcados. Possíveis duplicatas, colisões e itens
              fora do período exigem seleção explícita. Duplicatas exatas não
              podem ser importadas novamente.
            </p>
          </div>
          <div className="flex flex-wrap gap-2">
            <Button
              type="button"
              size="sm"
              variant="outline"
              disabled={availableIds.length === 0 || selectedCount === availableIds.length}
              onClick={() => onSelectedExternalIdsChange(availableIds)}
            >
              <CheckCheck className="mr-2 size-4" />
              Selecionar todas disponíveis
            </Button>
            <Button
              type="button"
              size="sm"
              variant="ghost"
              disabled={selectedCount === 0}
              onClick={() => onSelectedExternalIdsChange([])}
            >
              <X className="mr-2 size-4" />
              Desmarcar todas
            </Button>
          </div>
        </div>

        <div className="grid grid-cols-2 gap-2 text-xs sm:grid-cols-3 xl:grid-cols-6">
          {[
            ["Selecionadas", selectedCount],
            ["Prontas", counts.ready],
            ["Duplicatas exatas", counts.exact],
            ["Possíveis", counts.possible],
            ["Colisões", counts.collision],
            ["Fora do período", counts.outside],
          ].map(([label, value]) => (
            <div key={label} className="rounded-lg border bg-background px-3 py-2">
              <p className="text-muted-foreground">{label}</p>
              <p className="mt-0.5 text-base font-semibold">{value}</p>
            </div>
          ))}
        </div>
      </div>

      <div className="max-h-[48vh] space-y-3 overflow-y-auto p-3 sm:p-4">
        {preview.items.map((item, index) => {
          const checked = selectedExternalIds.includes(item.externalId)
          const disabled = item.status === "EXACT_DUPLICATE"
          const Icon = statusIcon(item)

          return (
            <div
              key={`${item.externalId}-${item.date}-${index}`}
              className={cn("rounded-xl border p-3 sm:p-4", statusClasses(item))}
            >
              <div className="flex items-start gap-3">
                <Checkbox
                  id={`ofx-preview-${index}`}
                  className="mt-1"
                  checked={checked}
                  disabled={disabled}
                  onCheckedChange={(value) => toggleItem(item.externalId, value === true)}
                  aria-label={`Selecionar ${item.description}`}
                />
                <div className="min-w-0 flex-1 space-y-3">
                  <label
                    htmlFor={`ofx-preview-${index}`}
                    className={cn(
                      "flex flex-wrap items-center gap-2",
                      disabled ? "cursor-not-allowed" : "cursor-pointer",
                    )}
                  >
                    <Badge variant="outline" className="bg-background/80">
                      <Icon className="mr-1.5 size-3" />
                      {statusLabel(item)}
                    </Badge>
                    {item.outsideSelectedPeriod && (
                      <Badge variant="destructive">Fora do período</Badge>
                    )}
                    {item.suspicionReason && (
                      <span className="text-xs text-muted-foreground">
                        {item.suspicionReason}
                      </span>
                    )}
                  </label>

                  <div
                    className={cn(
                      "grid gap-3",
                      item.existingTransaction && "lg:grid-cols-2",
                    )}
                  >
                    {item.existingTransaction && (
                      <TransactionDetails
                        label="Transação existente"
                        date={item.existingTransaction.date}
                        signedAmount={item.existingTransaction.signedAmount}
                        description={item.existingTransaction.description}
                        externalId={item.existingTransaction.externalId}
                        documentNumber={item.existingTransaction.documentNumber}
                      />
                    )}
                    <TransactionDetails
                      label={item.existingTransaction ? "Transação do arquivo" : "Transação a importar"}
                      date={item.date}
                      signedAmount={item.signedAmount}
                      description={item.description}
                      externalId={item.externalId}
                      documentNumber={item.documentNumber}
                    />
                  </div>
                </div>
              </div>
            </div>
          )
        })}
      </div>
    </section>
  )
}
