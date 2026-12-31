"use client";

import { useRef, useState } from "react";
import { Controller, type UseFormReturn } from "react-hook-form";
import type { SalesInvoiceQuote, WholesaleInvoiceOptions } from "@marunthagam/api-client";
import { Field, Input, Select, formatDate } from "@marunthagam/ui";
import type { SalesInvoiceCreateValues } from "@marunthagam/validation";
import { BillingSetupDialog } from "@/components/BillingSetupDialog";
import { PartyFacts } from "@/components/PartyFacts";
import { PickedParty } from "@/components/PickedParty";
import { searchTerm } from "@/features/catalog/utils";
import { CreditStandingNote } from "@/features/credit/components/CreditStandingNote";
import { UnpaidBills } from "@/features/party/components/UnpaidBills";
import { useCustomer, useCustomers } from "@/features/party/queries";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { problemMessage } from "@/lib/problem";
import { PharmacistField } from "./PharmacistField";

const SALE_TYPES = [
  { value: "RETAIL", label: "Retail (at MRP)" },
  { value: "WHOLESALE", label: "Wholesale (trade rate)" },
];

type Props = {
  form: UseFormReturn<SalesInvoiceCreateValues>;
  open: boolean;
  /** The invoice is already being typed: the dialog changes it instead of starting it. */
  started: boolean;
  /** A distributor's invoice: a retailer is a must and there is no sale type to choose. */
  wholesale: boolean;
  partyName: string;
  quote?: SalesInvoiceQuote;
  onAccount: boolean;
  modes: NonNullable<WholesaleInvoiceOptions["paymentModes"]>;
  branches: { value: string; label: string }[];
  hasLines: boolean;
  alerts?: React.ReactNode;
  onParty: (id: string, name: string) => void;
  onBranch: (id: string) => void;
  onAdding: (open: boolean) => void;
  onClose: () => void;
  onDone: () => void;
};

/** Who the invoice is for, before the billing screen: the customer with their licence, credit and terms, then branch, pharmacist and payment. */
export function InvoicePartyDialog({ form, open, started, wholesale, partyName, quote, onAccount, modes, branches, hasLines, alerts, onParty, onBranch, onAdding, onClose, onDone }: Props) {
  const { errors } = form.formState;
  const partyId = form.watch("partyId");
  const branchId = form.watch("branchId");
  const [changing, setChanging] = useState(false);
  const [text, setText] = useState("");
  const input = useRef<HTMLInputElement | null>(null);
  const q = searchTerm(useDebouncedValue(text));
  const customers = useCustomers({ q, active: true }, 0);
  // While the search catches up with the typing, the last answer is for other text: Enter must never pick from it.
  const hits = searchTerm(text) === q && !customers.isPlaceholderData ? customers.data?.items : undefined;
  const buyer = partyId ? quote?.buyer : undefined;
  // The customer's own record shows at once; the server's figures for this branch follow.
  const record = useCustomer(partyId).data;
  const licences = record?.profile?.licences?.filter((l) => l.kind === "DRUG") ?? [];
  const validTo = licences.map((l) => l.validTo ?? "").sort().at(-1);
  const licence = buyer?.licences ?? licences.map((l) => l.number).filter(Boolean).join(", ");
  const till = buyer ? buyer.licenceValidTo : validTo;
  const days = buyer?.creditDays ?? record?.creditDays;
  const facts: [string, React.ReactNode][] = [
    ["GSTIN", buyer?.gstin ?? record?.gstin ?? "Not saved"],
    ["Drug licence", licence ? `${licence}${till ? ` · till ${formatDate(till)}` : ""}` : "Not saved"],
    ["Phone", record?.phone ?? "Not saved"],
    ["Credit days", days == null ? "Not set" : `${days}${onAccount && buyer?.dueDate ? ` · due ${formatDate(buyer.dueDate)}` : ""}`],
    ...(buyer
      ? ([
          ["GST type", quote?.interState ? "Another state · IGST" : "Same state · CGST + SGST"],
          ["Rates", form.watch("saleType") === "RETAIL" ? "MRP" : (buyer.priceListName ?? "PTR (no price list)")],
          ["Salesman · route", [buyer.salesmanName, buyer.routeName].filter(Boolean).join(" · ") || "None"],
        ] as [string, React.ReactNode][])
      : []),
  ];
  const close = () => {
    setChanging(false);
    setText("");
    onClose();
  };

  return (
    <BillingSetupDialog
      open={open}
      started={started}
      title={wholesale ? "New wholesale invoice" : "New sales invoice"}
      changeTitle={wholesale ? "Retailer and payment" : "Customer and payment"}
      description={wholesale ? "Choose the retailer, check their details, then start billing." : "Choose the customer, or leave it empty for a walk-in, then start billing."}
      startLabel="Create invoice"
      onStart={onDone}
      onClose={close}
      data-testid="wi-party-dialog"
      startTestId="wi-create"
    >
        {partyId && !changing ? (
          <PickedParty label={wholesale ? "Retailer" : "Party / customer"} name={partyName} onChange={() => { setChanging(true); setTimeout(() => input.current?.focus(), 0); }} testId="sales-party">
            {(buyer || record) && <PartyFacts facts={facts} data-testid="wi-party-facts" />}
            <CreditStandingNote customerId={partyId} />
            <UnpaidBills customerId={partyId} />
          </PickedParty>
        ) : (
          <SearchPicker
            label={wholesale ? "Retailer" : "Party / customer"}
            placeholder="Search by name, code, GSTIN or phone"
            testId="sales-party-picker"
            text={text}
            onTextChange={setText}
            hits={hits?.map((c) => ({ id: c.id ?? "", title: c.name ?? "", code: c.code, detail: [c.gstin, c.phone].filter(Boolean).join(" · ") || undefined }))}
            searching={customers.isFetching}
            active={Boolean(q)}
            error={customers.isError ? problemMessage(customers.error, "Couldn't search the customers.") : null}
            emptyText={wholesale ? "No active retailer matches." : "No active customer matches."}
            inputRef={input}
            required={wholesale}
            hint={wholesale ? undefined : "Leave empty for a walk-in."}
            fieldError={errors.partyId?.message}
            onPick={(id) => {
              onParty(id, hits?.find((c) => c.id === id)?.name ?? "");
              setChanging(false);
              setText("");
              setTimeout(() => document.querySelector<HTMLElement>("[data-billing-start]")?.focus(), 0);
            }}
          />
        )}
        {alerts}
        <div className="grid items-start gap-x-4 gap-y-3.5 sm:grid-cols-2">
          <Field label="Branch" required error={errors.branchId?.message} hint={hasLines ? "Remove the lines to bill from another branch." : undefined}>
            <Controller control={form.control} name="branchId" render={({ field }) => (
              <Select ref={field.ref} value={field.value} onValueChange={onBranch} options={branches} placeholder="Choose a branch" disabled={hasLines} />
            )} />
          </Field>
          <PharmacistField form={form} branchId={branchId} onAdding={onAdding} />
          <Field label="Payment" error={errors.paymentMode?.message}>
            <Controller control={form.control} name="paymentMode" render={({ field }) => (
              <Select ref={field.ref} value={field.value} onValueChange={(v) => v && field.onChange(v)} options={modes.map((m) => ({ value: m.code ?? "", label: m.label ?? "" }))} placeholder="Choose" />
            )} />
          </Field>
          {!wholesale && (
            <Field label="Sale type">
              <Controller control={form.control} name="saleType" render={({ field }) => (
                <Select ref={field.ref} value={field.value} onValueChange={(v) => v && field.onChange(v)} options={SALE_TYPES} />
              )} />
            </Field>
          )}
          <Field label="Order no." optional error={errors.dispatch?.orderNo?.message}><Input placeholder={wholesale ? "Retailer's order" : "Customer's order"} autoComplete="off" {...form.register("dispatch.orderNo")} data-testid="wi-order-no" /></Field>
        </div>
    </BillingSetupDialog>
  );
}
