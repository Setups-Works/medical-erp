"use client";

import { useRef, useState } from "react";
import { Controller, useForm, useWatch } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { Button, Callout, Card, Checkbox, Field, Input, Select, Skeleton } from "@marunthagam/ui";
import { partyTaxForm, type PartyTaxFormValues } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useSetTax, useTax, useUdyamCertificate } from "../taxQueries";

const NONE = "none";
const API_FIELDS = {
  PARTY_PAN_INVALID: "pan",
  PARTY_PAN_GSTIN_MISMATCH: "pan",
  PARTY_TDS_SECTION_REQUIRED: "tdsSection",
  PARTY_MSME_CATEGORY_INVALID: "msmeCategory",
  PARTY_UDYAM_INVALID: "udyamNo",
  PARTY_MSME_AGREEMENT_INVALID: "msmeAgreementDays",
} as const;

/**
 * Income-tax details (PTY-22: PAN, related party, TDS) and, for a supplier, MSME details (PTY-23: category, Udyam number,
 * agreed payment days). Shown on a supplier's and a customer's page; changing needs party.tax.manage.
 */
export function PartyTaxCard({ id, supplier }: { id: string; supplier: boolean }) {
  const permissions = usePermissions();
  const tax = useTax(id);
  const set = useSetTax(id);
  const certificate = useUdyamCertificate(id);
  const fileInput = useRef<HTMLInputElement>(null);
  const [editing, setEditing] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const d = tax.data;
  const form = useForm<PartyTaxFormValues>({
    resolver: zodResolver(partyTaxForm),
    values: { pan: d?.pan ?? "", relatedParty: d?.relatedParty ?? false, tdsApplicable: d?.tdsApplicable ?? false, tdsSection: d?.tdsSection ?? "", msmeCategory: d?.msmeCategory ?? "", udyamNo: d?.udyamNo ?? "", msmeAgreementDays: d?.msmeAgreementDays ? String(d.msmeAgreementDays) : "" },
  });
  const { errors } = form.formState;
  const tds = useWatch({ control: form.control, name: "tdsApplicable" });
  const category = useWatch({ control: form.control, name: "msmeCategory" });
  if (tax.isPending) return <Skeleton className="h-24" />;
  if (tax.isError || !d) return <Callout tone="critical">{problemMessage(tax.error, "Couldn't load the tax details.")}</Callout>;

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await set.mutateAsync({
        version: d.version ?? 0,
        body: { pan: v.pan || undefined, relatedParty: v.relatedParty, tdsApplicable: v.tdsApplicable, tdsSection: v.tdsApplicable ? v.tdsSection : undefined, msmeCategory: v.msmeCategory || undefined, udyamNo: v.udyamNo || undefined, msmeAgreementDays: v.msmeAgreementDays ? Number(v.msmeAgreementDays) : undefined },
      });
      setEditing(false);
    } catch (e) {
      setFormError(applyApiError(e, form.setError, API_FIELDS));
    }
  });
  const label = (items: { code?: string; label?: string }[] | undefined, code?: string) => items?.find((i) => i.code === code)?.label ?? code;
  const sizes = ["MICRO", "SMALL", "MEDIUM"];

  return (
    <Card className="flex flex-col gap-3" data-testid="party-tax">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-[13.5px] font-medium text-ink">{supplier ? "Income-tax and MSME" : "Income-tax"}</h2>
        {permissions.has("party.tax.manage") && !editing && <Button variant="outline" size="sm" onClick={() => setEditing(true)} data-testid="tax-edit">Change</Button>}
      </div>
      {editing ? (
        <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3" data-testid="tax-form">
          {formError && <Callout tone="critical">{formError}</Callout>}
          <Field label="PAN" error={errors.pan?.message} optional hint={d.gstin ? "Must match characters 3 to 12 of the GSTIN." : undefined}>
            <Input maxLength={10} className="font-mono uppercase" data-testid="tax-pan" {...form.register("pan")} />
          </Field>
          <label className="flex min-h-8 cursor-pointer items-start gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
            <Checkbox className="mt-0.5" data-testid="tax-related" {...form.register("relatedParty")} />
            <span>Related party (an owner, director or relative)</span>
          </label>
          <label className="flex min-h-8 cursor-pointer items-start gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
            <Checkbox className="mt-0.5" data-testid="tax-tds" {...form.register("tdsApplicable")} />
            <span>Tax is deducted at source (TDS)</span>
          </label>
          {tds && (
            <Field label="TDS section" error={errors.tdsSection?.message}>
              <Controller control={form.control} name="tdsSection" render={({ field }) => <Select ref={field.ref} value={field.value || NONE} onValueChange={(v) => field.onChange(v === NONE ? "" : v)} options={[{ value: NONE, label: "Choose a section" }, ...(d.tdsSections ?? []).map((s) => ({ value: s.code ?? "", label: s.label ?? "" }))]} data-testid="tax-section" />} />
            </Field>
          )}
          {supplier && (
            <>
              <Field label="MSME category" error={errors.msmeCategory?.message} optional>
                <Controller control={form.control} name="msmeCategory" render={({ field }) => <Select ref={field.ref} value={field.value || NONE} onValueChange={(v) => field.onChange(v === NONE ? "" : v)} options={[{ value: NONE, label: "Not recorded" }, ...(d.msmeCategories ?? []).map((s) => ({ value: s.code ?? "", label: s.label ?? "" }))]} data-testid="tax-msme" />} />
              </Field>
              {sizes.includes(category) && (
                <Field label="Udyam number" error={errors.udyamNo?.message} optional>
                  <Input maxLength={30} className="font-mono uppercase" placeholder="UDYAM-TN-00-0000001" data-testid="tax-udyam" {...form.register("udyamNo")} />
                </Field>
              )}
              {(category === "MICRO" || category === "SMALL") && (
                <Field label="Agreed payment days" error={errors.msmeAgreementDays?.message} optional hint={`A written agreement allows up to ${d.msmeMaxDays ?? 45} days; without one the limit is shorter.`}>
                  <Input inputMode="numeric" maxLength={2} data-testid="tax-agreement" {...form.register("msmeAgreementDays")} />
                </Field>
              )}
            </>
          )}
          <div className="flex gap-2">
            <Button type="submit" size="sm" loading={set.isPending} data-testid="tax-save">Save</Button>
            <Button type="button" variant="ghost" size="sm" onClick={() => setEditing(false)}>Cancel</Button>
          </div>
        </form>
      ) : (
        <dl className="grid gap-x-6 gap-y-1 text-[13.5px] sm:grid-cols-2" data-testid="tax-summary">
          <div><dt className="text-[12px] text-ink-3">PAN</dt><dd className="font-mono">{d.pan ?? "Not recorded"}</dd></div>
          <div><dt className="text-[12px] text-ink-3">Related party</dt><dd>{d.relatedParty ? "Yes" : "No"}</dd></div>
          <div><dt className="text-[12px] text-ink-3">TDS</dt><dd>{d.tdsApplicable ? label(d.tdsSections, d.tdsSection) : "Not deducted"}</dd></div>
          {supplier && (
            <>
              <div><dt className="text-[12px] text-ink-3">MSME</dt><dd>{d.msmeCategory ? label(d.msmeCategories, d.msmeCategory) : "Not recorded"}</dd></div>
              {d.udyamNo && <div><dt className="text-[12px] text-ink-3">Udyam number</dt><dd className="font-mono">{d.udyamNo}</dd></div>}
              {d.udyamNo && (
                <div className="sm:col-span-2" data-testid="udyam-certificate">
                  <dt className="text-[12px] text-ink-3">Udyam certificate</dt>
                  <dd className="flex flex-wrap items-center gap-2">
                    {d.hasUdyamCertificate ? <Button variant="outline" size="sm" loading={certificate.download.isPending} onClick={() => certificate.download.mutate()} data-testid="udyam-download">Download</Button> : <span className="text-ink-3">Not uploaded</span>}
                    {permissions.has("party.tax.manage") && (
                      <>
                        <Input ref={fileInput} type="file" accept=".pdf,.jpg,.jpeg,.png" className="sr-only w-px" tabIndex={-1} aria-label="Udyam certificate" data-testid="udyam-input"
                          onChange={(e) => { const f = e.target.files?.[0]; if (f) certificate.upload.mutate(f); e.target.value = ""; }} />
                        <Button variant="ghost" size="sm" loading={certificate.upload.isPending} onClick={() => fileInput.current?.click()}>{d.hasUdyamCertificate ? "Replace" : "Upload"}</Button>
                        {d.hasUdyamCertificate && <Button variant="ghost" size="sm" loading={certificate.remove.isPending} onClick={() => certificate.remove.mutate()} data-testid="udyam-remove">Remove</Button>}
                      </>
                    )}
                    {(certificate.upload.error ?? certificate.remove.error ?? certificate.download.error) && <span role="alert" className="text-[12.5px] text-critical">{problemMessage(certificate.upload.error ?? certificate.remove.error ?? certificate.download.error, "Couldn't handle the certificate.")}</span>}
                  </dd>
                </div>
              )}
              {d.msmeAgreementDays && <div><dt className="text-[12px] text-ink-3">Agreed payment days</dt><dd>{d.msmeAgreementDays}</dd></div>}
            </>
          )}
        </dl>
      )}
    </Card>
  );
}
