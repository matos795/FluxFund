import { useState } from "react"
import { Archive, Download, Trash2 } from "lucide-react"
import { toast } from "sonner"

import { PagePagination } from "@/components/pagination/page-pagination"
import { Button } from "@/components/ui/button"
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card"
import { Input } from "@/components/ui/input"
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table"
import { usePermissions } from "@/features/auth/hooks/use-permissions"
import { getApiErrorMessage } from "@/utils/api-error"
import { downloadFile } from "@/utils/download-file"
import { formatDate } from "@/utils/formatters"

import { downloadClosingDossierArchive } from "../closing-dossier-api"
import { useClosingDossierArchives, useDeleteClosingDossierArchive } from "../hooks/use-closing-dossier-archives"

export function ClosingDossierLibrarySection() {
  const { canFinanceWrite } = usePermissions()
  const [page, setPage] = useState(0)
  const [periodStart, setPeriodStart] = useState("")
  const [periodEnd, setPeriodEnd] = useState("")
  const [downloadingId, setDownloadingId] = useState<string | null>(null)
  const query = useClosingDossierArchives({ page, periodStart, periodEnd })
  const deleteMutation = useDeleteClosingDossierArchive()

  async function download(id: string, filename: string) {
    try {
      setDownloadingId(id)
      downloadFile(await downloadClosingDossierArchive(id), filename)
    } catch (error) {
      toast.error(getApiErrorMessage(error, "Não foi possível baixar o dossiê."))
    } finally {
      setDownloadingId(null)
    }
  }

  function remove(id: string) {
    if (!window.confirm("Excluir este dossiê arquivado? O PDF deixará de estar disponível na Biblioteca.")) return
    deleteMutation.mutate(id, {
      onSuccess: () => toast.success("Dossiê arquivado excluído."),
      onError: (error) => toast.error(getApiErrorMessage(error, "Não foi possível excluir o dossiê.")),
    })
  }

  return (
    <Card className="overflow-hidden">
      <CardHeader>
        <CardTitle className="flex items-center gap-2"><Archive className="size-5" /> Dossiês de fechamento salvos</CardTitle>
        <p className="text-sm text-muted-foreground">Toda nova exportação PDF é arquivada automaticamente com a configuração usada na geração.</p>
        <div className="grid gap-3 pt-2 sm:grid-cols-2">
          <Input type="date" value={periodStart} onChange={(event) => { setPeriodStart(event.target.value); setPage(0) }} aria-label="Início do período" />
          <Input type="date" value={periodEnd} onChange={(event) => { setPeriodEnd(event.target.value); setPage(0) }} aria-label="Fim do período" />
        </div>
      </CardHeader>
      <CardContent className="p-0">
        <Table>
          <TableHeader><TableRow><TableHead>Período</TableHead><TableHead>Arquivo</TableHead><TableHead>Contas</TableHead><TableHead>Gerado em</TableHead><TableHead className="w-24" /></TableRow></TableHeader>
          <TableBody>
            {query.isLoading ? <TableRow><TableCell colSpan={5} className="h-28 text-center text-muted-foreground">Carregando dossiês...</TableCell></TableRow>
              : !query.data?.content.length ? <TableRow><TableCell colSpan={5} className="h-28 text-center text-muted-foreground">Nenhum dossiê salvo encontrado.</TableCell></TableRow>
                : query.data.content.map((archive) => <TableRow key={archive.id}>
                  <TableCell>{formatDate(archive.periodStartDate)} a {formatDate(archive.periodEndDate)}</TableCell>
                  <TableCell className="font-medium">{archive.originalFilename}</TableCell>
                  <TableCell>{archive.accountCount}</TableCell>
                  <TableCell>{new Date(archive.createdAt).toLocaleString("pt-BR")}</TableCell>
                  <TableCell><div className="flex justify-end gap-1">
                    <Button size="icon" variant="ghost" disabled={downloadingId === archive.id} onClick={() => void download(archive.id, archive.originalFilename)}><Download className="size-4" /><span className="sr-only">Baixar</span></Button>
                    {canFinanceWrite && <Button size="icon" variant="ghost" disabled={deleteMutation.isPending} onClick={() => remove(archive.id)}><Trash2 className="size-4 text-destructive" /><span className="sr-only">Excluir</span></Button>}
                  </div></TableCell>
                </TableRow>)}
          </TableBody>
        </Table>
        {query.data && <div className="border-t p-4"><PagePagination page={query.data.number} totalPages={query.data.totalPages} totalElements={query.data.totalElements} size={query.data.size} isFirst={query.data.first} isLast={query.data.last} onPageChange={setPage} /></div>}
      </CardContent>
    </Card>
  )
}
