"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useEffect, useMemo, useState } from "react";
import { Controller, useForm, type FieldValues, type Path, type UseFormSetError } from "react-hook-form";
import { isApiError, type FirmOptions, type FirmView, type GstinView } from "@marunthagam/api-client";
import { Button, Callout, DatePicker, Field, FieldGroup, Icon, Input, Select } from "@marunthagam/ui";
import { firmEditForm, firmNewForm } from "@marunthagam/validation";
import { useGstinLookup } from "@/features/onboarding/queries";
import { applyGstin, gstStatusTone } from "@/features/onboarding/utils";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useCreateFirm, useUpdateFirm } from "../queries";
import { firmToForm, formToFirmRequest, emptyFirmForm, type FirmFormValues } from "../utils";

/** API errors that belong to one field (the request nests the company under "firm"). */
const API_FIELDS = {
  TENANCY_FIRM_GSTIN_TAKEN: "gstin",
  TENANCY_GSTIN_INVALID: "gstin",
  TENANCY_GSTIN_REQUIRED: "gstin",
  TENANCY_GSTIN_NOT_ALLOWED: "gstin",
  TENANCY_GSTIN_STATE_MISMATCH: "stateCode",
  TENANCY_PAN_GSTIN_MISMATCH: "pan",
  TENANCY_STATE_UNKNOWN: "stateCode",
  TENANCY_FY_START_INVALID: "financialYearStart",
  TENANCY_BOOKS_START_OUTSIDE_FY: "booksStartDate",
} as const;

/** Server field paths are "firm.legalName"; the form's are flat. */
const flat = <T extends FieldValues>(setError: UseFormSetError<T>): UseFormSetError<T> => ((name: Path<T>, error: Parameters<UseFormSetError<T>>[1], opts?: Parameters<UseFormSetError<T>>[2]) =>
  setError(String(name).replace(/^firm\./, "") as Path<T>, error, opts)) as UseFormSetError<T>;

/** The first financial year start the form suggests: the 1st of the configured month, this year or last. */
function suggestedYearStart(month: number): string {
  const now = new Date();
  const year = now.getMonth() + 1 >= month ? now.getFullYear() : now.getFullYear() - 1;
  return `${year}-${String(month).padStart(2, "0")}-01`;
}

/**
 * Add or edit one firm. The registration (type, GSTIN, PAN, state) of the main firm and of any firm that has a GSTIN is
 * shown but fixed: a different registration is a different firm. A new firm also starts its books (financial year and
 * books start date). Whether a GSTIN is already used is the API's answer. Esc closes the form.
 */
export function FirmForm({ firm, options, onDone }: { firm?: FirmView; options: FirmOptions; onDone: () => void }) {
  const create = useCreateFirm();
  const update = useUpdateFirm();
  const [formError, setFormError] = useState<string | null>(null);
  const lookup = useGstinLookup();
  const [fetched, setFetched] = useState<GstinView | null>(null);
  const startMonth = options.financialYearStartMonth ?? 4;
  const schema = useMemo(() => (firm ? firmEditForm : firmNewForm(startMonth)), [firm, startMonth]);
  const form = useForm<FirmFormValues>({
    resolver: zodResolver(schema) as never,
    defaultValues: firm ? firmToForm(firm) : { ...emptyFirmForm, financialYearStart: suggestedYearStart(startMonth), booksStartDate: suggestedYearStart(startMonth) },
  });
  const { errors, isSubmitting } = form.formState;
  const locked = firm?.registrationLocked === true;
  const registrationType = form.watch("registrationType");
  const needsGstin = options.registrationTypes?.find((t) => t.code === registrationType)?.gstinRequired ?? true;

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !e.defaultPrevented && !document.querySelector("[role=listbox]")) onDone();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [onDone]);

  const tone = fetched ? gstStatusTone(fetched.status) : null;

  /** GSTIN Fetch (PTY-15), as in onboarding: replaces only the fields the GST portal knows. */
  const onFetch = async () => {
    const value = form.getValues("gstin").trim().toUpperCase();
    if (!value) {
      form.setError("gstin", { type: "manual", message: "Enter the GSTIN to fetch details." });
      return;
    }
    if (!(await form.trigger("gstin"))) return;
    try {
      const g = await lookup.mutateAsync(value);
      const current = form.getValues();
      const codes = (options.registrationTypes ?? []).map((t) => t.code ?? "");
      form.reset({ ...current, ...(applyGstin({ ...current, gstin: value }, g, codes).values as Partial<FirmFormValues>) }, { keepDefaultValues: true });
      form.clearErrors();
      setFetched(g);
    } catch {
      setFetched(null); // the message comes from lookup.error below
    }
  };
  const lookupMessage = (() => {
    if (!lookup.isError) return null;
    const code = isApiError(lookup.error) ? lookup.error.code : "";
    if (code === "PARTY_GSTIN_SERVICE_UNAVAILABLE") return "Couldn't verify now. Enter the details by hand; you can save without it.";
    if (code === "PARTY_GSTIN_NOT_FOUND") return "The GST portal doesn't know this GSTIN. Check it on the GST certificate.";
    return problemMessage(lookup.error, "Couldn't fetch the GSTIN details.");
  })();

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    if (tone === "blocked" && needsGstin) {
      setFormError("This GSTIN is cancelled on the GST portal. Use an active GSTIN.");
      return;
    }
    // A registration type that needs no GSTIN sends none, even if one was typed before the type changed.
    const body = formToFirmRequest(needsGstin ? v : { ...v, gstin: "" });
    try {
      if (firm) await update.mutateAsync({ id: firm.id ?? "", body, version: firm.version ?? 0 });
      else await create.mutateAsync({ firm: body, financialYearStart: v.financialYearStart, booksStartDate: v.booksStartDate });
      onDone();
    } catch (e) {
      if (isApiError(e) && e.code === "COMMON_VERSION_CONFLICT") {
        setFormError("Someone else changed this firm. The list has been refreshed; close this form and try again.");
        return;
      }
      setFormError(applyApiError(e, flat(form.setError), API_FIELDS));
    }
  });

  const types = (options.registrationTypes ?? []).map((t) => ({ value: t.code ?? "", label: t.label ?? "" }));
  const states = (options.states ?? []).map((s) => ({ value: s.code ?? "", label: `${s.code} - ${s.name}` }));
  const editions = (options.editions ?? []).map((e) => ({ value: e.code ?? "", label: e.label ?? "" }));
  const nameLocked = firm?.primary === true;

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-5" data-testid="firm-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      {locked && (
        <p className="flex items-start gap-2 text-[12.5px] text-ink-3" data-testid="firm-locked-hint">
          <Icon name="lock" className="mt-0.5 text-ink-4" />
          {firm?.primary ? "The main firm's registration and legal name are changed under Company profile." : "A firm's GSTIN registration can't change. Add a new firm for a new registration."}
        </p>
      )}
      <FieldGroup title="Registration">
        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="GST registration" error={errors.registrationType?.message} required>
            <Controller control={form.control} name="registrationType" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={types} placeholder="Choose the type" disabled={locked} />} />
          </Field>
          <Field label="Edition" error={errors.edition?.message} hint="Which kind of billing this firm does." required>
            <Controller control={form.control} name="edition" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={editions} placeholder="Choose the edition" />} />
          </Field>
        </div>
        {needsGstin && (
          <Field label="GSTIN" error={errors.gstin?.message} hint="15 characters, for example 33AAJCN0778N1ZZ." required>
            <Input
              className="font-mono uppercase"
              maxLength={15}
              autoComplete="off"
              readOnly={locked}
              {...form.register("gstin", { setValueAs: (v: string) => v.toUpperCase() })}
              suffix={
                locked ? undefined : (
                  <Button size="sm" variant="outline" onClick={onFetch} loading={lookup.isPending} data-testid="gstin-fetch">
                    Fetch
                  </Button>
                )
              }
            />
          </Field>
        )}
        {needsGstin && lookupMessage && <Callout tone="warning">{lookupMessage}</Callout>}
        {needsGstin && fetched && tone === "blocked" && <Callout tone="critical" title="GSTIN cancelled">The GST portal shows this GSTIN as cancelled{fetched.cancelledOn ? ` on ${fetched.cancelledOn}` : ""}. It can&rsquo;t be used for billing.</Callout>}
        {needsGstin && fetched && tone === "warning" && <Callout tone="warning" title="GSTIN suspended">You can save, but check the status with your tax consultant before billing.</Callout>}
        {needsGstin && fetched && tone === "ok" && <Callout tone="success">Details filled from the GST portal. Check them before saving.</Callout>}
        <Field label="Legal name" error={errors.legalName?.message} hint="Exactly as on the GST registration." required>
          <Input autoComplete="off" readOnly={nameLocked} {...form.register("legalName")} />
        </Field>
        <Field label="Trade name" error={errors.tradeName?.message} hint="Printed on bills." optional>
          <Input autoComplete="off" {...form.register("tradeName")} />
        </Field>
        <Field label="PAN" error={errors.pan?.message} hint={needsGstin ? "Characters 3–12 of the GSTIN." : undefined} required>
          <Input className="font-mono uppercase sm:max-w-[220px]" maxLength={10} autoComplete="off" readOnly={locked} {...form.register("pan", { setValueAs: (v: string) => v.toUpperCase() })} />
        </Field>
      </FieldGroup>

      <FieldGroup title="Address">
        <Field label="Address line 1" error={errors.addressLine1?.message} required>
          <Input autoComplete="off" {...form.register("addressLine1")} />
        </Field>
        <Field label="Address line 2" error={errors.addressLine2?.message} optional>
          <Input autoComplete="off" {...form.register("addressLine2")} />
        </Field>
        <div className="grid gap-4 sm:grid-cols-3">
          <Field label="PIN code" error={errors.pin?.message} required>
            <Input inputMode="numeric" maxLength={6} className="font-mono" {...form.register("pin")} />
          </Field>
          <Field label="City" error={errors.city?.message} required>
            <Input {...form.register("city")} />
          </Field>
          <Field label="District" error={errors.district?.message} optional>
            <Input {...form.register("district")} />
          </Field>
        </div>
        <Field label="State" error={errors.stateCode?.message} hint={firm && firm.branchCount ? "Fixed while the firm has branches." : undefined} required>
          <Controller control={form.control} name="stateCode" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={states} placeholder="Choose the state" disabled={locked} />} />
        </Field>
      </FieldGroup>

      <FieldGroup title="Contact on bills" description="Optional. Shown on printed bills.">
        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="Phone" error={errors.phone?.message} optional>
            <Input prefix="+91" type="tel" inputMode="numeric" {...form.register("phone")} />
          </Field>
          <Field label="Email" error={errors.email?.message} optional>
            <Input type="email" inputMode="email" {...form.register("email")} />
          </Field>
        </div>
      </FieldGroup>

      {!firm && (
        <FieldGroup title="Books" description="Each firm keeps its own books and number series.">
          <div className="grid gap-4 sm:grid-cols-2">
            <Field label="Financial year starts" error={errors.financialYearStart?.message} required>
              <Controller control={form.control} name="financialYearStart" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} />} />
            </Field>
            <Field label="Books start on" error={errors.booksStartDate?.message} hint="Inside that financial year." required>
              <Controller control={form.control} name="booksStartDate" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} />} />
            </Field>
          </div>
        </FieldGroup>
      )}

      <div className="flex items-center justify-end gap-1">
        <Button variant="ghost" size="sm" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" size="sm" loading={isSubmitting}>
          {firm ? "Save" : "Add firm"}
        </Button>
      </div>
    </form>
  );
}
