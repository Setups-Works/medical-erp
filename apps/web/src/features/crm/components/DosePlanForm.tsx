"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { DosePlan } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, DatePicker, Field, Input, Select } from "@marunthagam/ui";
import { dosePlanForm, parseDoseTimes } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";
import { useChangeDosePlan, useCreateDosePlan, useDoseSuggestions } from "../doseQueries";
import { CustomerPick, type PickedCustomer } from "./CustomerPick";

const BY = [{ value: "PATIENT", label: "The patient" }, { value: "GUARDIAN", label: "A parent or guardian (the patient is a child)" }];

/** Set up a reminder with the patient's yes, or change its medicine, times, last day and whether it is on. */
export function DosePlanForm({ plan, onDone }: { plan: DosePlan | null; onDone: () => void }) {
  const create = useCreateDosePlan();
  const change = useChangeDosePlan();
  const [id] = useState(() => crypto.randomUUID());
  const [customer, setCustomer] = useState<PickedCustomer | null>(plan ? { id: plan.partyId ?? "", name: plan.patientName ?? "" } : null);
  const [medicine, setMedicine] = useState(plan?.medicine ?? "");
  const [times, setTimes] = useState((plan?.times ?? []).join(", "));
  const [start, setStart] = useState(plan?.startDate ?? "");
  const [end, setEnd] = useState(plan?.endDate ?? "");
  const [consent, setConsent] = useState(plan !== null);
  const [givenBy, setGivenBy] = useState(plan?.consentGivenBy ?? "PATIENT");
  const [active, setActive] = useState(plan?.active ?? true);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const suggestions = useDoseSuggestions(plan ? "" : (customer?.id ?? ""));
  const submit = () => {
    const check = dosePlanForm.safeParse({ partyId: customer?.id ?? "", medicine, times, startDate: start, endDate: end, consent });
    const found: Record<string, string> = {};
    if (!check.success) check.error.issues.forEach((i) => { found[String(i.path[0])] = found[String(i.path[0])] ?? i.message; });
    if (!plan && !consent) found.consent = "Reminders need the patient's yes. Tick consent once they have agreed.";
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setError(null);
    const ok = () => { toast.success("Saved."); onDone(); };
    const fail = (e: unknown) => setError(problemMessage(e, "Couldn’t save the reminder. Try again."));
    if (plan) change.mutate({ id: plan.id ?? "", version: plan.version ?? 0, body: { medicine: medicine.trim(), times: parseDoseTimes(times), endDate: end, active } }, { onSuccess: ok, onError: fail });
    else create.mutate({ id, partyId: customer?.id ?? "", medicine: medicine.trim(), times: parseDoseTimes(times), startDate: start || undefined, endDate: end, consent, consentGivenBy: givenBy }, { onSuccess: ok, onError: fail });
  };
  return (
    <div className="flex flex-col gap-4" data-testid="dose-form">
      {error && <Callout tone="critical" data-testid="dose-error">{error}</Callout>}
      {plan ? <p className="text-[13.5px] text-ink">{plan.patientName}</p> : <CustomerPick picked={customer} onPick={setCustomer} />}
      {errors.partyId && <p role="alert" className="text-[12.5px] text-critical">{errors.partyId}</p>}
      {(suggestions.data ?? []).length > 0 && (
        <div className="flex flex-wrap gap-1">
          <span className="text-[12.5px] text-ink-3">From their bills:</span>
          {(suggestions.data ?? []).slice(0, 8).map((m) => <Button key={m} size="sm" variant="outline" onClick={() => setMedicine(m)}>{m}</Button>)}
        </div>
      )}
      <Field label="Medicine" error={errors.medicine}><Input value={medicine} onChange={(e) => setMedicine(e.target.value)} data-testid="dose-medicine" /></Field>
      <Field label="Times of day" hint="24-hour, separated by commas, like 08:00, 20:00." error={errors.times}><Input value={times} onChange={(e) => setTimes(e.target.value)} data-testid="dose-times" /></Field>
      {!plan && <Field label="First day" hint="Leave empty for today."><DatePicker value={start} onChange={setStart} /></Field>}
      <Field label="Last day" error={errors.endDate}><DatePicker value={end} onChange={setEnd} data-testid="dose-end" /></Field>
      {plan ? (
        <label className="flex items-center gap-2 text-[13.5px] text-ink-2"><Checkbox checked={active} onChange={(e) => setActive(e.target.checked)} data-testid="dose-active" />Reminders are on</label>
      ) : (
        <>
          <Field label="Who agreed"><Select value={givenBy} onValueChange={setGivenBy} options={BY} /></Field>
          <label className="flex items-start gap-2 text-[13.5px] text-ink-2"><Checkbox checked={consent} onChange={(e) => setConsent(e.target.checked)} data-testid="dose-consent" />They agreed to get reminders about this medicine on WhatsApp, and know they can say stop at any time</label>
          {errors.consent && <p role="alert" className="text-[12.5px] text-critical">{errors.consent}</p>}
        </>
      )}
      <div className="flex gap-2"><Button onClick={submit} loading={create.isPending || change.isPending} data-testid="dose-save">Save</Button><Button variant="ghost" onClick={onDone}>Cancel</Button></div>
    </div>
  );
}
