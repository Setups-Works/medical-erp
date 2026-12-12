"use client";

import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import type { CustomerHealth, CustomerHealthStatus } from "@meno/api-client";
import { Button, Callout, Card, Field, Input, Select, Skeleton, Textarea } from "@meno/ui";
import { customerHealthForm, prescriptionAccessPurposes, type CustomerHealthFormValues } from "@meno/validation";
import { FormSheet } from "@/components/FormSheet";
import { usePermissions } from "@/hooks/usePermissions";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useHealthStatus, useSaveHealth, useViewHealth } from "../healthQueries";

const PURPOSE_LABELS: Record<string, string> = { DISPENSING: "Dispensing", CUSTOMER_REQUEST: "Customer request", LEGAL_INSPECTION: "Legal inspection", PHARMACY_AUDIT: "Pharmacy audit", OTHER: "Other" };
const NOT_SAID = "NOT_SAID";

function HealthForm({ customerId, current, genders, onDone }: { customerId: string; current: CustomerHealth; genders: CustomerHealthStatus["genders"]; onDone: () => void }) {
  const save = useSaveHealth(customerId);
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<CustomerHealthFormValues>({
    resolver: zodResolver(customerHealthForm),
    defaultValues: { gender: current.gender ?? NOT_SAID, birthYear: current.birthYear ? String(current.birthYear) : "", allergies: current.allergies ?? "" },
  });
  const { errors, isSubmitting } = form.formState;
  const options = [{ value: NOT_SAID, label: "Not recorded" }, ...(genders ?? []).map((g) => ({ value: g.code ?? "", label: g.label ?? "" }))];

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await save.mutateAsync({
        body: { gender: v.gender === NOT_SAID ? undefined : v.gender, birthYear: v.birthYear ? Number(v.birthYear) : undefined, allergies: v.allergies || undefined },
        version: current.version ?? undefined,
      });
      onDone();
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { COMPLIANCE_GENDER_INVALID: "gender", COMPLIANCE_BIRTH_YEAR_INVALID: "birthYear", COMPLIANCE_ALLERGIES_INVALID: "allergies" }));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate autoComplete="off" className="flex flex-col gap-3" data-testid="health-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <Field label="Gender" error={errors.gender?.message} optional>
        <Controller control={form.control} name="gender" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={options} />} />
      </Field>
      <Field label="Birth year" error={errors.birthYear?.message} optional>
        <Input inputMode="numeric" maxLength={4} data-testid="health-birth-year" {...form.register("birthYear")} />
      </Field>
      <Field label="Allergies" error={errors.allergies?.message} hint="Ask the customer first. Only what the counter needs to know." optional>
        <Textarea maxLength={500} rows={4} data-testid="health-allergies" {...form.register("allergies")} />
      </Field>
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
  if (!canRead) return null;
  const health = view.data;
  const gender = status.data?.genders?.find((g) => g.code === health?.gender)?.label;

  return (
    <Card className="flex flex-col gap-3" data-testid="customer-health">
      <h2 className="text-[13.5px] font-medium text-ink">Health notes</h2>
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
              <dt className="text-[12px] text-ink-3">Birth year</dt>
              <dd className="text-[13.5px] text-ink">{health.birthYear ?? "—"}</dd>
            </div>
            <div className="sm:col-span-2">
              <dt className="text-[12px] text-ink-3">Allergies</dt>
              <dd className="whitespace-pre-wrap break-words text-[13.5px] text-ink">{health.allergies ?? "—"}</dd>
            </div>
          </dl>
          {permissions.has("compliance.patient.manage") && (
            <Button variant="outline" size="sm" className="self-start" onClick={() => setEditing(true)} data-testid="health-edit">
              Edit
            </Button>
          )}
        </>
      ) : (
        <div className="flex flex-col gap-2">
          <p className="text-[13px] text-ink-3">{status.data?.recorded ? "Notes are recorded." : "Nothing recorded yet."} Say why you are looking; this is logged.</p>
          <div className="flex flex-wrap items-center gap-2">
            <Select aria-label="Why you are viewing" className="w-56" value={purpose || undefined} onValueChange={setPurpose} placeholder="Choose a purpose" options={prescriptionAccessPurposes.map((v) => ({ value: v, label: PURPOSE_LABELS[v] ?? v }))} />
            <Button variant="outline" size="sm" disabled={!purpose} loading={view.isPending} onClick={() => view.mutate(purpose as (typeof prescriptionAccessPurposes)[number])} data-testid="health-view">
              View
            </Button>
          </div>
        </div>
      )}
      <FormSheet open={editing} title="Health notes" onClose={() => setEditing(false)}>
        {health && (
          <HealthForm
            customerId={customerId}
            current={health}
            genders={status.data?.genders}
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
