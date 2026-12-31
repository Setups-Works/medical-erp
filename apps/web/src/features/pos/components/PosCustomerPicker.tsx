"use client";

import { useState } from "react";
import { Button, Callout } from "@marunthagam/ui";
import { searchTerm } from "@/features/catalog/utils";
import { useCustomers } from "@/features/party/queries";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { problemMessage } from "@/lib/problem";
import { useSaleCheck } from "../queries";

/**
 * The customer of the bill (optional; none is a walk-in). Choosing one runs the sale check (PTY-15): a GSTIN the GST portal
 * last showed as cancelled or suspended gives a warning above the bill. It only warns; the sale is never blocked.
 */
export function PosCustomerPicker({ initial = null, onPick }: { initial?: { id: string; name: string } | null; onPick: (customer: { id: string; name: string } | null) => void }) {
  const [text, setText] = useState("");
  const [picked, setPicked] = useState<{ id: string; name: string } | null>(initial);
  const q = searchTerm(useDebouncedValue(text));
  const hits = useCustomers({ q, active: true }, 0);
  const check = useSaleCheck(picked?.id ?? "");
  const choose = (customer: { id: string; name: string } | null) => {
    setPicked(customer);
    onPick(customer);
  };

  return (
    <section className="flex flex-col gap-2" data-testid="pos-customer">
      {picked ? (
        <div className="flex flex-wrap items-center gap-2">
          <span className="text-[12.5px] text-ink-3">Customer</span>
          <span className="text-[13.5px] font-medium text-ink" data-testid="pos-customer-name">{picked.name}</span>
          <Button type="button" variant="ghost" size="sm" onClick={() => { choose(null); setText(""); }} data-testid="pos-customer-clear">Walk-in instead</Button>
        </div>
      ) : (
        <SearchPicker
          label="Customer (leave empty for a walk-in)"
          placeholder="Search by name, code, GSTIN or phone"
          testId="pos-customer-picker"
          text={text}
          onTextChange={setText}
          hits={hits.data?.items?.map((c) => ({ id: c.id ?? "", title: c.name ?? "", code: c.code, detail: c.gstin }))}
          searching={hits.isFetching}
          active={Boolean(q)}
          error={hits.isError ? problemMessage(hits.error, "Couldn't search the customers.") : null}
          emptyText="No active customer matches." emptyAdd="customer"
          onPick={(id) => choose({ id, name: hits.data?.items?.find((c) => c.id === id)?.name ?? "" })}
        />
      )}
      {check.isError && <Callout tone="warning">{problemMessage(check.error, "Couldn't check this customer's GST status.")}</Callout>}
      {check.data?.warning && <Callout tone="warning"><span data-testid="pos-customer-warning">{check.data.warning}</span></Callout>}
    </section>
  );
}
