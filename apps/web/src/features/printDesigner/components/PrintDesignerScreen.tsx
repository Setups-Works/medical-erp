"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { PrintDesign } from "@marunthagam/api-client";
import { Button, Callout, Card, Checkbox, Field, Input, ReportPage, Select, Skeleton, Textarea } from "@marunthagam/ui";
import { printDesignForm } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { InvoiceSheet } from "@/features/sales/components/InvoiceSheet";
import { usePrintDesign, usePrintDesignOptions, usePrintLogo, useRemovePrintLogo, useResetPrintDesign, useSavePrintDesign, useUploadPrintLogo } from "../queries";
import { sampleBill } from "../sampleBill";

/**
 * Print designer (/admin/printing/designer, DOC-05): per document, tick the fields a print shows, set the logo and the terms, and choose how many copies a print makes and what each says. The preview is the
 * same bill drawing the reprint page uses, on a made-up bill, so what you see is what prints. Needs sales.printdesign.view; saving, the logo and Reset need .manage.
 */
export function PrintDesignerScreen() {
  const permissions = usePermissions();
  const canView = permissions.has("sales.printdesign.view");
  const options = usePrintDesignOptions(canView);
  const [picked, setPicked] = useState("");
  const docType = picked || options.data?.docTypes?.[0]?.code || "";
  const design = usePrintDesign(docType, canView);
  const header = { eyebrow: "Administration", title: "Print designer", description: "Choose what your printed bills show: fields, logo, terms and copies." };
  if (!permissions.isPending && !canView) {
    return <ReportPage {...header}><Callout tone="warning">You don&rsquo;t have permission to design printed documents. Ask the business owner if you need it.</Callout></ReportPage>;
  }
  const types = options.data?.docTypes ?? [];
  return (
    <ReportPage {...header}>
      <div className="flex flex-col gap-4" data-testid="print-designer">
        {types.length > 1 && <Field label="Document"><Select value={docType} onValueChange={setPicked} options={types.map((t) => ({ value: t.code ?? "", label: t.label ?? "" }))} /></Field>}
        {options.isError || design.isError ? <Callout tone="critical">{problemMessage(options.error ?? design.error, "Couldn’t load the design.")}</Callout> : !options.data || !design.data ? (
          <div className="flex flex-col gap-3" aria-busy="true"><Skeleton className="h-24" /><Skeleton className="h-64" /></div>
        ) : (
          <DesignForm key={`${docType}-${design.data.version ?? "new"}-${design.data.hasLogo}`} docType={docType} design={design.data} options={options.data} canManage={options.data.canManage ?? false} />
        )}
      </div>
    </ReportPage>
  );
}

function DesignForm({ docType, design, options, canManage }: { docType: string; design: PrintDesign; options: NonNullable<ReturnType<typeof usePrintDesignOptions>["data"]>; canManage: boolean }) {
  const type = options.docTypes?.find((t) => t.code === docType);
  const save = useSavePrintDesign();
  const reset = useResetPrintDesign();
  const upload = useUploadPrintLogo();
  const removeLogo = useRemovePrintLogo();
  const [fields, setFields] = useState<string[]>(design.fields ?? []);
  const [terms, setTerms] = useState(design.terms ?? "");
  const [copies, setCopies] = useState(String(design.copies ?? 1));
  const [labels, setLabels] = useState<string[]>(design.copyLabels ?? []);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const logo = usePrintLogo(docType, design.hasLogo ?? false, design.version ?? 0);
  const limits = { maxCopies: options.maxCopies ?? 5, maxLabel: options.maxLabel ?? 40, maxTerms: options.maxTerms ?? 1000 };
  const count = Number(copies) || 1;
  const shownLabels = Array.from({ length: count }, (_, i) => labels[i] ?? "");
  const toggle = (code: string, on: boolean) => setFields((cur) => (on ? [...cur, code] : cur.filter((c) => c !== code)));

  const submit = () => {
    const found: Record<string, string> = {};
    const check = printDesignForm(limits).safeParse({ fields, terms, copies, copyLabels: shownLabels });
    if (!check.success) check.error.issues.forEach((i) => { found[String(i.path[0])] = found[String(i.path[0])] ?? i.message; });
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setError(null);
    save.mutate({ docType, version: design.version ?? undefined, body: { fields, terms: terms.trim() || undefined, copies: count, copyLabels: shownLabels.map((l) => l.trim()) } }, {
      onSuccess: () => toast.success("Design saved."),
      onError: (e) => setError(problemMessage(e, "Couldn’t save the design. Try again.")),
    });
  };
  const chooseLogo = (file: File | undefined) => {
    if (!file) return;
    upload.mutate({ docType, file }, { onSuccess: () => toast.success("Logo saved."), onError: (e) => setError(problemMessage(e, "Couldn’t save the logo. Use a PNG or JPEG image.")) });
  };
  const preview = sampleBill(terms.trim() || undefined, fields, count, shownLabels);

  return (
    <div className="grid gap-4 lg:grid-cols-[minmax(0,26rem)_minmax(0,1fr)]">
      <Card className="flex flex-col gap-4 p-4" data-testid="designer-form">
        {error && <Callout tone="critical" data-testid="designer-error">{error}</Callout>}
        {!design.saved && <Callout tone="info">No design is saved yet, so bills print with the standard layout. Save to make this the design.</Callout>}
        <fieldset className="flex flex-col gap-2" disabled={!canManage}>
          <legend className="mb-1 text-[13px] font-medium text-ink">Show on the bill</legend>
          {(type?.fields ?? []).map((f) => (
            <label key={f.code} className="flex items-center gap-2 text-[13.5px] text-ink-2">
              <Checkbox checked={fields.includes(f.code ?? "")} onChange={(e) => toggle(f.code ?? "", e.target.checked)} data-testid={`field-${f.code}`} />
              {f.label}
            </label>
          ))}
        </fieldset>
        <Field label="Logo" hint={design.saved ? "PNG or JPEG, shown at the top of the bill." : "Save the design first, then add the logo."}>
          <div className="flex flex-wrap items-center gap-2">
            <Input type="file" accept="image/png,image/jpeg" className="sr-only w-px" tabIndex={-1} aria-label="Logo file" id="logo-file" onChange={(e) => { chooseLogo(e.target.files?.[0]); e.target.value = ""; }} disabled={!canManage || !design.saved} data-testid="logo-file" />
            <Button variant="outline" size="sm" loading={upload.isPending} disabled={!canManage || !design.saved} onClick={() => document.getElementById("logo-file")?.click()} data-testid="logo-choose">{design.hasLogo ? "Change logo" : "Add logo"}</Button>
            {design.hasLogo && canManage && <Button variant="ghost" size="sm" loading={removeLogo.isPending} onClick={() => removeLogo.mutate(docType, { onSuccess: () => toast.success("Logo removed."), onError: (e) => setError(problemMessage(e, "Couldn’t remove the logo.")) })} data-testid="logo-remove">Remove logo</Button>}
          </div>
        </Field>
        <Field label="Terms and conditions" optional error={errors.terms} hint="Replaces the terms in Settings on this document. Leave empty to use the Settings terms."><Textarea rows={4} maxLength={limits.maxTerms} value={terms} onChange={(e) => setTerms(e.target.value)} disabled={!canManage} data-testid="designer-terms" /></Field>
        <Field label="Copies per print" error={errors.copies} required>
          <Select value={copies} onValueChange={(v) => setCopies(v)} disabled={!canManage} options={Array.from({ length: limits.maxCopies }, (_, i) => ({ value: String(i + 1), label: String(i + 1) }))} data-testid="designer-copies" />
        </Field>
        {shownLabels.map((label, i) => (
          <Field key={i} label={`Copy ${i + 1} says`} error={i === 0 ? errors.copyLabels : undefined} required>
            <Input value={label} maxLength={limits.maxLabel} onChange={(e) => setLabels(shownLabels.map((l, j) => (j === i ? e.target.value : l)))} disabled={!canManage} data-testid={`designer-label-${i}`} />
          </Field>
        ))}
        {canManage && (
          <div className="flex flex-wrap justify-end gap-2">
            {design.saved && <Button variant="ghost" loading={reset.isPending} onClick={() => reset.mutate(docType, { onSuccess: () => toast.success("Back to the standard design."), onError: (e) => setError(problemMessage(e, "Couldn’t reset.")) })} data-testid="designer-reset">Back to standard</Button>}
            <Button onClick={submit} loading={save.isPending} data-testid="designer-save">Save design</Button>
          </div>
        )}
      </Card>
      <div className="min-w-0" data-testid="designer-preview">
        <p className="mb-2 text-[12.5px] text-ink-3">Preview on a made-up bill. The reprint page draws real bills the same way.</p>
        <div className="overflow-x-auto"><InvoiceSheet view={preview} template="A4" copy={null} token={null} logoUrl={logo.data ?? null} copyLabel={count > 1 ? shownLabels[0] || null : null} /></div>
      </div>
    </div>
  );
}
