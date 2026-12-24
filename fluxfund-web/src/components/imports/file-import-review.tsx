import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import { Checkbox } from "@/components/ui/checkbox"
import {
  isSelectableImportItem,
  type FileImportPreview,
  type ImportPreviewItem,
} from "@/utils/imports/file-import-preview"

const labels: Record<ImportPreviewItem["status"], string> = {
  READY: "Pronto para importar",
  RESTORE: "Restaurar item cancelado",
  PAYMENT: "Registrar pagamento",
  RECONCILE: "Conciliar pagamento existente",
  DUPLICATE: "Duplicata",
  PREVIOUS_PAYMENT: "Pagamento do saldo anterior",
  REVIEW: "Revisão necessária",
  INVALID: "Linha inválida",
}

const money = new Intl.NumberFormat("pt-BR", { style: "currency", currency: "BRL" })

export function FileImportReview({ preview, selected, onChange, disabled }: {
  preview: FileImportPreview
  selected: number[]
  onChange: (indexes: number[]) => void
  disabled: boolean
}) {
  const available = preview.items.filter(isSelectableImportItem).map((item) => item.index)
  const selectedIndexes = new Set(selected)

  return (
    <section className="overflow-hidden rounded-xl border bg-card">
      <div className="space-y-3 border-b bg-muted/30 p-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h3 className="text-sm font-semibold">Prévia da importação</h3>
            <p className="mt-1 text-xs text-muted-foreground" aria-live="polite">
              {selected.length} selecionadas · {available.length} disponíveis · {preview.items.length - available.length} bloqueadas
            </p>
          </div>
          <div className="flex flex-wrap gap-2">
            <Button type="button" variant="outline" size="sm"
              disabled={disabled || selected.length === available.length}
              onClick={() => onChange(available)}>
              Selecionar todas disponíveis
            </Button>
            <Button type="button" variant="ghost" size="sm"
              disabled={disabled || selected.length === 0}
              onClick={() => onChange([])}>
              Desmarcar todas
            </Button>
          </div>
        </div>
        {preview.items.some((item) => isSelectableImportItem(item) && item.status !== "READY") && (
          <p className="text-xs text-muted-foreground">
            Pagamentos, conciliações e restaurações exigem seleção.
          </p>
        )}
        {preview.openingBalance && (
          <p className="text-xs text-muted-foreground">
            Ao importar, a fatura também recebe o saldo anterior de {money.format(preview.openingBalance.previousBalance)}
            {" "}e o crédito anterior de {money.format(preview.openingBalance.previousCredit)}, calculados com o OFX completo.
          </p>
        )}
      </div>
      {preview.items.length === 0 && (
        <p className="p-4 text-sm text-muted-foreground">O arquivo não contém lançamentos.</p>
      )}
      <ul className="max-h-[48vh] divide-y overflow-y-auto">
        {preview.items.map((item) => {
          const selectable = isSelectableImportItem(item)
          return (
            <li key={item.index} className="flex items-start gap-3 p-3 sm:px-4">
              <Checkbox
                className="mt-1"
                aria-label={`Selecionar linha ${item.index + 1}: ${item.description}`}
                checked={selectedIndexes.has(item.index)}
                disabled={disabled || !selectable}
                onCheckedChange={(checked) => onChange(checked === true
                  ? [...selected, item.index]
                  : selected.filter((index) => index !== item.index))}
              />
              <div className="grid min-w-0 flex-1 gap-2 sm:grid-cols-[minmax(0,1fr)_auto]">
                <div className="space-y-1">
                  <p className="break-words text-sm font-medium">{item.description}</p>
                  <p className="break-all text-xs text-muted-foreground">
                    {[item.date?.split("-").reverse().join("/"), item.externalId,
                      item.documentNumber && item.documentNumber !== item.externalId && `Doc. ${item.documentNumber}`,
                      item.installmentNumber && `Parcela ${item.installmentNumber}/${item.installmentCount}`]
                      .filter(Boolean).join(" · ")}
                  </p>
                  {item.reason && <p className="text-xs text-muted-foreground">{item.reason}</p>}
                </div>
                <div className="flex flex-wrap items-start gap-2 sm:flex-col sm:items-end">
                  <span className="text-sm font-medium tabular-nums">{item.amount == null ? "—" : money.format(item.amount)}</span>
                  <Badge variant={selectable ? "outline" : "secondary"}>{labels[item.status]}</Badge>
                </div>
              </div>
            </li>
          )
        })}
      </ul>
    </section>
  )
}
