"use client";

import Link from "next/link";
import { Button, Callout, Sheet, Skeleton, Table, TBody, Td, Th, THead, Tr, formatDate, formatMoney } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { ledgerHref, sourceHref, sourceLabel } from "../documentLinks";
import { useVoucher } from "../booksQueries";

/**
 * One voucher of the books with every line (ACX-13): the last step but one of "balance -> ledger -> entry -> voucher -> document". Each line opens its ledger;
 * the source document opens where the app can show it. Read-only; needs accounting.books.view.
 */
export function VoucherSheet({ id, onClose }: { id: string | null; onClose: () => void }) {
  const q = useVoucher(id);
  const v = q.data;
  const doc = sourceHref(v?.sourceType, v?.sourceId);
  return (
    <Sheet open={id !== null} onOpenChange={(open) => !open && onClose()} title={v ? `${(v.voucherType ?? "").replaceAll("_", " ")} voucher` : "Voucher"} description={v?.narration ?? undefined}>
      {q.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void q.refetch()}>Try again</Button>}>{problemMessage(q.error, "Couldn't open this voucher.")}</Callout>
      ) : !v ? (
        <Skeleton className="h-40" />
      ) : (
        <div className="flex flex-col gap-4" data-testid="voucher-sheet">
          <dl className="grid grid-cols-[auto_1fr] gap-x-6 gap-y-1.5 text-[13.5px]">
            <dt className="text-ink-3">Date</dt><dd>{formatDate(v.date ?? "")}</dd>
            <dt className="text-ink-3">Amount</dt><dd className="tabular-nums">{formatMoney(v.total)}</dd>
            <dt className="text-ink-3">Made by</dt>
            <dd data-testid="voucher-source">{doc ? <Link href={doc} className="underline underline-offset-4" data-testid="voucher-document">{sourceLabel(v.sourceType)}</Link> : sourceLabel(v.sourceType)}</dd>
          </dl>
          <Table aria-label="Voucher lines" data-testid="voucher-lines">
            <THead><tr><Th>Ledger</Th><Th numeric>Debit</Th><Th numeric>Credit</Th></tr></THead>
            <TBody>
              {(v.lines ?? []).map((l) => (
                <Tr key={l.lineNo}>
                  <Td><Link href={ledgerHref(l.ledgerId ?? "")} className="underline underline-offset-4" onClick={onClose}>{l.ledgerName}</Link></Td>
                  <Td numeric>{l.debit ? formatMoney(l.debit) : ""}</Td>
                  <Td numeric>{l.credit ? formatMoney(l.credit) : ""}</Td>
                </Tr>
              ))}
            </TBody>
          </Table>
        </div>
      )}
    </Sheet>
  );
}
