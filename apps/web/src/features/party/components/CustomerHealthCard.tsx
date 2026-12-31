"use client";

import Link from "next/link";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import type { CustomerHealth, CustomerHealthStatus } from "@marunthagam/api-client";
import { Button, Callout, Card, Checkbox, DatePicker, Field, Input, Select, Skeleton, Textarea, formatDate } from "@marunthagam/ui";
import { customerHealthForm, prescriptionAccessPurposes, type CustomerHealthFormValues } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { usePermissions } from "@/hooks/usePermissions";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useHealthStatus, useSaveHealth, useViewHealth, useWithdrawHealthConsent } from "../healthQueries";

const PURPOSE_LABELS: Record<string, string> = { DISPENSING: "Dispensing", CUSTOMER_REQUEST: "Customer request", LEGAL_INSPECTION: "Legal inspection", PHARMACY_AUDIT: "Pharmacy audit", OTHER: "Other" };
const NOT_SAID = "NOT_SAID";

function HealthForm({ customerId, current, status, onDone }: { customerId: string; current: CustomerHealth; status: CustomerHealthStatus; onDone: () => void }) {
  const save = useSaveHealth(customerId);
  const [formError, setFormError] = useState<string | null>(null);
  const alreadyAgreed = Boolean(status.consentRecorded);
  const form = useForm<CustomerHealthFormValues>({
    resolver: zodResolver(customerHealthForm),
    defaultValues: {
      gender: current.gender ?? NOT_SAID,
      birthYear: current.birthYear ? String(current.birthYear) : "",
      birthDate: current.birthDate ?? "",
      allergies: current.allergies ?? "",
      chronicConditions: current.chronicConditions ?? "",
      regularDoctor: current.regularDoctor ?? "",
      abhaNumber: current.abhaNumber ?? "",
      consent: false,
    },
  });
  const { errors, isSubmitting } = form.formState;
  const options = [{ value: NOT_SAID, label: "Not recorded" }, ...(status.genders ?? []).map((g) => ({ value: g.code ?? "", label: g.label ?? "" }))];

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    const any = v.gender !== NOT_SAID || v.birthYear || v.birthDate || v.allergies || v.chronicConditions || v.regularDoctor || v.abhaNumber;
    if (any && !alreadyAgreed && !v.consent) {
      form.setError("consent", { type: "manual", message: "Ask the customer to agree before their details are kept." });
      return;
    }
    try {
      await save.mutateAsync({
        body: {
          gender: v.gender === NOT_SAID ? undefined : v.gender,
          birthYear: v.birthYear && !v.birthDate ? Number(v.birthYear) : undefined,
          birthDate: v.birthDate || undefined,
          allergies: v.allergies || undefined,
          chronicConditions: v.chronicConditions || undefined,
          regularDoctor: v.regularDoctor || undefined,
          abhaNumber: v.abhaNumber || undefined,
          consent: v.consent,
        },
        version: current.version ?? undefined,
      });
      onDone();
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { COMPLIANCE_GENDER_INVALID: "gender", COMPLIANCE_BIRTH_YEAR_INVALID: "birthYear", COMPLIANCE_BIRTH_DATE_INVALID: "birthDate", COMPLIANCE_ALLERGIES_INVALID: "allergies", COMPLIANCE_CONDITIONS_INVALID: "chronicConditions", COMPLIANCE_DOCTOR_INVALID: "regularDoctor", COMPLIANCE_ABHA_INVALID: "abhaNumber", COMPLIANCE_CONSENT_REQUIRED: "consent" }));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate autoComplete="off" className="flex flex-col gap-3" data-testid="health-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <Field label="Gender" error={errors.gender?.message} optional>
        <Controller control={form.control} name="gender" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={options} />} />
      </Field>
      <Field label="Date of birth" error={errors.birthDate?.message} hint="Or just the birth year below." optional>
        <Controller control={form.control} name="birthDate" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} max={new Date().toISOString().slice(0, 10)} />} />
      </Field>
      <Field label="Birth year" error={errors.birthYear?.message} optional>
        <Input inputMode="numeric" maxLength={4} data-testid="health-birth-year" {...form.register("birthYear")} />
      </Field>
      <Field label="Allergies" error={errors.allergies?.message} hint="Ask the customer first. Only what the counter needs to know." optional>
        <Textarea maxLength={500} rows={3} data-testid="health-allergies" {...form.register("allergies")} />
      </Field>
      <Field label="Long-term conditions" error={errors.chronicConditions?.message} optional>
        <Textarea maxLength={500} rows={3} data-testid="health-conditions" {...form.register("chronicConditions")} />
      </Field>
      <Field label="Regular doctor" error={errors.regularDoctor?.message} optional>
        <Input maxLength={120} data-testid="health-doctor" {...form.register("regularDoctor")} />
      </Field>
      <Field label="ABHA number" error={errors.abhaNumber?.message} hint="14 digits. Spaces or hyphens are fine." optional>
        <Input inputMode="numeric" maxLength={20} data-testid="health-abha" {...form.register("abhaNumber")} />
      </Field>
      {alreadyAgreed ? (
        <p className="text-[12.5px] text-ink-3" data-testid="health-consent-done">{`The customer agreed on ${formatDate(status.consentAt ?? "")}.`}</p>
      ) : (
        <div className="flex flex-col gap-1 rounded-tile p-3 shadow-[inset_0_0_0_1px_var(--line)]" data-testid="health-consent">
          <p className="text-[12.5px] text-ink-2">{status.consentText}</p>
          <Controller control={form.control} name="consent" render={({ field }) => (
            <label className="flex items-center gap-2 text-[13px] text-ink">
              <Checkbox checked={field.value} onChange={(e) => field.onChange(e.target.checked)} data-testid="health-consent-box" />
              The customer agrees
            </label>
          )} />
          {errors.consent?.message && <p role="alert" className="text-[12.5px] text-critical">{errors.consent.message}</p>}
        </div>
      )}
      <div className="flex items-center justify-end gap-1">
        <Button variant="ghost" size="sm" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" size="sm" loading={isSubmitting} data-testid="health-save">
          Save
        </Button>
      </div>
    </form>
  );
}

/**
 * A retail customer's health notes. Nothing is shown until the person says why they are looking; that read is logged.
 * The values live only in this card's state and are dropped when it closes.
 */
export function CustomerHealthCard({ customerId }: { customerId: string }) {
  const permissions = usePermissions();
  const canRead = permissions.has("compliance.patient.read");
  const status = useHealthStatus(customerId, canRead);
  const view = useViewHealth(customerId);
  const [purpose, setPurpose] = useState("");
  const [editing, setEditing] = useState(false);
  const withdraw = useWithdrawHealthConsent(customerId);
  if (!canRead) return null;
  const health = view.data;
  const gender = status.data?.genders?.find((g) => g.code === health?.gender)?.label;

  return (
    <Card className="flex flex-col gap-3" data-testid="customer-health">
      <h2 className="text-[13.5px] font-medium text-ink">Patient profile</h2>
      {status.isError || view.isError ? (
        <Callout tone="critical">{problemMessage(status.error ?? view.error, "Couldn't load the health notes.")}</Callout>
      ) : null}
      {status.isPending ? (
        <Skeleton className="h-10" />
      ) : health ? (
        <>
          <dl className="grid gap-x-6 gap-y-3 sm:grid-cols-2" data-testid="health-values">
            <div>
              <dt className="text-[12px] text-ink-3">Gender</dt>
              <dd className="text-[13.5px] text-ink">{gender ?? "—"}</dd>
            </div>
            <div>
              <dt className="text-[12px] text-ink-3">Date of birth</dt>
              <dd className="text-[13.5px] text-ink">{health.birthDate ? formatDate(health.birthDate) : health.birthYear ? `Born ${health.birthYear}` : "—"}</dd>
            </div>
            <div>
              <dt className="text-[12px] text-ink-3">Regular doctor</dt>
              <dd className="break-words text-[13.5px] text-ink">{health.regularDoctor ?? "—"}</dd>
            </div>
            <div>
              <dt className="text-[12px] text-ink-3">ABHA number</dt>
              <dd className="font-mono text-[13.5px] text-ink">{health.abhaNumber ? health.abhaNumber.replace(/^(\d{2})(\d{4})(\d{4})(\d{4})$/, "$1-$2-$3-$4") : "—"}</dd>
            </div>
            <div className="sm:col-span-2">
              <dt className="text-[12px] text-ink-3">Long-term conditions</dt>
              <dd className="whitespace-pre-wrap break-words text-[13.5px] text-ink">{health.chronicConditions ?? "—"}</dd>
            </div>
            <div className="sm:col-span-2">
              <dt className="text-[12px] text-ink-3">Allergies</dt>
              <dd className="whitespace-pre-wrap break-words text-[13.5px] text-ink">{health.allergies ?? "—"}</dd>
            </div>
          </dl>
          {permissions.has("compliance.patient.manage") && (
            <div className="flex flex-wrap gap-2">
              <Button variant="outline" size="sm" onClick={() => setEditing(true)} data-testid="health-edit">
                Edit
              </Button>
              <Button variant="ghost" size="sm" loading={withdraw.isPending} onClick={() => withdraw.mutate(undefined, { onSuccess: () => view.reset() })} data-testid="health-withdraw">
                Customer withdraws consent: erase
              </Button>
            </div>
          )}
        </>
      ) : (
        <div className="flex flex-col gap-2">
          <p className="text-[13px] text-ink-3">{status.data?.recorded ? "Notes are recorded." : "Nothing recorded yet."} Say why you are looking; this is logged.</p>
          {!status.data?.recorded && permissions.has("compliance.patient.manage") && (
            <Button variant="outline" size="sm" className="self-start" onClick={() => setEditing(true)} data-testid="health-record">
              Record the patient profile
            </Button>
          )}
          <div className="flex flex-wrap items-center gap-2">
            <Select aria-label="Why you are viewing" className="w-56" value={purpose || undefined} onValueChange={setPurpose} placeholder="Choose a purpose" options={prescriptionAccessPurposes.map((v) => ({ value: v, label: PURPOSE_LABELS[v] ?? v }))} />
            <Button variant="outline" size="sm" disabled={!purpose} loading={view.isPending} onClick={() => view.mutate(purpose as (typeof prescriptionAccessPurposes)[number])} data-testid="health-view">
              View
            </Button>
            {status.data?.consentRecorded && permissions.has("compliance.prescription.view") && (
              <Link href={`/compliance/patients/detail/?id=${customerId}`} className="text-[13px] underline" data-testid="health-history-link">Prescription history</Link>
            )}
          </div>
        </div>
      )}
      <FormSheet open={editing} title="Patient profile" onClose={() => setEditing(false)}>
        {status.data && (health || !status.data.recorded) && (
          <HealthForm
            customerId={customerId}
            current={health ?? {}}
            status={status.data}
            onDone={() => {
              setEditing(false);
              view.reset();
            }}
          />
        )}
      </FormSheet>
    </Card>
  );
}
