import { useState } from "react"
import { Wrench } from "lucide-react"
import { useMutation } from "@tanstack/react-query"
import { toast } from "sonner"

import { Button } from "@/components/ui/button"
import { Dialog, DialogTrigger } from "@/components/ui/dialog"
import { AppDialogBody, AppDialogContent, AppDialogFooter, AppDialogHeader } from "@/components/layout/app-dialog"
import { getApiErrorMessage } from "@/utils/api-error"
import { executeBradescoInstallmentRepair, previewBradescoInstallmentRepair } from "../credit-card-statement-api"
import type { BradescoInstallmentRepairPreviewItem } from "../credit-card-statement-types"

export function BradescoInstallmentRepairDialog() {
  const [open, setOpen] = useState(false)
  const [items, setItems] = useState<BradescoInstallmentRepairPreviewItem[]>([])
  const [selectedIds, setSelectedIds] = useState<string[]>([])

  const previewMutation = useMutation({
    mutationFn: previewBradescoInstallmentRepair,
    onSuccess: (result) => {
      setItems(result)
      setSelectedIds(result.filter((item) => item.safeToRepair).map((item) => item.transactionId))
    },
    onError: (error) => toast.error(getApiErrorMessage(error, "Não foi possível gerar a prévia da reparação.")),
  })
  const executeMutation = useMutation({
    mutationFn: executeBradescoInstallmentRepair,
    onSuccess: (result) => {
      toast.success(`${result.repairedCount} transações reparadas; ${result.skippedCount} ignoradas após revalidação.`)
      previewMutation.mutate()
    },
    onError: (error) => toast.error(getApiErrorMessage(error, "Não foi possível executar a reparação.")),
  })

  function handleOpenChange(value: boolean) {
    setOpen(value)
    if (value) previewMutation.mutate()
    else { setItems([]); setSelectedIds([]) }
  }

  return (
    <Dialog open={open} onOpenChange={handleOpenChange}>
      <DialogTrigger asChild>
        <Button variant="outline"><Wrench className="mr-2 size-4" />Reparar datas Bradesco</Button>
      </DialogTrigger>
      <AppDialogContent size="xl">
        <AppDialogHeader icon={<Wrench className="size-4" />} title="Reparação histórica Bradesco"
          description="A prévia não altera dados. Apenas candidatos XLSX inequívocos e sem histórico tratado podem ser selecionados." />
        <AppDialogBody className="space-y-3">
          {previewMutation.isPending && <p className="text-sm text-muted-foreground">Analisando candidatos...</p>}
          {!previewMutation.isPending && items.length === 0 && <p className="text-sm text-muted-foreground">Nenhum candidato pendente foi encontrado.</p>}
          <div className="max-h-[28rem] space-y-2 overflow-auto">
            {items.map((item) => (
              <label key={item.transactionId} className={`flex gap-3 rounded-lg border p-3 text-xs ${item.safeToRepair ? "" : "cursor-not-allowed bg-muted/40 opacity-70"}`}>
                <input type="checkbox" className="mt-1" disabled={!item.safeToRepair}
                  checked={selectedIds.includes(item.transactionId)}
                  onChange={(event) => setSelectedIds((current) => event.target.checked
                    ? [...current, item.transactionId]
                    : current.filter((id) => id !== item.transactionId))} />
                <div className="min-w-0 flex-1 space-y-1">
                  <div className="flex flex-wrap justify-between gap-2 font-medium">
                    <span>{item.description}</span>
                    <span>Parcela {item.installmentNumber}/{item.installmentCount}</span>
                  </div>
                  <p>{item.currentDate} → {item.proposedDate} · estado {item.status}</p>
                  <p>Classificada: {item.classified ? "sim" : "não"} · alocações: {item.allocationCount} · anexos: {item.attachmentCount} · recibos: {item.receiptCount}</p>
                  {!item.safeToRepair && <p className="text-destructive">Bloqueada: {item.blockers.join(", ")}</p>}
                </div>
              </label>
            ))}
          </div>
        </AppDialogBody>
        <AppDialogFooter>
          <Button variant="outline" onClick={() => handleOpenChange(false)}>Fechar</Button>
          <Button disabled={selectedIds.length === 0 || executeMutation.isPending}
            onClick={() => executeMutation.mutate(selectedIds)}>
            {executeMutation.isPending ? "Revalidando..." : `Reparar ${selectedIds.length} selecionadas`}
          </Button>
        </AppDialogFooter>
      </AppDialogContent>
    </Dialog>
  )
}
