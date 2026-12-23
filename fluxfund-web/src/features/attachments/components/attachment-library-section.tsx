import { useState } from "react"
import { Download, ExternalLink, Paperclip, Search } from "lucide-react"
import { Link } from "react-router-dom"
import { toast } from "sonner"

import { PagePagination } from "@/components/pagination/page-pagination"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card"
import { Input } from "@/components/ui/input"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table"
import { downloadFile } from "@/utils/download-file"
import { formatDate } from "@/utils/formatters"
import { getApiErrorMessage } from "@/utils/api-error"

import { downloadAttachment } from "../attachment-api"
import { attachmentTypeLabels } from "../attachment-labels"
import type { AttachmentType } from "../attachment-types"
import { useAttachmentLibrary } from "../hooks/use-attachment-library"

export function AttachmentLibrarySection() {
  const [page, setPage] = useState(0)
  const [type, setType] = useState<AttachmentType | "">("")
  const [search, setSearch] = useState("")
  const [downloadingId, setDownloadingId] = useState<string | null>(null)
  const query = useAttachmentLibrary({ page, type: type || undefined, search })

  async function download(id: string, filename: string) {
    try {
      setDownloadingId(id)
      downloadFile(await downloadAttachment(id), filename)
    } catch (error) {
      toast.error(getApiErrorMessage(error, "Não foi possível baixar o anexo."))
    } finally {
      setDownloadingId(null)
    }
  }

  return (
    <Card className="overflow-hidden">
      <CardHeader>
        <CardTitle className="flex items-center gap-2"><Paperclip className="size-5" /> Anexos de transações</CardTitle>
        <div className="grid gap-3 pt-2 md:grid-cols-[1fr_220px]">
          <div className="relative">
            <Search className="absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
            <Input
              value={search}
              onChange={(event) => { setSearch(event.target.value); setPage(0) }}
              className="pl-9"
              placeholder="Buscar arquivo, transação ou conta"
            />
          </div>
          <Select value={type || "ALL"} onValueChange={(value) => { setType(value === "ALL" ? "" : value as AttachmentType); setPage(0) }}>
            <SelectTrigger><SelectValue placeholder="Tipo de documento" /></SelectTrigger>
            <SelectContent>
              <SelectItem value="ALL">Todos os tipos</SelectItem>
              {(Object.keys(attachmentTypeLabels) as AttachmentType[]).map((item) => (
                <SelectItem key={item} value={item}>{attachmentTypeLabels[item]}</SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
      </CardHeader>
      <CardContent className="p-0">
        <Table>
          <TableHeader><TableRow><TableHead>Arquivo</TableHead><TableHead>Transação</TableHead><TableHead>Conta</TableHead><TableHead>Data</TableHead><TableHead className="w-28" /></TableRow></TableHeader>
          <TableBody>
            {query.isLoading ? (
              <TableRow><TableCell colSpan={5} className="h-28 text-center text-muted-foreground">Carregando anexos...</TableCell></TableRow>
            ) : !query.data?.content.length ? (
              <TableRow><TableCell colSpan={5} className="h-28 text-center text-muted-foreground">Nenhum anexo encontrado.</TableCell></TableRow>
            ) : query.data.content.map((item) => (
              <TableRow key={item.id}>
                <TableCell><p className="font-medium">{item.originalFilename}</p><Badge variant="secondary" className="mt-1">{attachmentTypeLabels[item.type]}</Badge></TableCell>
                <TableCell className="max-w-64 truncate">{item.transactionDescription}</TableCell>
                <TableCell>{item.accountName}</TableCell>
                <TableCell>{item.transactionDate ? formatDate(item.transactionDate) : "—"}</TableCell>
                <TableCell><div className="flex justify-end gap-1">
                  <Button asChild size="icon" variant="ghost"><Link to={`/transactions?transactionId=${item.transactionId}&action=view`}><ExternalLink className="size-4" /><span className="sr-only">Abrir transação</span></Link></Button>
                  <Button size="icon" variant="ghost" disabled={downloadingId === item.id} onClick={() => void download(item.id, item.originalFilename)}><Download className="size-4" /><span className="sr-only">Baixar</span></Button>
                </div></TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
        {query.data && <div className="border-t p-4"><PagePagination page={query.data.number} totalPages={query.data.totalPages} totalElements={query.data.totalElements} size={query.data.size} isFirst={query.data.first} isLast={query.data.last} onPageChange={setPage} /></div>}
      </CardContent>
    </Card>
  )
}
