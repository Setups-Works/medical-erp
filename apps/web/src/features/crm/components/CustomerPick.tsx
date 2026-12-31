"use client";

import { useState } from "react";
import { Button } from "@marunthagam/ui";
import { searchTerm } from "@/features/catalog/utils";
import { useCustomers } from "@/features/party/queries";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { problemMessage } from "@/lib/problem";

export type PickedCustomer = { id: string; name: string };

export function CustomerPick({ picked, onPick }: { picked: PickedCustomer | null; onPick: (customer: PickedCustomer | null) => void }) {
  const [text, setText] = useState("");
  const q = searchTerm(useDebouncedValue(text));
  const hits = useCustomers({ q, active: true }, 0);
  if (picked)
    return (
      <div className="flex flex-wrap items-center gap-2 text-[13.5px]">
        <span className="text-ink-3">Customer</span>
        <span className="font-medium text-ink">{picked.name}</span>
        <Button type="button" variant="ghost" size="sm" onClick={() => { setText(""); onPick(null); }}>
          Change
        </Button>
      </div>
    );
  return (
    <SearchPicker
      label="Customer"
      placeholder="Search by name, code or phone"
      testId="customer-pick"
      text={text}
      onTextChange={setText}
      hits={hits.data?.items?.map((c) => ({ id: c.id ?? "", title: c.name ?? "", code: c.code, detail: c.gstin }))}
      searching={hits.isFetching}
      active={Boolean(q)}
      error={hits.isError ? problemMessage(hits.error, "Couldn't search the customers.") : null}
      emptyText="No active customer matches." emptyAdd="customer"
      onPick={(id) => onPick({ id, name: hits.data?.items?.find((c) => c.id === id)?.name ?? "" })}
    />
  );
}
