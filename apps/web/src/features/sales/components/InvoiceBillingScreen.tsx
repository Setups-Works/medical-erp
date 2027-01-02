"use client";

import { useRouter } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { zodResolver } from "@hookform/resolvers/zod";
import { useFieldArray, useForm, type FieldErrors } from "react-hook-form";
import { toast } from "sonner";
import { isApiError, type SalesInvoiceDraft } from "@marunthagam/api-client";
import { d, fixed } from "@marunthagam/billing-engine";
import { Button, Callout, ConfirmDialog, PageHeader, formatDate, formatMoney, isoDateInZone } from "@marunthagam/ui";
import { salesInvoiceCreate, wholesaleInvoiceCreate, type SalesInvoiceCreateValues } from "@marunthagam/validation";
import { useBranches } from "@/features/branches/queries";
import { useActiveBranch } from "@/features/branches/useActiveBranch";
import { searchTerm } from "@/features/catalog/utils";
import { useCreditStanding } from "@/features/credit/queries";
import { usePickBatches } from "@/features/inventory/queries";
import { UnpaidBills } from "@/features/party/components/UnpaidBills";
import { usePartyTerms } from "@/features/party/groupQueries";
import { BillingFrame } from "@/components/BillingFrame";
import { countProblems } from "@/components/DocumentForm";
import { PartyPanel } from "@/components/PartyPanel";
import { PosPanel } from "@/features/pos/components/PosPanel";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { useLineItems } from "@/features/purchase/entryQueries";
import { useWholesaleOptions } from "@/features/wholesaleInvoice/queries";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useGridShortcuts } from "@/hooks/useGridShortcuts";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { draftBatches, invoiceBody, invoiceFormValues, newInvoiceLine, qtyWithFree, quoteBody } from "../invoiceForm";
import { packExpiry, qtyText, type BilledBatch } from "../invoiceTotals";
import { printHref } from "../printUtils";
import { useDiscardInvoiceDraft, useInvoiceQuote } from "../queries";
import { overStock } from "../stockCheck";
import { useChargeDefaults } from "../useChargeDefaults";
import { useSaveInvoice } from "../useSaveInvoice";
import { SALES_INVOICES_HREF, salesInvoiceErrorMessage, salesInvoiceHref, wholesaleInvoiceHref } from "../utils";
import { InvoiceExtrasSheet, type ExtrasPart } from "./InvoiceExtrasSheet";
import { InvoicePartyDialog } from "./InvoicePartyDialog";
import { InvoiceLines } from "./InvoiceLines";

const ZONE = "Asia/Kolkata";
/**
 * A sales invoice typed like a counter bill: `wholesale` (/wholesale/billing, WHS-03) is a distributor's invoice to a retail
 * pharmacy, else it is any other invoice (/sales/invoices/new, POS-10), to a customer or a walk-in. A dialog first asks who it is for
 * and shows their licence, credit and terms; then medicines are added on the left (quantity, free goods, discount) while the side
 * shows what it comes to. Rates, GST and totals come from the server while typing, from the same sums as posting. Transport and
 * extra charges are in drawers. Save draft keeps it without a number; Post & print numbers it, takes the stock and opens the
 * print. `draft`: a saved one to go on with.
 */
export function InvoiceBillingScreen({ wholesale = false, draft }: { wholesale?: boolean; draft?: SalesInvoiceDraft }) {
  const router = useRouter();
  const permissions = usePermissions();
  const title = wholesale ? "New wholesale invoice" : "New sales invoice";
  const canCreate = permissions.has("sales.invoice.create");
  const branches = useBranches(undefined, 0);
  const activeBranch = useActiveBranch().branch?.id;
  const options = useWholesaleOptions().data;
  const { save, saving } = useSaveInvoice(draft?.id);
  const discard = useDiscardInvoiceDraft();
  const [mode, setMode] = useState<"post" | "draft">("post");
  const [formError, setFormError] = useState<string | null>(null);
  const [asking, setAsking] = useState<"leave" | "discard" | null>(null);
  const [addingPharmacist, setAddingPharmacist] = useState(false);
  const [moreColumns, setMoreColumns] = useState(false);
  // The batches chosen so far: a later search must not lose their names or stock figures.
  const [picked, setPicked] = useState<Record<string, BilledBatch>>(() => draftBatches(draft));
  const [partyName, setPartyName] = useState(draft?.partyName ?? "");
  const [started, setStarted] = useState(Boolean(draft));
  const [choosing, setChoosing] = useState(!draft);
  const [extras, setExtras] = useState<ExtrasPart | null>(null);
  const [batchText, setBatchText] = useState("");
  const batchInput = useRef<HTMLInputElement | null>(null);

  const form = useForm<SalesInvoiceCreateValues>({ resolver: zodResolver(wholesale ? wholesaleInvoiceCreate : salesInvoiceCreate), defaultValues: invoiceFormValues(wholesale ? "WHOLESALE" : "RETAIL", draft) });
  const { errors, isDirty } = form.formState;
  const lines = useFieldArray({ control: form.control, name: "lines" });
  const values = form.watch();
  const { branchId, partyId } = values;
  const trade = values.saleType === "WHOLESALE";

  // What it comes to: asked again shortly after the typing stops.
  const asked = useDebouncedValue(JSON.stringify(quoteBody(values)));
  const quoted = useInvoiceQuote(canCreate ? (JSON.parse(asked) as ReturnType<typeof quoteBody>) : null);
  const quote = branchId ? quoted.data : undefined;
  const buyer = partyId ? quote?.buyer : undefined;
  const today = quote?.docDate ?? isoDateInZone(ZONE);

  const batchQ = searchTerm(useDebouncedValue(batchText));
  const batches = usePickBatches(batchQ, branchId || undefined, 0, Boolean(batchQ && branchId));
  // What can be sold comes first, so Enter never lands on an expired or empty batch while another will do.
  const batchHits = batchQ && searchTerm(batchText) === batchQ
    ? batches.data?.items?.map((b) => ({ ...b, blocked: b.expiryState === "EXPIRED" ? "This batch has expired." : b.status && b.status !== "ACTIVE" ? "This batch is on hold and can't be sold." : qtyText(b.qty) === "0" ? "No stock left in this batch." : undefined }))
        .sort((x, y) => Number(Boolean(x.blocked)) - Number(Boolean(y.blocked)))
    : undefined;

  const terms = usePartyTerms(partyId).data;
  const standing = useCreditStanding(partyId).data;
  const some = (v?: string) => (v && /[1-9]/.test(v) ? v : undefined);
  const usual = { discountPct: some(terms?.discountPct), cashDiscountPct: some(terms?.cashDiscountPct), specialDiscountPct: some(terms?.specialDiscountPct) };
  const more = moreColumns || Boolean(usual.cashDiscountPct || usual.specialDiscountPct) || values.lines.some((l) => some(l.cashDiscountPct) || some(l.specialDiscountPct) || l.replacement);
  const { items } = useLineItems(values.lines.map((l) => l.itemId));
  const short = overStock(values.lines.map((l) => ({ batchId: l.batchId, qty: qtyWithFree(l) })), picked);

  const branchItems = branches.data?.items ?? [];
  const startBranch = activeBranch ?? (branchItems.length === 1 ? branchItems[0]?.id : undefined);
  useEffect(() => {
    if (startBranch && !form.getValues("branchId")) form.setValue("branchId", startBranch);
  }, [form, startBranch]);
  // An invoice to a retailer is usually on account and any other one paid at once; the list comes from the server.
  const modes = options?.paymentModes ?? [];
  const firstMode = (modes.find((m) => Boolean(m.onAccount) === wholesale) ?? modes[0])?.code;
  useEffect(() => {
    if (firstMode && !form.getValues("paymentMode")) form.setValue("paymentMode", firstMode);
  }, [form, firstMode]);
  useChargeDefaults(form, options?.chargeKinds);

  // Another branch has other pharmacists and other stock, so what was chosen for the last one goes.
  const changeBranch = (id: string) => {
    if (!id || id === branchId) return;
    form.setValue("branchId", id, { shouldDirty: true, shouldValidate: true });
    form.setValue("pharmacistId", "");
    lines.replace([]);
    setPicked({});
  };
  const addLine = (batchId: string) => {
    const batch = batchHits?.find((b) => b.batchId === batchId);
    if (!batch?.itemId) return;
    if (batch.blocked) return setFormError(`${batch.itemName}, batch ${batch.batchNo}: ${batch.blocked} Choose another batch.`);
    setFormError(null);
    setBatchText("");
    const at = values.lines.findIndex((l) => l.batchId === batchId);
    if (at >= 0) return form.setFocus(`lines.${at}.qty`);
    const { itemName = "", batchNo = "", mrp = "0", qty = "0", expiryDate = "" } = batch;
    setPicked((all) => ({ ...all, [batchId]: { itemName, batchNo, mrp, expiryDate, onHand: qtyText(qty), label: `${itemName} · ${batchNo}` } }));
    lines.append(newInvoiceLine(batch.itemId, batchId), { focusName: `lines.${lines.fields.length}.qty` });
  };
  const toSearch = () => setTimeout(() => batchInput.current?.focus(), 0);
  const startBilling = async () => {
    if (!(await form.trigger(["partyId", "branchId", "pharmacistId", "paymentMode", "dispatch.orderNo"]))) return;
    setStarted(true);
    setChoosing(false);
    toSearch();
  };
  /** What is wrong may be in the dialog or a drawer, so that one opens. */
  const showProblem = (e: FieldErrors<SalesInvoiceCreateValues>) => {
    if (e.partyId || e.branchId || e.pharmacistId || e.paymentMode || e.dispatch?.orderNo) setChoosing(true);
    else if (e.dispatch || e.printTemplate) setExtras("dispatch");
    else if (e.charges || e.tcsPct || e.tcsAmount || e.tdsPct || e.tdsAmount) setExtras("charges");
  };

  const submit = (how: "post" | "draft") => {
    setMode(how);
    return form.handleSubmit(async (v) => {
      setFormError(null);
      const over = short.find(Boolean);
      if (over) return setFormError(over);
      try {
        const id = await save(invoiceBody(v), how === "post");
        if (how === "draft") {
          toast.success("Draft saved. It gets its invoice number when you post it.");
          router.push(SALES_INVOICES_HREF);
        } else router.push(permissions.has("sales.invoice.print") ? printHref(id) : (v.saleType === "WHOLESALE" ? wholesaleInvoiceHref : salesInvoiceHref)(id));
      } catch (error) {
        const field = isApiError(error) && typeof error.problem.field === "string" ? error.problem.field : "";
        const line = /^lines\[(\d+)]/.exec(field)?.[1];
        setFormError(`${line ? `Line ${Number(line) + 1}: ` : ""}${salesInvoiceErrorMessage(error, how === "post" ? "Couldn't post this invoice. Try again." : "Couldn't save the draft. Try again.")}`);
      }
    }, showProblem)();
  };
  const leave = () => (isDirty ? setAsking("leave") : router.push(SALES_INVOICES_HREF));

  // NAV-05: the transaction keys of KEYBOARD_SHORTCUTS.md; quiet while a drawer or dialog is over the form.
  useGridShortcuts(
    { item: () => batchInput.current?.focus(), party: () => setChoosing(true), save: () => void submit("post"), newLine: () => batchInput.current?.focus() },
    !choosing && !extras && !addingPharmacist && !asking && !saving,
  );

  if (!permissions.isPending && !canCreate) {
    return (
      <div className="flex flex-col gap-4" data-testid="new-invoice-denied">
        <PageHeader title={title} />
        <Callout tone="warning">You don&rsquo;t have permission to create sales invoices.</Callout>
      </div>
    );
  }

  const net = quote?.net ?? "0";
  const onAccount = modes.find((m) => m.code === values.paymentMode)?.onAccount ?? !values.paymentMode;
  const owedAfter = standing ? fixed(d(standing.outstanding ?? "0").plus(onAccount ? net : "0"), 2) : undefined;
  const overLimit = onAccount && owedAfter !== undefined && standing?.creditLimit != null && d(owedAfter).gt(standing.creditLimit);
  const licenceOver = Boolean(buyer?.licenceValidTo && buyer.licenceValidTo < today);
  const linesError = errors.lines?.message ?? errors.lines?.root?.message;
  const taxRows = (quote?.taxes ?? []).flatMap((t) => (quote?.interState
    ? [{ label: `IGST ${t.gstRate}% on ${formatMoney(t.taxable)}`, value: formatMoney(t.igst) }]
    : [{ label: `CGST + SGST ${t.gstRate}% on ${formatMoney(t.taxable)}`, value: `${formatMoney(t.cgst)} + ${formatMoney(t.sgst)}` }]));
  const nonZero = (v?: string) => /[1-9]/.test(v ?? "");

  const alerts = (licenceOver || overLimit) && (
    <>
      {licenceOver && <Callout tone="critical">This retailer&rsquo;s drug licence ran out on {formatDate(buyer?.licenceValidTo)}. Check the renewed licence before you bill.</Callout>}
      {overLimit && <Callout tone="warning">This invoice takes the retailer to {formatMoney(owedAfter)}, above the credit limit of {formatMoney(standing?.creditLimit)}. Posting it needs a manager&rsquo;s override.</Callout>}
    </>
  );
  const problem = formError ?? linesError ?? (quoted.isError && !quoted.isFetching ? salesInvoiceErrorMessage(quoted.error, "Couldn't work out the rates and GST. Check your connection.") : null);
  const totals = [
    { label: `Gross · ${lines.fields.length} ${lines.fields.length === 1 ? "line" : "lines"}`, value: formatMoney(quote?.gross ?? "0") },
    { label: "Discounts and free goods", value: formatMoney(quote?.discount ?? "0") },
    { label: "Taxable value", value: formatMoney(quote?.taxable ?? "0") },
    ...taxRows,
    ...(nonZero(quote?.charges) ? [{ label: "Additional charges", value: formatMoney(quote?.charges) }] : []),
    ...(nonZero(quote?.chargesGst) ? [{ label: "GST on charges", value: formatMoney(quote?.chargesGst) }] : []),
    ...(nonZero(values.tcsAmount) && !errors.tcsAmount ? [{ label: "TCS", value: formatMoney(values.tcsAmount) }] : []),
    { label: "Round off", value: formatMoney(quote?.roundOff ?? "0") },
  ];

  return (
    <>
      <BillingFrame
        title={draft ? "Edit draft invoice" : title}
        dirty={isDirty}
        party={partyId ? partyName : undefined}
        meta={`${formatDate(today)} · numbered when posted`}
        onSubmit={() => void submit("post")}
        onCancel={leave}
        headActions={draft && <Button type="button" variant="ghost" size="sm" onClick={() => setAsking("discard")} disabled={saving} data-testid="wi-discard">Delete draft</Button>}
        error={problem}
        errorTestId="wi-problem"
        notices={alerts}
        search={
          <SearchPicker
          label="Add a medicine"
          placeholder="Search a medicine, code or batch, then press Enter"
          testId="sales-batch-picker"
          text={batchText}
          onTextChange={setBatchText}
          hits={batchHits?.map((b) => ({ id: b.batchId ?? "", title: b.itemName ?? "", code: b.batchNo, detail: `Exp ${packExpiry(b.expiryDate)} · MRP ${formatMoney(b.mrp)} · Stock ${qtyText(b.qty)}`, blocked: b.blocked }))}
          searching={batches.isFetching}
          active={Boolean(batchQ && branchId)}
          error={batches.isError ? problemMessage(batches.error, "Couldn't search the stock.") : null}
          emptyText="No batch in this branch matches."
          onPick={addLine}
          disabled={!branchId}
          inputRef={batchInput}
          floating
        />
        }
        below={started && partyId && <UnpaidBills customerId={partyId} strip />}
        tools={
          <>
            <Button type="button" variant="outline" size="sm" onClick={() => setExtras("dispatch")} data-testid="wi-open-dispatch">Dispatch and e-way bill{Object.entries(values.dispatch ?? {}).some(([k, v]) => v && k !== "orderNo") ? " · filled" : ""}</Button>
            <Button type="button" variant="outline" size="sm" onClick={() => setExtras("charges")} data-testid="wi-open-charges">Charges, TCS and TDS</Button>
            {!more && <Button type="button" variant="outline" size="sm" onClick={() => setMoreColumns(true)} data-testid="wi-more-columns">More discounts and replacement</Button>}
          </>
        }
        keys="F2 medicine · F3 customer · Enter next cell · Ctrl+Delete remove line"
        side={
          <>
            <PartyPanel title={trade ? "Retailer" : "Customer"} name={partyId ? partyName : trade ? undefined : "Walk-in customer"} nameTestId="wi-party-name" onChange={() => setChoosing(true)} changeTestId="wi-change-party">
              {buyer && <p>{buyer.gstin ? `GSTIN ${buyer.gstin}` : "No GSTIN saved"}</p>}
              {buyer && <p>{buyer.licenceValidTo ? `DL valid till ${formatDate(buyer.licenceValidTo)} · ` : ""}{quote?.interState ? "IGST" : "CGST + SGST"}</p>}
            </PartyPanel>
            <PosPanel title="Payment">
              <p className="text-[13px] text-ink">{modes.find((m) => m.code === values.paymentMode)?.label ?? "—"}{onAccount && buyer?.dueDate ? <span className="text-ink-3" data-testid="wi-due"> · due {formatDate(buyer.dueDate)}</span> : null}</p>
              {standing && <p className="text-[12.5px] text-ink-3" data-testid="wi-owed">Owes {formatMoney(standing.outstanding)} now, {formatMoney(owedAfter)} after this invoice.</p>}
            </PosPanel>
          </>
        }
        totals={totals}
        totalsTestId="wi-totals"
        totalLabel="Invoice total"
        total={formatMoney(net)}
        totalTestId="wi-total"
        note={quote?.billOfSupply ? "Your firm bills without GST (bill of supply)." : trade ? undefined : "Billed at the MRP, which includes GST."}
        problems={countProblems(errors)}
        submitLabel="Post & print"
        submitTestId="wi-post"
        saving={saving}
        canSubmit={canCreate}
        secondary={{ label: "Save draft", onClick: () => void submit("draft"), loading: saving && mode === "draft", testId: "wi-save-draft" }}
        data-testid="new-invoice"
      >
        {lines.fields.length > 0 && (
          <InvoiceLines form={form} rows={lines.fields} picked={picked} items={items} quote={quote} short={short} usual={usual} more={more} onRemove={(i) => { lines.remove(i); toSearch(); }} onDone={toSearch} />
        )}
      </BillingFrame>
      <InvoicePartyDialog
        form={form}
        open={choosing}
        started={started}
        wholesale={wholesale}
        partyName={partyName}
        quote={quote}
        onAccount={onAccount}
        modes={modes}
        branches={branchItems.map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))}
        hasLines={lines.fields.length > 0}
        alerts={alerts}
        onParty={(id, name) => {
          setPartyName(name);
          form.setValue("partyId", id, { shouldDirty: true, shouldValidate: true });
        }}
        onBranch={changeBranch}
        onAdding={setAddingPharmacist}
        onClose={() => {
          if (!started) return router.push(SALES_INVOICES_HREF);
          setChoosing(false);
          toSearch();
        }}
        onDone={() => void startBilling()}
      />
      <InvoiceExtrasSheet form={form} part={extras} options={options} today={today} onClose={() => setExtras(null)} />
      <ConfirmDialog open={asking === "leave"} onOpenChange={(o) => !o && setAsking(null)} title="Leave without saving?" description="What you typed on this invoice will be lost." confirmLabel="Discard" cancelLabel="Keep editing" tone="destructive" onConfirm={() => router.push(SALES_INVOICES_HREF)} />
      <ConfirmDialog
        open={asking === "discard"}
        onOpenChange={(o) => !o && setAsking(null)}
        title="Delete this draft?"
        description="It is removed for good. No stock or invoice number is affected."
        confirmLabel="Delete draft"
        cancelLabel="Keep it"
        tone="destructive"
        onConfirm={async () => {
          setAsking(null);
          try {
            await discard.mutateAsync(draft?.id ?? "");
            toast.success("Draft deleted.");
            router.push(SALES_INVOICES_HREF);
          } catch (error) {
            setFormError(salesInvoiceErrorMessage(error, "Couldn't delete the draft. Try again."));
          }
        }}
      />
    </>
  );
}
