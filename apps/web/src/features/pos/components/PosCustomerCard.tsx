"use client";

import { NO_WALK_IN, type WalkInDetails } from "../walkIn";
import { WalkInFields } from "./WalkInFields";
import { useState } from "react";
import { Button, Callout, Input, Popover, PopoverContent, PopoverTrigger, formatMoney } from "@marunthagam/ui";
import { INDIAN_MOBILE_PATTERN } from "@marunthagam/validation";
import { searchTerm } from "@/features/catalog/utils";
import { useCustomers } from "@/features/party/queries";
import { customerHref } from "@/features/party/utils";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { problemMessage } from "@/lib/problem";
import { useSaleCheck } from "../queries";
import { PosPanel, partyBadge, partyButton } from "./PosPanel";

/** id is empty for a walk-in; name is then what was typed for the bill (or nothing). */
export type BillCustomer = { id: string; name: string; phone?: string };
export const WALK_IN: BillCustomer = { id: "", name: "" };

type Props = {
  customer: BillCustomer;
  onChange: (customer: BillCustomer) => void;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  canSearch: boolean;
  canAdd: boolean;
  onNew: (typed: string) => void;
  onDone: () => void;
  walkIn: WalkInDetails;
  genders: { code?: string; label?: string }[];
  onWalkInChange: (next: WalkInDetails) => void;
  onEdit: () => void;
  onRepeats: () => void;
  /** Cut off: finds customers in this computer's copy. */
  searchHere?: (text: string) => { id?: string; name?: string; phone?: string; creditLeft?: string }[];
  /** Cut off, and this computer can't bill the chosen customer. */
  unknownHere?: boolean;
  /** The bill has a medicine whose register needs the patient's name (POS-30). */
  nameNeeded: boolean;
};

/**
 * The customer of the bill (F3; optional). Choosing one runs the sale check (PTY-15): a GSTIN the GST portal last showed as
 * cancelled or suspended gives a warning. It only warns; the sale is never blocked.
 */
export function PosCustomerCard({ customer, onChange, open, onOpenChange, canSearch, canAdd, onNew, onDone, walkIn, genders, onWalkInChange, onEdit, onRepeats, nameNeeded, searchHere, unknownHere = false }: Props) {
  const check = useSaleCheck(searchHere || unknownHere ? "" : customer.id);
  const [naming, setNaming] = useState(false);
  const choose = (next: BillCustomer) => {
    onChange(next);
    onOpenChange(false);
  };

  return (
    <PosPanel title="Customer" hotkey="F3" data-testid="pos-customer">
      <Popover open={open && canSearch} onOpenChange={onOpenChange}>
        <PopoverTrigger asChild disabled={!canSearch}>
          <Button variant="ghost" className={partyButton} data-testid="pos-customer-open">
            <span aria-hidden className={partyBadge}>{initials(customer.name) || "W"}</span>
            <span className="min-w-0">
              <span className="block truncate text-[13.5px] font-medium text-ink" data-testid="pos-customer-name">{customer.name || "Walk-in customer"}</span>
              <span className="block text-[12px] text-ink-3">{customer.id ? customer.phone || "No phone recorded" : customer.name ? "Walk-in, name on this bill only" : canSearch ? "Press F3 to search by name or phone" : "No customer on this bill"}</span>
            </span>
          </Button>
        </PopoverTrigger>
        <PopoverContent align="start" className="w-[min(340px,calc(100vw-2rem))] p-3" onCloseAutoFocus={(e) => { e.preventDefault(); onDone(); }}>
          {searchHere ? <CustomerSearchHere search={searchHere} onPick={choose} /> : <CustomerSearch onPick={choose} onNew={canAdd ? (typed) => { onOpenChange(false); onNew(typed); } : undefined} />}
        </PopoverContent>
      </Popover>
      <div className="flex flex-wrap gap-x-3.5 text-[12px]">
        {canAdd && <Button variant="link" className="text-[12px]" onClick={() => onNew("")} data-testid="pos-customer-new">+ New customer</Button>}
        {customer.id ? (
          <>
            {canAdd && <Button variant="link" className="text-[12px]" onClick={onEdit} data-testid="pos-customer-edit">Edit customer</Button>}
            <a className="text-ink-2 underline-offset-4 hover:underline" href={customerHref(customer.id)} target="_blank" rel="noreferrer">Open profile</a>
            <Button variant="link" className="text-[12px]" onClick={() => { onChange(WALK_IN); onDone(); }} data-testid="pos-customer-clear">Walk-in</Button>
          </>
        ) : !naming && !nameNeeded && !customer.name && (
          <Button variant="link" className="text-[12px]" onClick={() => setNaming(true)} data-testid="pos-walk-in-add">Add walk-in name</Button>
        )}
      </div>
      {!customer.id && (naming || nameNeeded || customer.name) && (
        <Input
          autoFocus={naming || nameNeeded}
          aria-label="Walk-in name"
          aria-invalid={nameNeeded && !customer.name}
          placeholder="Name on the bill"
          className="h-8 px-2.5 text-[13px]"
          maxLength={200}
          value={customer.name}
          onChange={(e) => onChange({ id: "", name: e.target.value })}
          onBlur={() => setNaming(false)}
          onKeyDown={(e) => { if (e.key === "Enter") onDone(); }}
          data-testid="pos-walk-in-name"
        />
      )}
      {!customer.id && (
        <details className="text-[12px]" open={walkIn !== NO_WALK_IN || undefined}>
          <summary className="cursor-pointer py-1 text-ink-2" data-testid="pos-walk-in-more">Walk-in details</summary>
          <WalkInFields value={walkIn} genders={genders} onChange={onWalkInChange} onSaveAsCustomer={canAdd ? () => onNew(walkIn.mobile) : undefined} />
          <SavedMatch mobile={walkIn.mobile} enabled={canSearch && !searchHere} onPick={choose} />
          {canAdd && <Button variant="link" className="mt-1 text-[12px]" onClick={onRepeats} data-testid="pos-repeat-walk-ins">Walk-ins who came again</Button>}
        </details>
      )}
      {check.isError && <Callout tone="warning">{problemMessage(check.error, "Couldn't check this customer's GST status.")}</Callout>}
      {check.data?.warning && <Callout tone="warning"><span data-testid="pos-customer-warning">{check.data.warning}</span></Callout>}
    </PosPanel>
  );
}

/** A typed mobile that belongs to a saved customer offers to put the bill on their record. */
function SavedMatch({ mobile, enabled, onPick }: { mobile: string; enabled: boolean; onPick: (customer: BillCustomer) => void }) {
  const q = enabled && INDIAN_MOBILE_PATTERN.test(mobile) ? mobile : "";
  const hits = useCustomers({ q, active: true }, 0);
  const hit = q ? hits.data?.items?.[0] : undefined;
  if (!hit) return null;
  return <Button variant="outline" size="sm" className="mt-1.5" onClick={() => onPick({ id: hit.id ?? "", name: hit.name ?? "", phone: hit.phone })} data-testid="pos-walk-in-match">Link to {hit.name}</Button>;
}

function CustomerSearch({ onPick, onNew }: { onPick: (customer: BillCustomer) => void; onNew?: (typed: string) => void }) {
  const [text, setText] = useState("");
  const q = searchTerm(useDebouncedValue(text));
  const hits = useCustomers({ q, active: true }, 0);
  const rows = q ? hits.data?.items : undefined;
  const typed = text.replace(/\s/g, "");
  const unknownMobile = INDIAN_MOBILE_PATTERN.test(typed) && hits.isSuccess && !hits.isFetching && rows?.length === 0;
  return (
    <div className="flex flex-col gap-2">
      <SearchPicker
        label="Find a customer"
        placeholder="Name, phone, code or GSTIN"
        testId="pos-customer-picker"
        text={text}
        onTextChange={setText}
        hits={rows?.map((c) => ({ id: c.id ?? "", title: c.name ?? "", code: c.code, detail: [c.phone, c.gstin].filter(Boolean).join(" · ") }))}
        searching={hits.isFetching}
        active={Boolean(q)}
        error={hits.isError ? problemMessage(hits.error, "Couldn't search the customers.") : null}
        emptyText="No active customer matches." emptyAdd="customer"
        onPick={(id) => {
          const hit = rows?.find((c) => c.id === id);
          onPick({ id, name: hit?.name ?? "", phone: hit?.phone });
        }}
      />
      {onNew && <Button variant="outline" size="sm" onClick={() => onNew(typed)} data-testid="pos-customer-picker-new">{unknownMobile ? `+ Add ${typed} as a new customer` : "+ New customer (Alt N)"}</Button>}
    </div>
  );
}

function CustomerSearchHere({ search, onPick }: { search: NonNullable<Props["searchHere"]>; onPick: (customer: BillCustomer) => void }) {
  const [text, setText] = useState("");
  const rows = search(text);
  return (
    <SearchPicker
      label="Find a customer"
      placeholder="Name or phone"
      testId="pos-customer-picker"
      text={text}
      onTextChange={setText}
      hits={rows.map((c) => ({ id: c.id ?? "", title: c.name ?? "", detail: [c.phone, c.creditLeft == null ? "" : `Credit left ${formatMoney(c.creditLeft)}`].filter(Boolean).join(" · ") }))}
      searching={false}
      active={text.trim().length >= 2}
      emptyText="No customer on this computer matches. Some need the connection."
      onPick={(id) => {
        const hit = rows.find((c) => c.id === id);
        onPick({ id, name: hit?.name ?? "", phone: hit?.phone });
      }}
    />
  );
}

const initials = (name: string) => name.trim().split(/\s+/).slice(0, 2).map((w) => w[0] ?? "").join("").toUpperCase();
