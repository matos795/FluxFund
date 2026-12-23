import { useState } from "react"
import { ReceiptText } from "lucide-react"

import { PagePagination } from "@/components/pagination/page-pagination"
import { Badge } from "@/components/ui/badge"
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table"
import { formatCurrency, formatDate } from "@/utils/formatters"

import { receiptStatusLabels, receiptTypeLabels } from "../receipt-labels"
import type { ReceiptStatus, ReceiptType } from "../receipt-types"
import { useReceipts } from "../hooks/use-receipts"
import { ReceiptActions } from "./receipt-actions"

export function ReceiptLibrarySection() {
  const [page, setPage] = useState(0)
  const [status, setStatus] = useState<ReceiptStatus | "">("")
  const [receiptType, setReceiptType] = useState<ReceiptType | "">("")
  const query = useReceipts({ page, size: 10, status: status || undefined, receiptType: receiptType || undefined })

  return (
    <Card className="overflow-hidden">
      <CardHeader>
        <CardTitle className="flex items-center gap-2"><ReceiptText className="size-5" /> Recibos</CardTitle>
        <div className="grid gap-3 pt-2 md:grid-cols-2">
          <Select value={status || "ALL"} onValueChange={(value) => { setStatus(value === "ALL" ? "" : value as ReceiptStatus); setPage(0) }}>
            <SelectTrigger><SelectValue placeholder="Situação" /></SelectTrigger>
            <SelectContent><SelectItem value="ALL">Todas as situações</SelectItem>{(Object.keys(receiptStatusLabels) as ReceiptStatus[]).map((item) => <SelectItem key={item} value={item}>{receiptStatusLabels[item]}</SelectItem>)}</SelectContent>
          </Select>
          <Select value={receiptType || "ALL"} onValueChange={(value) => { setReceiptType(value === "ALL" ? "" : value as ReceiptType); setPage(0) }}>
            <SelectTrigger><SelectValue placeholder="Tipo" /></SelectTrigger>
            <SelectContent><SelectItem value="ALL">Todos os tipos</SelectItem>{(Object.keys(receiptTypeLabels) as ReceiptType[]).map((item) => <SelectItem key={item} value={item}>{receiptTypeLabels[item]}</SelectItem>)}</SelectContent>
          </Select>
        </div>
      </CardHeader>
      <CardContent className="p-0">
        <Table>
          <TableHeader><TableRow><TableHead>Número</TableHead><TableHead>Situação</TableHead><TableHead>Pessoa / empresa</TableHead><TableHead>Pagamento</TableHead><TableHead className="text-right">Valor</TableHead><TableHead className="w-16" /></TableRow></TableHeader>
          <TableBody>
            {query.isLoading ? <TableRow><TableCell colSpan={6} className="h-28 text-center text-muted-foreground">Carregando recibos...</TableCell></TableRow>
              : !query.data?.content.length ? <TableRow><TableCell colSpan={6} className="h-28 text-center text-muted-foreground">Nenhum recibo encontrado.</TableCell></TableRow>
                : query.data.content.map((receipt) => <TableRow key={receipt.id}>
                  <TableCell className="font-medium">{receipt.receiptNumber ?? "Rascunho"}</TableCell>
                  <TableCell><Badge variant={receipt.status === "ISSUED" ? "default" : receipt.status === "CANCELED" ? "destructive" : "secondary"}>{receiptStatusLabels[receipt.status]}</Badge></TableCell>
                  <TableCell><p className="font-medium">{receipt.counterparty.name}</p><p className="text-xs text-muted-foreground">{receiptTypeLabels[receipt.receiptType]}</p></TableCell>
                  <TableCell>{formatDate(receipt.paymentDate)}</TableCell>
                  <TableCell className="text-right font-semibold">{formatCurrency(receipt.amount)}</TableCell>
                  <TableCell><ReceiptActions receipt={receipt} /></TableCell>
                </TableRow>)}
          </TableBody>
        </Table>
        {query.data && <div className="border-t p-4"><PagePagination page={query.data.number} totalPages={query.data.totalPages} totalElements={query.data.totalElements} size={query.data.size} isFirst={query.data.first} isLast={query.data.last} onPageChange={setPage} /></div>}
      </CardContent>
    </Card>
  )
}
