"use client";

import { useState } from "react";
import { toast } from "sonner";
import { Button, Callout, Field, Input, Select } from "@marunthagam/ui";
import { stockRequestForm } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { ItemPicker } from "@/features/catalog/components/ItemPicker";
import { searchTerm } from "@/features/catalog/utils";
import { useCustomers } from "@/features/party/queries";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { problemMessage } from "@/lib/problem";
import { useRecordStockRequest, useStockRequestOptions } from "../queries";

/** Records a customer's request for an out-of-stock medicine (CRM-11). The id is made once per form; the server refuses a medicine that is in stock and a repeat for the same customer. */
export function NewStockRequestSheet({ open, onClose }: { open: boolean; onClose: () => void }) {
  return (
    <FormSheet open={open} title="Record a request" onClose={onClose}>
      {open && <RequestForm onDone={onClose} />}
    </FormSheet>
  );
}

function RequestForm({ onDone }: { onDone: () => void }) {
  const options = useStockRequestOptions();
  const record = useRecordStockRequest();
  const branches = options.data?.branches ?? [];
  const [branchId, setBranch] = useState("");
  const [customer, setCustomer] = useState<{ id: string; name: string } | null>(null);
  const [text, setText] = useState("");
  const [item, setItem] = useState<{ id: string; name: string } | null>(null);
  const [qty, setQty] = useState("1");
  const [note, setNote] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [id] = useState(() => crypto.randomUUID());
  const q = searchTerm(useDebouncedValue(text));
  const hits = useCustomers({ q, active: true }, 0);
  const branch = branchId || (branches.length === 1 ? branches[0]?.id ?? "" : "");
  const submit = () => {
    const found: Record<string, string> = {};
    const check = stockRequestForm.safeParse({ branchId: branch, customerId: customer?.id ?? "", itemId: item?.id ?? "", qty, note });
    if (!check.success) check.error.issues.forEach((i) => { found[String(i.path[0])] = i.message; });
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setError(null);
    record.mutate({ id, branchId: branch, customerId: customer?.id ?? "", itemId: item?.id ?? "", qty: qty.trim(), note: note.trim() || undefined }, { onSuccess: () => { toast.success("Request recorded. It is in the short book."); onDone(); }, onError: (e) => setError(problemMessage(e, "Couldn’t record the request.")) });
  };
  return (
    <div className="flex flex-col gap-4" data-testid="sr-form">
      {error && <Callout tone="critical" data-testid="sr-error">{error}</Callout>}
      {branches.length > 1 && <Field label="Branch" error={errors.branchId} required><Select value={branchId} onValueChange={setBranch} options={branches.map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))} placeholder="Choose" data-testid="sr-branch" /></Field>}
      <Field label="Customer" error={errors.customerId} required>
        {customer ? (
          <div className="flex items-center gap-2"><span className="text-[13.5px] font-medium text-ink" data-testid="sr-customer-name">{customer.name}</span><Button type="button" variant="ghost" size="sm" onClick={() => { setCustomer(null); setText(""); }}>Change</Button></div>
        ) : (
          <SearchPicker label="Customer" placeholder="Search by name, code or phone" testId="sr-customer-picker" text={text} onTextChange={setText}
            hits={hits.data?.items?.map((c) => ({ id: c.id ?? "", title: c.name ?? "", code: c.code, detail: c.gstin }))} searching={hits.isFetching} active={Boolean(q)}
            error={hits.isError ? problemMessage(hits.error, "Couldn't search the customers.") : null} emptyText="No active customer matches." emptyAdd="customer" onPick={(pid) => setCustomer({ id: pid, name: hits.data?.items?.find((c) => c.id === pid)?.name ?? "" })} />
        )}
      </Field>
      <Field label="Medicine" error={errors.itemId} required hint={item?.name}><ItemPicker value={null} onChange={(p) => setItem(p)} testId="sr-item" /></Field>
      <Field label="Quantity wanted" error={errors.qty} required><Input inputMode="decimal" value={qty} onChange={(e) => setQty(e.target.value)} data-testid="sr-qty" /></Field>
      <Field label="Note" optional error={errors.note}><Input value={note} onChange={(e) => setNote(e.target.value)} maxLength={200} /></Field>
      <div className="flex justify-end"><Button onClick={submit} loading={record.isPending} data-testid="sr-save">Record request</Button></div>
    </div>
  );
}
