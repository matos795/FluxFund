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
import { OfxImportPreview } from "./ofx-import-preview"
import { FileImportReview } from "@/components/imports/file-import-review"
import { useFileImportReview } from "@/components/imports/use-file-import-review"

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
  const csvReview = useFileImportReview()

  const selectedOption = importOptions.find(
    (option) => option.value === importKind,
  ) ?? importOptions[0]

  const isImporting = previewOfxMutation.isPending || confirmOfxMutation.isPending
    || importCsvFile.isPending || csvReview.isPending
  const hasPreview = Boolean(preview || csvReview.preview)

  const bankAccounts = useMemo(() => {
    return (
      accountsQuery.data?.content.filter(
        (account) => account.type !== "CREDIT_CARD",
      ) ?? []
    )
  }, [accountsQuery.data?.content])

  function handleOpenChange(value: boolean) {
    if (!value && isImporting) return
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
    csvReview.reset()
  }

  function handleImportKindChange(value: string) {
    setImportKind(value as ImportKind)
    setFile(null)
    setPreview(null)
    csvReview.reset()
  }

  function getCsvProfile(kind: ImportKind): ImportProfile {
    if (kind === "MERCADO_PAGO_ACCOUNT_CSV") {
      return "MERCADO_PAGO_ACCOUNT_CSV"
    }

    return "MERCADO_PAGO_ACCOUNT_CSV"
  }

  function handleSubmit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (isImporting) return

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

            resetForm()
            setOpen(false)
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

    const profile = getCsvProfile(importKind)
    if (!csvReview.preview) {
      csvReview.generate({
        path: "/api/v1/financial-transactions/import/csv",
        file,
        params: { accountId, profile },
      })
      return
    }
    if (!csvReview.selection) return

    importCsvFile.mutate(
      {
        accountId,
        profile,
        file,
        selection: csvReview.selection,
      },
      {
        onSuccess: (response) => {
          toast.success(
            `CSV importado: ${response.imported} transações importadas, ${response.ignoredDuplicates} duplicadas ignoradas.`,
          )

          if (response.failed > 0) {
            toast.warning(`${response.failed} linhas falharam na importação.`)
          }

          resetForm()
          setOpen(false)
        },
        onError: (error) => {
          csvReview.reset()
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

      <AppDialogContent size={hasPreview ? "full" : "lg"}>
        <AppDialogHeader
          icon={<Upload className="size-4 text-muted-foreground" />}
          title="Importar extrato"
          description="Escolha o tipo de arquivo, selecione a conta e envie o extrato financeiro."
        />

        <form onSubmit={handleSubmit} className="contents">
          <AppDialogBody className="space-y-5">
            <fieldset disabled={isImporting} className="min-w-0 space-y-5">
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
                  disabled={isImporting}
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
                    csvReview.reset()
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
                    csvReview.reset()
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
                  <OfxImportPreview
                    preview={preview}
                    selectedExternalIds={selectedExternalIds}
                    onSelectedExternalIdsChange={setSelectedExternalIds}
                  />
                )}
              </div>
            )}
            </fieldset>

            {csvReview.preview && (
              <FileImportReview
                preview={csvReview.preview}
                selected={csvReview.selected}
                onChange={csvReview.setSelected}
                disabled={isImporting}
              />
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

            <Button
              type="submit"
              disabled={isImporting || Boolean(preview && selectedExternalIds.length === 0)
                || Boolean(csvReview.preview && !csvReview.selection)}
            >
              {isImporting ? "Processando..." : hasPreview ? "Importar selecionados" : "Gerar prévia"}
            </Button>
          </AppDialogFooter>
        </form>
      </AppDialogContent>
    </Dialog>
  )
}
