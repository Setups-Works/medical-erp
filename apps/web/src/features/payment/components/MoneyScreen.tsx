"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import { Controller, useForm, useWatch } from "react-hook-form";
import { toast } from "sonner";
import { isApiError } from "@marunthagam/api-client";
import { Button, Checkbox, ConfirmDialog, DatePicker, Dialog, DialogContent, Field, Input, Select, Skeleton, cn, formatDate, formatMoney } from "@marunthagam/ui";
import { BillingFrame } from "@/components/BillingFrame";
import { BillingSetupDialog } from "@/components/BillingSetupDialog";
import { countProblems } from "@/components/DocumentForm";
import { LinesTable } from "@/components/LinesTable";
import { PartyPanel } from "@/components/PartyPanel";
import { PickedParty } from "@/components/PickedParty";
import { SetupNotice, setupNeedOf, type SetupNeed } from "@/components/SetupFix";
import { PosPanel } from "@/features/pos/components/PosPanel";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useGridShortcuts } from "@/hooks/useGridShortcuts";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { problemMessage } from "@/lib/problem";
import { dueSummary, dueText, isOverdue, moneyField, moneyOrZero, moneyResolver, type MoneyForm, type MoneyOptions, type MoneySpec, type Party } from "../money";
import { allocateOldestFirst, paymentTotals } from "../utils";
import { DueBills } from "./DueBills";

type Props = { spec: MoneySpec; options: MoneyOptions; initialPartyId?: string; onLeave: () => void; onRecorded: (done: { id: string; docNo: string; partyId: string }) => void };

/**
 * Money paid to a supplier or taken from a customer, laid out like a bill (ACC-02, MOB-03): a dialog asks who and shows their
 * overdue and coming bills with count and amount; then the amount, each open bill with what it gets, and beside them how it
 * was paid and what stays on account. A last look before recording, because it can only be reversed afterwards. One
 * Idempotency-Key per submission, so a retry never records twice; the API checks everything again. F2 amount, F3 party, F10 record.
 */
export function MoneyScreen({ spec, options, initialPartyId, onLeave, onRecorded }: Props) {
  const t = spec.id;
  const today = options.today ?? "";
  const modes = options.modes ?? [];
  const branches = options.branches ?? [];
  const chequeConfigured = Boolean(options.chequeModesConfigured);
  const resolver = useMemo(() => moneyResolver(spec, options), [spec, options]);
  const form = useForm<MoneyForm>({
    resolver,
    defaultValues: { partyId: "", branchId: branches.length === 1 ? (branches[0]?.id ?? "") : "", date: today, amount: "", modeCode: "", reference: "", chequeNo: "", chequeDate: "", chequeBank: "", allocations: [] },
  });
  const { errors } = form.formState;
  const { control, setValue } = form;
  const [partyId, branchId, modeCode, amount, date, allocations] = useWatch({ control, name: ["partyId", "branchId", "modeCode", "amount", "date", "allocations"] });

  const [party, setParty] = useState<Party | null>(null);
  const [partyText, setPartyText] = useState("");
  const parties = spec.useParties(useDebouncedValue(partyText));
  const preset = spec.usePreset(initialPartyId ?? "");
  const [started, setStarted] = useState(false);
  const [choosing, setChoosing] = useState(true);
  const [review, setReview] = useState<MoneyForm | null>(null);
  const [leaving, setLeaving] = useState(false);
  const [saving, setSaving] = useState(false);
  const [byCheque, setByCheque] = useState(false);
  const [failure, setFailure] = useState<{ message: string; need?: SetupNeed } | null>(null);
  const partyInput = useRef<HTMLInputElement | null>(null);
  const amountInput = useRef<HTMLInputElement | null>(null);
  const toAmount = () => setTimeout(() => amountInput.current?.focus(), 0);

  const pick = (p: Party) => {
    setParty(p);
    setValue("partyId", p.id, { shouldValidate: true });
    setTimeout(() => document.querySelector<HTMLElement>("[data-billing-start]")?.focus(), 0);
  };
  const presetUsed = useRef(false);
  useEffect(() => {
    if (presetUsed.current || !preset) return;
    presetUsed.current = true;
    setParty(preset);
    setValue("partyId", preset.id);
  }, [preset, setValue]);
  // The only way to pay is chosen already, also when it was added just now from here.
  const onlyMode = modes.length === 1 ? modes[0]?.code : undefined;
  useEffect(() => {
    if (onlyMode) setValue("modeCode", onlyMode);
  }, [onlyMode, setValue]);

  // The bills follow the party and branch. A later refresh keeps what was typed against a bill that is still open.
  const bills = spec.useBills(partyId, branchId);
  const rows = partyId && branchId ? bills.rows : undefined;
  const filledFor = useRef("");
  useEffect(() => {
    const owner = `${partyId}|${branchId}`;
    const typed = filledFor.current === owner ? new Map(form.getValues("allocations").map((a) => [a.invoiceId, a.amount])) : new Map<string, string>();
    if (rows) filledFor.current = owner;
    setValue("allocations", (rows ?? []).map((b) => ({ invoiceId: b.id, docNo: b.docNo, open: b.open, amount: typed.get(b.id) ?? "" })));
    // Only the bills themselves refill the lines; `rows` is a new array on every render.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [partyId, branchId, JSON.stringify(rows)]);

  const totals = paymentTotals(amount, allocations);
  const due = rows && dueSummary(rows, today);
  const mode = modes.find((m) => m.code === modeCode);
  const showCheque = chequeConfigured ? Boolean(mode?.cheque) : byCheque;
  const checkAgain = form.formState.isSubmitted;

  const spread = (value: string) => {
    const shares = allocateOldestFirst(allocations, moneyOrZero(value));
    setValue("allocations", allocations.map((a) => ({ ...a, amount: shares[a.invoiceId] ?? "" })), { shouldValidate: checkAgain, shouldDirty: true });
  };
  const settleAll = () => {
    const all = due ? due.total.replace(/\.?0+$/, "") : "";
    setValue("amount", all, { shouldValidate: checkAgain, shouldDirty: true });
    spread(all);
  };
  const clear = () => setValue("allocations", allocations.map((a) => ({ ...a, amount: "" })), { shouldValidate: checkAgain });

  const start = async () => {
    if (!(await form.trigger(["partyId", "branchId"]))) return;
    setStarted(true);
    setChoosing(false);
    toAmount();
  };
  const toReview = form.handleSubmit(
    (v) => {
      setFailure(null);
      setReview(v);
    },
    (e) => {
      if (e.partyId || e.branchId) setChoosing(true);
    },
  );

  const record = spec.useRecord();
  const key = useIdempotencyKey();
  const sent = useRef<string | null>(null);
  const send = async (v: MoneyForm) => {
    const { reference, chequeNo, chequeDate, chequeBank, ...rest } = v;
    const body = {
      ...rest,
      ...(reference ? { reference } : {}),
      ...(chequeNo && chequeDate && chequeBank ? { chequeNo, chequeDate, chequeBank } : {}),
      allocations: v.allocations.filter((a) => a.amount !== "").map((a) => ({ invoiceId: a.invoiceId, amount: a.amount })),
    };
    // The same submission keeps its key, so a retry after a lost connection records nothing twice; changed content is new.
    const json = JSON.stringify(body);
    if (sent.current !== null && sent.current !== json) key.reset();
    sent.current = json;
    setSaving(true);
    try {
      const done = await record({ body, idempotencyKey: key.get() });
      key.reset();
      toast.success(`${spec.noun === "payment" ? "Payment" : "Receipt"} ${done.docNo ?? ""} recorded.`);
      onRecorded({ id: done.id ?? "", docNo: done.docNo ?? "", partyId: v.partyId });
    } catch (e) {
      setSaving(false);
      setReview(null);
      if (!isApiError(e)) return setFailure({ message: problemMessage(e, `Couldn't record the ${spec.noun}.`) });
      if (e.status < 500 && e.code !== "NETWORK_ERROR") key.reset();
      const message = spec.problem(e.code, e.detail) ?? problemMessage(e, `Couldn't record the ${spec.noun}.`);
      const field = moneyField(spec, e.code);
      if (field) {
        form.setError(field, { type: "server", message });
        if (field === "partyId" || field === "branchId") setChoosing(true);
        return;
      }
      for (const f of e.fieldErrors) {
        const name = f.field === spec.fields.party ? "partyId" : f.field === spec.fields.date ? "date" : f.field;
        form.setError(name as keyof MoneyForm, { type: "server", message: f.message ?? "Check this field." });
      }
      setFailure({ message: e.fieldErrors.length > 0 ? (e.fieldErrors[0]?.message ?? message) : message, need: setupNeedOf(e) });
      if (/_(ALLOCATION_EXCEEDS_OPEN|INVOICE_INVALID)$/.test(e.code)) void bills.refetch();
    }
  };

  const dirty = Boolean(amount || allocations.some((a) => a.amount));
  const leave = () => (dirty ? setLeaving(true) : onLeave());
  useGridShortcuts({ item: () => amountInput.current?.focus(), party: () => setChoosing(true), save: () => void toReview() }, !choosing && !leaving && !review && !saving);

  const amountField = form.register("amount");
  const branchName = branches.find((b) => b.id === branchId)?.name;
  const settled = (review?.allocations ?? []).filter((a) => a.amount !== "");
  const listError = errors.allocations?.message ?? errors.allocations?.root?.message;

  return (
    <>
      <BillingFrame
        title={spec.title}
        meta={`${formatDate(date)} · numbered when recorded`}
        data-testid={`${t}-form`}
        onSubmit={() => void toReview()}
        onCancel={leave}
        error={failure && !failure.need ? failure.message : listError}
        errorTestId={`${t}-error`}
        notices={failure?.need && (
          <SetupNotice tone="critical" need={failure.need} branchId={branchId} onAdded={() => setFailure(null)} data-testid={`${t}-setup-error`}>{failure.message}</SetupNotice>
        )}
        search={
          <div className="flex flex-wrap items-start gap-x-3 gap-y-2">
            <Field label={spec.amountLabel} required error={errors.amount?.message} className="w-full sm:w-56">
              <Input inputMode="decimal" autoComplete="off" placeholder="0.00" className="font-mono text-[16px]" data-testid={`${t}-amount`} {...amountField} ref={(el) => { amountField.ref(el); amountInput.current = el; }} />
            </Field>
            <div className="flex flex-wrap gap-2 sm:pt-6">
              <Button type="button" variant="outline" disabled={!rows?.length} onClick={() => spread(amount)} data-testid={`${t}-oldest-first`}>Oldest first</Button>
              <Button type="button" variant="outline" disabled={!rows?.length} onClick={settleAll} data-testid={`${t}-settle-all`}>Settle all</Button>
              <Button type="button" variant="ghost" disabled={!allocations.some((a) => a.amount)} onClick={clear}>Clear</Button>
            </div>
          </div>
        }
        keys={`F2 amount · F3 ${spec.party} · Enter next ${spec.bill} · F10 record`}
        side={
          <>
            <PartyPanel title={spec.party === "supplier" ? "Supplier" : "Customer"} name={party?.name} nameTestId={`${t}-${spec.party}-name`} onChange={() => setChoosing(true)} changeTestId={`${t}-change-party`}>
              {branchName && <p>{branchName}</p>}
              {due && (
                <p data-testid={`${t}-party-due`}>
                  {formatMoney(due.total)} open{due.overdueCount > 0 && <span className="text-critical"> · {formatMoney(due.overdue)} overdue ({due.overdueCount})</span>}
                </p>
              )}
            </PartyPanel>
            <PosPanel title={spec.modeLabel}>
              {modes.length === 0 ? (
                <SetupNotice need="payment-mode" data-testid={`${t}-no-modes`}>No payment modes yet, such as Cash or UPI.</SetupNotice>
              ) : (
                <Field label="Payment mode" required error={errors.modeCode?.message}>
                  <Controller control={control} name="modeCode" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={modes.map((m) => ({ value: m.code ?? "", label: m.name ?? "" }))} placeholder="Choose a mode" />} />
                </Field>
              )}
              {!chequeConfigured && (
                <label className="flex min-h-8 items-center gap-2 text-[13px] text-ink pointer-coarse:min-h-10">
                  <Checkbox
                    checked={byCheque}
                    onChange={(e) => {
                      setByCheque(e.target.checked);
                      if (!e.target.checked) for (const n of ["chequeNo", "chequeDate", "chequeBank"] as const) setValue(n, "");
                    }}
                    data-testid={`${t}-by-cheque`}
                  />
                  {spec.chequeLabel}
                </label>
              )}
              {showCheque && (
                <div className="flex flex-col gap-2.5" data-testid={`${t}-cheque`}>
                  <Field label="Cheque number" required error={errors.chequeNo?.message}><Input autoComplete="off" {...form.register("chequeNo")} /></Field>
                  <Field label="Cheque date" required error={errors.chequeDate?.message} hint="A later date makes it a post-dated cheque.">
                    <Controller control={control} name="chequeDate" render={({ field }) => <DatePicker ref={field.ref} value={field.value} onChange={field.onChange} />} />
                  </Field>
                  <Field label="Bank" required error={errors.chequeBank?.message}><Input autoComplete="off" {...form.register("chequeBank")} /></Field>
                </div>
              )}
            </PosPanel>
            <PosPanel title="Date and reference">
              <Field label={spec.noun === "payment" ? "Payment date" : "Receipt date"} required error={errors.date?.message}>
                <Controller control={control} name="date" render={({ field }) => <DatePicker ref={field.ref} value={field.value} onChange={field.onChange} max={today} />} />
              </Field>
              <Field label="Reference" optional error={errors.reference?.message}>
                <Input autoComplete="off" placeholder="UTR or note" data-testid={`${t}-reference`} {...form.register("reference")} />
              </Field>
            </PosPanel>
          </>
        }
        totals={[
          { label: `Settles ${spec.bill}s`, value: formatMoney(totals.allocated), testId: `${t}-allocated` },
          { label: "Kept on account", value: formatMoney(totals.onAccount), testId: `${t}-on-account` },
        ]}
        totalsTestId={`${t}-totals`}
        totalLabel={spec.amountLabel}
        total={formatMoney(moneyOrZero(amount))}
        totalTestId={`${t}-total`}
        note={totals.over ? <span className="text-critical">The {spec.bill}s add up to more than the amount.</span> : undefined}
        problems={countProblems(errors)}
        submitLabel={spec.title}
        submitTestId={`${t}-review-button`}
        saving={saving}
        canSubmit={modes.length > 0 && branches.length > 0}
      >
        {bills.isError || !bills.allowed ? (
          <div className="p-4"><DueBills spec={spec} bills={bills} branchId={branchId} today={today} /></div>
        ) : !rows ? (
          <div className="p-4">{partyId && branchId ? <Skeleton className="h-32" /> : <p className="py-12 text-center text-[13.5px] text-ink-3">Choose the {spec.party} first.</p>}</div>
        ) : rows.length === 0 ? (
          <div className="px-4 py-16 text-center text-[13.5px] text-ink-3" data-testid={`${t}-no-bills`}>
            <p className="font-medium text-ink">Nothing is due here</p>
            <p>The {spec.noun} will be kept on account.</p>
          </div>
        ) : (
          <>
            <LinesTable
              label={`Open ${spec.bill}s`}
              data-testid={`${t}-bills`}
              rowTestId={`${t}-bill`}
              rows={allocations}
              getKey={(a) => a.invoiceId}
              onDone={() => amountInput.current?.focus()}
              columns={[
                {
                  key: "doc",
                  header: spec.bill === "bill" ? "Bill" : "Invoice",
                  cell: (a, i) => (
                    <>
                      <span className="block font-mono">{a.docNo}</span>
                      {errors.allocations?.[i]?.amount && <span role="alert" className="block text-[12px] font-normal text-critical">{errors.allocations[i]?.amount?.message}</span>}
                    </>
                  ),
                },
                {
                  key: "due",
                  header: "Due",
                  cell: (a) => {
                    const bill = rows.find((b) => b.id === a.invoiceId);
                    return (
                      <>
                        <span className="block whitespace-nowrap">{formatDate(bill?.dueDate)}</span>
                        <span className={cn("block text-[12px] whitespace-nowrap", bill && isOverdue(bill, today) ? "text-critical" : "text-ink-3")}>{dueText(bill?.dueDate, today)}</span>
                      </>
                    );
                  },
                },
                { key: "open", header: "Unpaid", numeric: true, cell: (a) => formatMoney(a.open) },
                { key: "pay", header: spec.payLabel, numeric: true, cell: (a, i) => <Input inputMode="decimal" autoComplete="off" aria-label={spec.billInputLabel(a.docNo)} aria-invalid={errors.allocations?.[i]?.amount ? true : undefined} className="w-28" {...form.register(`allocations.${i}.amount`)} /> },
              ]}
            />
            {bills.limit && <p className="px-4 py-2 text-[12px] text-ink-3 sm:px-5">Showing the {bills.limit} oldest open {spec.bill}s.</p>}
          </>
        )}
      </BillingFrame>

      <BillingSetupDialog
        open={choosing}
        started={started}
        title={spec.title}
        changeTitle={spec.party === "supplier" ? "Supplier and branch" : "Customer and branch"}
        description={`Choose the ${spec.party} and check what is due, then enter the amount.`}
        startLabel="Continue"
        onStart={() => void start()}
        onClose={() => {
          if (!started) return onLeave();
          setChoosing(false);
          toAmount();
        }}
        data-testid={`${t}-details`}
        startTestId={`${t}-start`}
      >
        {branches.length === 0 && <SetupNotice need="staff-access">You are not assigned to a branch yet.</SetupNotice>}
        {modes.length === 0 && <SetupNotice need="payment-mode">No payment modes yet, such as Cash or UPI. Add one to record a {spec.noun}.</SetupNotice>}
        {party ? (
          <PickedParty
            label={spec.party === "supplier" ? "Supplier" : "Customer"}
            name={party.name}
            code={party.code}
            testId={`${t}-party`}
            onChange={() => {
              setParty(null);
              setValue("partyId", "");
              setPartyText("");
              setTimeout(() => partyInput.current?.focus(), 0);
            }}
          />
        ) : (
          <SearchPicker
            label={spec.party === "supplier" ? "Supplier" : "Customer"}
            placeholder={`Search a ${spec.party}`}
            testId={`${t}-picker`}
            text={partyText}
            onTextChange={setPartyText}
            hits={parties.rows?.map((p) => ({ id: p.id, title: p.name, code: p.code, detail: p.detail }))}
            searching={parties.isFetching}
            active
            error={parties.isError ? problemMessage(parties.error, `Couldn't load the ${spec.party}s.`) : null}
            emptyText={partyText ? `No active ${spec.party} matches.` : (spec.noParties ?? `No ${spec.party}s to choose yet.`)}
            emptyAdd={spec.party}
            onPick={(id) => {
              const p = parties.rows?.find((x) => x.id === id);
              if (p) pick(p);
            }}
            inputRef={partyInput}
            fieldError={errors.partyId?.message}
            required
          />
        )}
        {branches.length > 1 && (
          <Field label="Branch" required error={errors.branchId?.message}>
            <Controller control={control} name="branchId" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={branches.map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))} placeholder="Choose the branch" />} />
          </Field>
        )}
        {party && <DueBills spec={spec} bills={bills} branchId={branchId} today={today} />}
      </BillingSetupDialog>

      <Dialog open={review !== null} onOpenChange={(o) => !o && !saving && setReview(null)}>
        {review && (
          <DialogContent
            title="Check before you record"
            description={spec.confirm}
            data-testid={`${t}-review`}
            footer={
              <>
                <Button type="button" variant="outline" onClick={() => setReview(null)} disabled={saving}>Back</Button>
                <Button type="button" autoFocus loading={saving} onClick={() => void send(review)} data-testid={`${t}-confirm`}>{spec.title}</Button>
              </>
            }
          >
            <p className="text-[14px] text-ink">
              <strong>{formatMoney(review.amount)}</strong> {spec.party === "supplier" ? "to" : "from"} <strong>{party?.name}</strong> by {mode?.name}, dated {formatDate(review.date)}.
              {review.chequeNo && ` Cheque ${review.chequeNo}, ${review.chequeBank}, ${formatDate(review.chequeDate)}.`}
            </p>
            <ul className="divide-y divide-line text-[13px]">
              {settled.map((a) => (
                <li key={a.invoiceId} className="flex justify-between gap-3 py-1.5"><span className="font-mono text-ink">{a.docNo}</span><span className="tabular-nums text-ink">{formatMoney(a.amount)}</span></li>
              ))}
              <li className="flex justify-between gap-3 py-1.5"><span className="text-ink-3">Kept on account</span><span className="tabular-nums text-ink">{formatMoney(totals.onAccount)}</span></li>
            </ul>
          </DialogContent>
        )}
      </Dialog>

      <ConfirmDialog open={leaving} onOpenChange={setLeaving} title="Leave without recording?" description={`This ${spec.noun} is not recorded. What you typed will be lost.`} confirmLabel="Leave" tone="destructive" onConfirm={onLeave} />
    </>
  );
}
