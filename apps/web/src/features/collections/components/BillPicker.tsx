"use client";

import { useState } from "react";
import { Button, Callout, Checkbox, Skeleton, Table, TBody, Td, Th, THead, Tr, formatDate, formatMoney } from "@marunthagam/ui";
import { searchTerm } from "@/features/catalog/utils";
import { useCustomers } from "@/features/party/queries";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { problemMessage } from "@/lib/problem";
import { useOpenInvoicesForCollection } from "../queries";

export type PickedBill = { invoiceId: string; customerId: string; customerName: string; docNo: string; open: string };

/**
 * Finds a customer and lists their open bills to tick. A bill already on another open sheet shows that sheet's number and
 * can't be ticked; a bill already chosen here (or already on this sheet) is left out. The server re-checks everything.
 */
export function BillPicker({ picked, onToggle, exclude, max }: { picked: PickedBill[]; onToggle: (bill: PickedBill) => void; exclude: Set<string>; max: number }) {
  const [text, setText] = useState("");
  const [customer, setCustomer] = useState<{ id: string; name: string } | null>(null);
  const q = searchTerm(useDebouncedValue(text));
  const hits = useCustomers({ q, active: true }, 0);
  const open = useOpenInvoicesForCollection(customer?.id ?? "");
  const chosen = new Set(picked.map((p) => p.invoiceId));
  const full = picked.length >= max;

  return (
    <div className="flex flex-col gap-3" data-testid="col-bill-picker">
      {customer ? (
        <div className="flex flex-wrap items-center gap-2">
          <span className="text-[12.5px] text-ink-3">Customer</span>
          <span className="text-[13.5px] font-medium text-ink" data-testid="col-customer-name">{customer.name}</span>
          <Button type="button" variant="ghost" size="sm" onClick={() => { setCustomer(null); setText(""); }} data-testid="col-customer-clear">Another customer</Button>
        </div>
      ) : (
        <SearchPicker
          label="Find a customer"
          placeholder="Search by name, code, GSTIN or phone"
          testId="col-customer-picker"
          text={text}
          onTextChange={setText}
          hits={hits.data?.items?.map((c) => ({ id: c.id ?? "", title: c.name ?? "", code: c.code, detail: c.gstin }))}
          searching={hits.isFetching}
          active={Boolean(q)}
          error={hits.isError ? problemMessage(hits.error, "Couldn't search the customers.") : null}
          emptyText="No active customer matches." emptyAdd="customer"
          onPick={(id) => setCustomer({ id, name: hits.data?.items?.find((c) => c.id === id)?.name ?? "" })}
        />
      )}
      {customer && open.isPending && <Skeleton className="h-20" />}
      {customer && open.isError && <Callout tone="critical">{problemMessage(open.error, "Couldn't load this customer's open bills.")}</Callout>}
      {customer && open.data && (
        (open.data.items ?? []).filter((i) => !exclude.has(i.invoiceId ?? "")).length === 0 ? (
          <p className="text-[13px] text-ink-3" data-testid="col-no-bills">This customer has no open bills to tag.</p>
        ) : (
          <Table aria-label="Open bills" data-testid="col-open-bills">
            <THead>
              <tr>
                <Th>Tag</Th>
                <Th>Bill</Th>
                <Th>Date</Th>
                <Th>Due</Th>
                <Th numeric>Open</Th>
                <Th>On sheet</Th>
              </tr>
            </THead>
            <TBody>
              {(open.data.items ?? []).filter((i) => !exclude.has(i.invoiceId ?? "")).map((i) => {
                const id = i.invoiceId ?? "";
                const on = chosen.has(id);
                const blocked = Boolean(i.onSheet);
                return (
                  <Tr key={id} data-testid="col-open-bill">
                    <Td>
                      <Checkbox
                        aria-label={`Tag bill ${i.docNo}`}
                        checked={on}
                        disabled={blocked || (!on && full)}
                        onChange={() => onToggle({ invoiceId: id, customerId: customer.id, customerName: customer.name, docNo: i.docNo ?? "", open: i.open ?? "0" })}
                      />
                    </Td>
                    <Td className="font-mono text-[12.5px]">{i.docNo}</Td>
                    <Td>{formatDate(i.docDate)}</Td>
                    <Td>{i.dueDate ? formatDate(i.dueDate) : "—"}</Td>
                    <Td numeric>{formatMoney(i.open)}</Td>
                    <Td>{i.onSheet ? <span className="text-ink-3">{i.onSheet}</span> : "—"}</Td>
                  </Tr>
                );
              })}
            </TBody>
          </Table>
        )
      )}
      {full && <p className="text-[12.5px] text-ink-3">A sheet holds at most {max} bills.</p>}
    </div>
  );
}
