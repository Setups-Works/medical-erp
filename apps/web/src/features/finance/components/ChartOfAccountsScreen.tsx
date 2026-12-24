"use client";

import Link from "next/link";
import { useState } from "react";
import { Badge, Button, Callout, Card, DataTable, Field, Input, PageHeader, Select, type TableColumn } from "@marunthagam/ui";
import type { LedgerView } from "@marunthagam/api-client";
import { ChartSection } from "@/features/onboarding/components/ChartSection";
import { OpeningCheckCard } from "@/features/onboarding/components/OpeningCheckCard";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useAddLedger, useLedgers } from "../booksQueries";
import { BooksGate, showBalance } from "./BooksGate";

const ANY = "any";

/** /finance/accounts (ACC-03): the ledgers with their balances today, system ledgers marked, and a ledger of your own can be added. */
export function ChartOfAccountsScreen() {
  const permissions = usePermissions();
  const [kind, setKind] = useState(ANY);
  const [text, setText] = useState("");
  const q = useDebouncedValue(text.trim().length >= 2 ? text.trim() : "");
  const list = useLedgers(kind === ANY ? "" : kind, q, "");
  const add = useAddLedger();
  const [open, setOpen] = useState(false);
  const [name, setName] = useState("");
  const [code, setCode] = useState("");
  const [newKind, setNewKind] = useState("EXPENSE");
  const kinds = list.data?.kinds ?? [];

  const columns: TableColumn<LedgerView>[] = [
    { key: "code", header: "Code", cell: (r) => r.code },
    { key: "name", header: "Ledger", cell: (r) => (<Link href={`/finance/ledger/?id=${r.id}`} className="underline underline-offset-2">{r.name}</Link>) },
    { key: "kind", header: "Kind", cell: (r) => r.kind },
    { key: "tag", header: "", cell: (r) => (r.system ? <Badge tint="slate">System</Badge> : r.supplier ? <Badge tint="blue">Party</Badge> : null) },
    { key: "balance", header: "Balance", numeric: true, cell: (r) => showBalance(r.balance) },
  ];

  const save = async () => {
    try {
      await add.mutateAsync({ code: code.trim() || undefined, name, kind: newKind });
      setName("");
      setCode("");
      setOpen(false);
    } catch {
      /* shown from add.error */
    }
  };

  return (
    <div className="flex flex-col gap-4" data-testid="chart-of-accounts">
      <PageHeader eyebrow="Finance" title="Chart of accounts" description="Ledgers by group, their opening and current balances. System ledgers can't be removed; every supplier and customer has a ledger of their own." className="mb-0"
        actions={permissions.has("accounting.ledger.manage") && !open ? <Button onClick={() => setOpen(true)} data-testid="ledger-add">Add a ledger</Button> : undefined} />
      <BooksGate>
        <ChartSection title="Groups and ledgers" />
        <OpeningCheckCard />
        {open && (
          <Card className="flex flex-col gap-3" data-testid="ledger-form">
            {add.isError && <Callout tone="critical"><span data-testid="ledger-error">{problemMessage(add.error, "Couldn't save the ledger.")}</span></Callout>}
            <div className="grid gap-3 sm:grid-cols-3">
              <Field label="Name"><Input maxLength={120} value={name} onChange={(e) => setName(e.target.value)} data-testid="ledger-name" /></Field>
              <Field label="Code" optional hint="Left blank, one is made for you."><Input maxLength={20} value={code} onChange={(e) => setCode(e.target.value)} /></Field>
              <Field label="Kind"><Select value={newKind} onValueChange={setNewKind} options={kinds.map((k) => ({ value: k, label: k }))} /></Field>
            </div>
            <div className="flex gap-2">
              <Button loading={add.isPending} disabled={name.trim() === ""} onClick={() => void save()} data-testid="ledger-save">Save ledger</Button>
              <Button variant="outline" onClick={() => setOpen(false)}>Cancel</Button>
            </div>
          </Card>
        )}
        <Card className="flex flex-wrap items-end gap-4">
          <Field label="Search"><Input value={text} onChange={(e) => setText(e.target.value)} placeholder="Name or code" data-testid="ledger-search" /></Field>
          <Field label="Kind"><Select value={kind} onValueChange={setKind} options={[{ value: ANY, label: "All kinds" }, ...kinds.map((k) => ({ value: k, label: k }))]} /></Field>
        </Card>
        {list.isError && <Callout tone="critical">{problemMessage(list.error, "Couldn't load the ledgers.")}</Callout>}
        <DataTable label="Ledgers" rows={list.data?.items ?? []} getKey={(r) => r.id ?? ""} columns={columns} loading={list.isPending} emptyTitle="No ledger yet. They appear when the first bill is posted." data-testid="ledger-table" />
      </BooksGate>
    </div>
  );
}
