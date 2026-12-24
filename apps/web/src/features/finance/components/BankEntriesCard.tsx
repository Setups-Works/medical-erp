"use client";

import { useState } from "react";
import type { BankDashboardAccount, BankEntry } from "@marunthagam/api-client";
import { Button, Callout, Card, Checkbox, DataTable, DatePicker, Field, Pagination, Segmented, Select, formatDate, formatMoney, isoDateInZone, type TableColumn } from "@marunthagam/ui";
import { bankClearForm } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { BANK_ENTRY_PAGE_SIZE, useBankEntries, useMarkBankEntries } from "../booksQueries";

const ALL = "ALL";

/** Bank entries the bank has not cleared yet, or has: pick some and mark them cleared on a day, or take the mark back. No voucher changes. */
export function BankEntriesCard({ accounts }: { accounts: BankDashboardAccount[] }) {
  const today = isoDateInZone("Asia/Kolkata");
  const [cleared, setCleared] = useState(false);
  const [ledger, setLedger] = useState(ALL);
  const [page, setPage] = useState(0);
  const [picked, setPicked] = useState<string[]>([]);
  const [day, setDay] = useState(today);
  const q = useBankEntries(ledger === ALL ? "" : ledger, cleared, page);
  const mark = useMarkBankEntries();
  const canManage = usePermissions().has("accounting.bankclear.manage");
  const check = bankClearForm(today).safeParse({ clearedOn: day });
  const dayError = check.success ? undefined : check.error.issues[0]?.message;
  const show = (next: () => void) => {
    next();
    setPage(0);
    setPicked([]);
    mark.reset();
  };
  const toggle = (id: string) => setPicked((p) => (p.includes(id) ? p.filter((x) => x !== id) : [...p, id]));
  const save = () => mark.mutate({ entryIds: picked, clearedOn: cleared ? undefined : day }, { onSuccess: () => show(() => undefined) });
  const columns: TableColumn<BankEntry>[] = [
    ...(canManage ? [{ key: "pick", header: "", cell: (r: BankEntry) => <Checkbox aria-label={`Pick ${r.narration ?? r.voucherType} of ${formatDate(r.date ?? "")}`} checked={picked.includes(r.id ?? "")} onChange={() => toggle(r.id ?? "")} /> }] : []),
    { key: "date", header: "Date", cell: (r) => formatDate(r.date ?? "") },
    { key: "what", header: "Particulars", cell: (r) => r.narration ?? r.voucherType },
    { key: "ledger", header: "Bank account", cell: (r) => r.ledgerName },
    { key: "in", header: "Receipt", numeric: true, cell: (r) => (r.receipt ? formatMoney(r.receipt) : "") },
    { key: "out", header: "Payment", numeric: true, cell: (r) => (r.payment ? formatMoney(r.payment) : "") },
    ...(cleared ? [{ key: "on", header: "Cleared on", cell: (r: BankEntry) => (r.clearedOn ? formatDate(r.clearedOn) : "") }] : []),
  ];
  return (
    <Card className="flex flex-col gap-3">
      <div className="flex flex-wrap items-end gap-4">
        <Segmented aria-label="Bank entries" value={cleared ? "YES" : "NO"} onValueChange={(v) => show(() => setCleared(v === "YES"))} options={[{ value: "NO", label: "Not cleared" }, { value: "YES", label: "Cleared" }]} />
        <Field label="Bank account">
          <Select value={ledger} onValueChange={(v) => show(() => setLedger(v))} options={[{ value: ALL, label: "All accounts" }, ...accounts.map((a) => ({ value: a.ledgerId ?? "", label: a.name ?? "" }))]} />
        </Field>
        {canManage && !cleared && (
          <Field label="Cleared on" error={dayError}>
            <DatePicker value={day} onChange={setDay} max={today} />
          </Field>
        )}
        {canManage && (
          <Button type="button" variant={cleared ? "outline" : undefined} disabled={picked.length === 0 || (!cleared && Boolean(dayError))} loading={mark.isPending} onClick={save} data-testid={cleared ? "bank-unmark" : "bank-mark"}>
            {cleared ? "Take the mark back" : `Mark ${picked.length || ""} cleared`.replace("  ", " ")}
          </Button>
        )}
      </div>
      {mark.error && <Callout tone="critical">{problemMessage(mark.error, "Couldn't save the cleared mark.")}</Callout>}
      {q.isError ? (
        <Callout tone="critical">{problemMessage(q.error, "Couldn't load the bank entries.")}</Callout>
      ) : (
        <>
          <DataTable label="Bank entries" rows={q.data?.items ?? []} getKey={(r) => r.id ?? ""} columns={columns} loading={q.isPending} emptyTitle={cleared ? "Nothing is marked as cleared yet." : "Every bank entry is cleared."} data-testid="bank-entries" />
          <Pagination page={page} size={BANK_ENTRY_PAGE_SIZE} totalItems={q.data?.totalItems ?? 0} totalPages={q.data?.totalPages ?? 0} busy={q.isFetching} noun="entries" onPageChange={(p) => { setPage(p); setPicked([]); }} />
        </>
      )}
    </Card>
  );
}
