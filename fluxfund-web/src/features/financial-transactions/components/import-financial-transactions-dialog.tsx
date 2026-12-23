import { useMemo, useState } from "react"
import { FileSpreadsheet, Upload } from "lucide-react"
import { toast } from "sonner"
import { useMutation } from "@tanstack/react-query"

import {
  AppDialogBody,
  AppDialogContent,
  AppDialogFooter,
  AppDialogHeader,
} from "@/components/layout/app-dialog"
import { EntityCombobox } from "@/components/form/entity-combobox"
import { Button } from "@/components/ui/button"
import { Dialog, DialogTrigger } from "@/components/ui/dialog"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { RadioGroup, RadioGroupItem } from "@/components/ui/radio-group"
import { cn } from "@/lib/utils"
import { getApiErrorMessage } from "@/utils/api-error"
import type { ImportProfile } from "@/utils/imports/import-profile"
import { useAccounts } from "@/features/accounts/hooks/use-accounts"
import { useImportCsvFile } from "../hooks/use-import-csv-file"
import { confirmOfxImport, previewOfxFile } from "../financial-transaction-api"
import type { OfxImportPreviewResponse } from "../financial-transaction-types"

type ImportKind = "OFX_BANK_STATEMENT" | "MERCADO_PAGO_ACCOUNT_CSV"

type ImportOption = {
  value: ImportKind
  title: string
  description: string
  accept: string
  fileLabel: string
}

const importOptions: ImportOption[] = [
  {
    value: "OFX_BANK_STATEMENT",
    title: "OFX bancário",
    description:
      "Use para extratos bancários em OFX exportados por bancos tradicionais.",
    accept: ".ofx",
    fileLabel: "Arquivo OFX",
  },
  {
    value: "MERCADO_PAGO_ACCOUNT_CSV",
    title: "CSV Mercado Pago",
    description:
      "Use para extratos CSV da conta Mercado Pago. As linhas entram como transações baixadas.",
    accept: ".csv",
    fileLabel: "Arquivo CSV",
  },
]

export function ImportFinancialTransactionsDialog() {
  const [open, setOpen] = useState(false)
  const [importKind, setImportKind] =
    useState<ImportKind>("OFX_BANK_STATEMENT")
  const [accountId, setAccountId] = useState("")
  const [file, setFile] = useState<File | null>(null)
  const [periodStart, setPeriodStart] = useState("")
  const [periodEnd, setPeriodEnd] = useState("")
  const [preview, setPreview] = useState<OfxImportPreviewResponse | null>(null)
  const [selectedExternalIds, setSelectedExternalIds] = useState<string[]>([])

  const accountsQuery = useAccounts({ page: 0, size: 200 })
  const previewOfxMutation = useMutation({ mutationFn: previewOfxFile })
  const confirmOfxMutation = useMutation({ mutationFn: confirmOfxImport })
  const importCsvFile = useImportCsvFile()

  const selectedOption = importOptions.find(
    (option) => option.value === importKind,
  ) ?? importOptions[0]

  const isImporting = previewOfxMutation.isPending || confirmOfxMutation.isPending || importCsvFile.isPending

  const bankAccounts = useMemo(() => {
    return (
      accountsQuery.data?.content.filter(
        (account) => account.type !== "CREDIT_CARD",
      ) ?? []
    )
  }, [accountsQuery.data?.content])

  function handleOpenChange(value: boolean) {
    if (!value) {
      resetForm()
    }

    setOpen(value)
  }

  function resetForm() {
    setImportKind("OFX_BANK_STATEMENT")
    setAccountId("")
    setFile(null)
    setPeriodStart("")
    setPeriodEnd("")
    setPreview(null)
    setSelectedExternalIds([])
  }

  function handleImportKindChange(value: string) {
    setImportKind(value as ImportKind)
    setFile(null)
    setPreview(null)
  }

  function getCsvProfile(kind: ImportKind): ImportProfile {
    if (kind === "MERCADO_PAGO_ACCOUNT_CSV") {
      return "MERCADO_PAGO_ACCOUNT_CSV"
    }

    return "MERCADO_PAGO_ACCOUNT_CSV"
  }

  function handleSubmit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault()

    if (!accountId) {
      toast.error("Selecione a conta do extrato.")
      return
    }

    if (!file) {
      toast.error("Selecione o arquivo para importação.")
      return
    }

    if (importKind === "OFX_BANK_STATEMENT") {
      if (!preview) {
        previewOfxMutation.mutate(
          { accountId, file, periodStart: periodStart || undefined, periodEnd: periodEnd || undefined },
          {
            onSuccess: (result) => {
              setPreview(result)
              setPeriodStart(result.selectedPeriodStart)
              setPeriodEnd(result.selectedPeriodEnd)
              setSelectedExternalIds(result.items.filter((item) => item.selectedByDefault).map((item) => item.externalId))
            },
            onError: (error) => toast.error(getApiErrorMessage(error, "Não foi possível gerar a prévia do OFX.")),
          },
        )
        return
      }

      const selectedItems = preview.items.filter((item) => selectedExternalIds.includes(item.externalId))
      confirmOfxMutation.mutate(
        { accountId, file, request: {
          periodStart,
          periodEnd,
          selectedExternalIds,
          confirmedPossibleDuplicateExternalIds: selectedItems.filter((item) => item.status === "POSSIBLE_DUPLICATE").map((item) => item.externalId),
          confirmedExternalIdCollisionExternalIds: selectedItems.filter((item) => item.status === "EXTERNAL_ID_COLLISION").map((item) => item.externalId),
          confirmedOutsidePeriodExternalIds: selectedItems.filter((item) => item.outsideSelectedPeriod).map((item) => item.externalId),
        } },
        {
          onSuccess: (response) => {
            toast.success(
              `OFX importado: ${response.imported} importadas, ${response.ignoredDuplicates} duplicadas ignoradas.`,
            )

            if (response.failed > 0) {
              toast.warning(
                `${response.failed} transações falharam na importação.`,
              )
            }

            handleOpenChange(false)
          },
          onError: (error) => {
            toast.error(
              getApiErrorMessage(error, "Não foi possível confirmar a importação OFX."),
            )
          },
        },
      )

      return
    }

    importCsvFile.mutate(
      {
        accountId,
        profile: getCsvProfile(importKind),
        file,
      },
      {
        onSuccess: (response) => {
          toast.success(
            `CSV importado: ${response.imported} transações importadas, ${response.ignoredDuplicates} duplicadas ignoradas.`,
          )

          if (response.failed > 0) {
            toast.warning(`${response.failed} linhas falharam na importação.`)
          }

          handleOpenChange(false)
        },
        onError: (error) => {
          toast.error(
            getApiErrorMessage(error, "Não foi possível importar o CSV."),
          )
        },
      },
    )
  }

  return (
    <Dialog open={open} onOpenChange={handleOpenChange}>
      <DialogTrigger asChild>
        <Button variant="outline">
          <Upload className="mr-2 size-4" />
          Importar extrato
        </Button>
      </DialogTrigger>

      <AppDialogContent size="lg">
        <AppDialogHeader
          icon={<Upload className="size-4 text-muted-foreground" />}
          title="Importar extrato"
          description="Escolha o tipo de arquivo, selecione a conta e envie o extrato financeiro."
        />

        <form onSubmit={handleSubmit} className="contents">
          <AppDialogBody className="space-y-5">
            <div className="space-y-3">
              <Label>Tipo de importação</Label>

              <RadioGroup
                value={importKind}
                onValueChange={handleImportKindChange}
                className="grid gap-3 md:grid-cols-2"
              >
                {importOptions.map((option) => {
                  const selected = importKind === option.value
                  const optionId = `import-kind-${option.value}`

                  return (
                    <Label
                      key={option.value}
                      htmlFor={optionId}
                      className={cn(
                        "flex cursor-pointer items-start gap-3 rounded-xl border bg-background p-4 text-sm transition-colors hover:bg-muted/50",
                        selected && "border-primary bg-primary/5",
                      )}
                    >
                      <RadioGroupItem
                        id={optionId}
                        value={option.value}
                        className="mt-0.5"
                      />

                      <div className="space-y-1">
                        <div className="flex items-center gap-2">
                          <FileSpreadsheet className="size-4 text-muted-foreground" />
                          <p className="font-medium leading-none">
                            {option.title}
                          </p>
                        </div>

                        <p className="text-xs leading-relaxed text-muted-foreground">
                          {option.description}
                        </p>
                      </div>
                    </Label>
                  )
                })}
              </RadioGroup>
            </div>

            <div className="grid gap-4 md:grid-cols-2">
              <div className="space-y-2">
                <Label>Conta do extrato</Label>

                <EntityCombobox
                  value={accountId}
                  options={bankAccounts.map((account) => ({
                    value: account.id,
                    label: account.bankName
                      ? `${account.name} · ${account.bankName}`
                      : account.name,
                  }))}
                  placeholder="Selecione a conta"
                  searchPlaceholder="Buscar conta..."
                  emptyMessage="Nenhuma conta bancária encontrada."
                  onChange={(value) => {
                    setAccountId(value)
                    setPreview(null)
                  }}
                />

                <p className="text-xs text-muted-foreground">
                  Selecione a conta real de onde o extrato foi exportado.
                </p>
              </div>

              <div className="space-y-2">
                <Label htmlFor="statementFile">{selectedOption.fileLabel}</Label>

                <Input
                  key={importKind}
                  id="statementFile"
                  type="file"
                  accept={selectedOption.accept}
                  onChange={(event) => {
                    setFile(event.target.files?.[0] ?? null)
                    setPreview(null)
                  }}
                />

                {file ? (
                  <p className="text-xs text-muted-foreground">
                    Arquivo selecionado: {file.name}
                  </p>
                ) : (
                  <p className="text-xs text-muted-foreground">
                    Formatos aceitos: {selectedOption.accept}
                  </p>
                )}
              </div>
            </div>

            {importKind === "OFX_BANK_STATEMENT" && (
              <div className="space-y-4">
                <div className="grid gap-4 md:grid-cols-2">
                  <div className="space-y-2">
                    <Label htmlFor="ofxPeriodStart">Início do período pretendido</Label>
                    <Input id="ofxPeriodStart" type="date" value={periodStart}
                      onChange={(event) => { setPeriodStart(event.target.value); setPreview(null) }} />
                  </div>
                  <div className="space-y-2">
                    <Label htmlFor="ofxPeriodEnd">Fim do período pretendido</Label>
                    <Input id="ofxPeriodEnd" type="date" value={periodEnd}
                      onChange={(event) => { setPeriodEnd(event.target.value); setPreview(null) }} />
                  </div>
                </div>

                {preview && (
                  <div className="space-y-3 rounded-xl border p-3">
                    <div>
                      <p className="text-sm font-medium">Prévia da importação</p>
                      <p className="text-xs text-muted-foreground">
                        Marque apenas os lançamentos que deseja persistir. Possíveis duplicatas, colisões de identificador e itens fora do período começam desmarcados.
                      </p>
                    </div>
                    <div className="max-h-72 space-y-2 overflow-auto">
                      {preview.items.map((item, index) => {
                        const checked = selectedExternalIds.includes(item.externalId)
                        return (
                          <label key={`${item.externalId}-${item.date}-${index}`} className={cn(
                            "flex cursor-pointer gap-3 rounded-lg border p-3 text-xs",
                            item.status === "POSSIBLE_DUPLICATE" && "border-amber-500/60 bg-amber-500/5",
                            item.status === "EXTERNAL_ID_COLLISION" && "border-orange-500/60 bg-orange-500/5",
                            item.outsideSelectedPeriod && "border-destructive/50 bg-destructive/5",
                            item.status === "EXACT_DUPLICATE" && "cursor-not-allowed opacity-60",
                          )}>
                            <input type="checkbox" className="mt-1" checked={checked}
                              disabled={item.status === "EXACT_DUPLICATE"}
                              onChange={(event) => setSelectedExternalIds((current) =>
                                event.target.checked
                                  ? [...current, item.externalId]
                                  : current.filter((id) => id !== item.externalId))} />
                            <div className="min-w-0 flex-1">
                              <div className="flex flex-wrap justify-between gap-2 font-medium">
                                <span>{item.date} · {item.signedAmount.toLocaleString("pt-BR", { style: "currency", currency: "BRL" })}</span>
                                <span>{item.status === "NEW" ? "Pronto para importar" : item.status === "EXACT_DUPLICATE" ? "Duplicata exata" : item.status === "EXTERNAL_ID_COLLISION" ? "Colisão de identificador bancário" : "Possível duplicata"}</span>
                              </div>
                              <p className="truncate">{item.description}</p>
                              <p className="text-muted-foreground">FITID: {item.externalId} · Documento: {item.documentNumber || "-"}</p>
                              {item.outsideSelectedPeriod && <p className="text-destructive">Fora do período selecionado.</p>}
                              {item.existingTransaction && (
                                <div className="mt-2 grid gap-1 rounded-md bg-background/70 p-2 text-amber-700 dark:text-amber-300">
                                  <p>Existente: {item.existingTransaction.date} · {item.existingTransaction.signedAmount.toLocaleString("pt-BR", { style: "currency", currency: "BRL" })} · {item.existingTransaction.description}</p>
                                  <p>FITID existente: {item.existingTransaction.externalId ?? "-"} · Documento: {item.existingTransaction.documentNumber || "-"}</p>
                                  <p>Novo: {item.date} · {item.signedAmount.toLocaleString("pt-BR", { style: "currency", currency: "BRL" })} · {item.description}</p>
                                </div>
                              )}
                            </div>
                          </label>
                        )
                      })}
                    </div>
                  </div>
                )}
              </div>
            )}

            <div className="rounded-xl border bg-muted/30 p-3 text-xs text-muted-foreground">
              As transações importadas entram no sistema como lançamentos
              pendentes de classificação, quando aplicável. Depois você pode
              revisar categoria, fundos, anexos e documentação.
            </div>
          </AppDialogBody>

          <AppDialogFooter>
            <Button
              type="button"
              variant="outline"
              disabled={isImporting}
              onClick={() => handleOpenChange(false)}
            >
              Cancelar
            </Button>

            <Button type="submit" disabled={isImporting}>
              {isImporting ? "Processando..." : importKind === "OFX_BANK_STATEMENT" && !preview ? "Gerar prévia" : "Importar selecionados"}
            </Button>
          </AppDialogFooter>
        </form>
      </AppDialogContent>
    </Dialog>
  )
}
