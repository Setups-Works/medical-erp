"use client";

import { useState } from "react";
import { Button, Field } from "@marunthagam/ui";
import { useCustomerPick } from "@/features/party/queries";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { problemMessage } from "@/lib/problem";
import type { Picked } from "./ItemPicker";

/** Search-and-pick one active retailer; empty means "every customer" (a general scheme). */
export function RetailerPicker({ value, onChange, error, locked }: { value: Picked; onChange: (v: Picked) => void; error?: string; locked?: boolean }) {
  const [text, setText] = useState("");
  const list = useCustomerPick(text, { type: "RETAILER", active: true });
  if (!value) {
    return (
      <SearchPicker
        label="For retailer (optional)"
        hint="Leave empty for every customer. A retailer's own scheme replaces the general one."
        placeholder="All customers (search a retailer)"
        testId="trade-party"
        text={text}
        onTextChange={setText}
        hits={list.data?.items?.map((c) => ({ id: c.id ?? "", title: c.name ?? "", code: c.code }))}
        searching={list.isFetching}
        browse={list.browse}
        error={list.isError ? problemMessage(list.error, "Couldn't load the retailers.") : null}
        emptyText="No retailer matches."
        fieldError={error}
        onPick={(id) => {
          onChange({ id, name: list.data?.items?.find((c) => c.id === id)?.name ?? "" });
          setText("");
        }}
      />
    );
  }
  return (
    <Field label="For retailer" error={error} optional>
      <div className="flex h-9 items-center justify-between gap-2 rounded-ctl px-3 text-[13.5px] shadow-[inset_0_0_0_1px_var(--line)]" data-testid="trade-party-picked">
        <span className="truncate">{value.name}</span>
        {!locked && (
          <Button type="button" variant="ghost" size="sm" onClick={() => onChange(null)}>
            Change
          </Button>
        )}
      </div>
    </Field>
  );
}
