"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useEffect, useState } from "react";
import { useForm } from "react-hook-form";
import { isApiError, type DocumentMaster } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, Field, Input, Textarea } from "@marunthagam/ui";
import { DOCUMENT_MASTER_FIELDS, documentMasterForm, type DocumentMasterFormInput, type DocumentMasterFormValues, type DocumentMasterKind } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { blankMasterForm, formToRequest, formToUpdateRequest, masterInfo, masterToForm } from "../masters";
import { useCreateDocumentMaster, useUpdateDocumentMaster } from "../queries";

/** Which field each API code belongs to. */
const API_FIELDS = {
  SALES_MASTER_NAME_REQUIRED: "name",
  SALES_MASTER_NAME_INVALID: "name",
  SALES_MASTER_CODE_REQUIRED: "code",
  SALES_MASTER_CODE_INVALID: "code",
  SALES_MASTER_MOBILE_INVALID: "mobile",
  SALES_MASTER_EMAIL_INVALID: "email",
  SALES_MASTER_COMMISSION_INVALID: "commissionPercent",
  SALES_MASTER_GSTIN_INVALID: "gstin",
  SALES_MASTER_PAN_INVALID: "pan",
  SALES_AGENT_CODE_TAKEN: "code",
  SALES_AGENT_NAME_TAKEN: "name",
  SALES_MASTER_BODY_REQUIRED: "body",
  SALES_MASTER_BODY_INVALID: "body",
  SALES_SALESMAN_CODE_TAKEN: "code",
  SALES_PAYMENT_MODE_CODE_TAKEN: "code",
  SALES_SALESMAN_NAME_TAKEN: "name",
  SALES_TRANSPORTER_NAME_TAKEN: "name",
  SALES_TERMS_NAME_TAKEN: "name",
  SALES_NARRATION_NAME_TAKEN: "name",
  SALES_ROUTE_NAME_TAKEN: "name",
  SALES_PAYMENT_MODE_NAME_TAKEN: "name",
} as const;

/**
 * Add or edit one master of any kind (DOC-04). The fields shown are the ones the kind carries; the rules come from
 * @marunthagam/validation and are checked again by the API. Whether a code or name is free is the API's answer, shown under the
 * field. Esc closes the form.
 */
export function DocumentMasterForm({ kind, master, onDone }: { kind: DocumentMasterKind; master?: DocumentMaster; onDone: () => void }) {
  const info = masterInfo(kind);
  const carries = DOCUMENT_MASTER_FIELDS[kind];
  const create = useCreateDocumentMaster(kind);
  const update = useUpdateDocumentMaster(kind);
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<DocumentMasterFormInput, unknown, DocumentMasterFormValues>({ resolver: zodResolver(documentMasterForm(kind)), defaultValues: master ? masterToForm(master) : blankMasterForm() });
  const { errors, isSubmitting } = form.formState;

  // Esc closes the form from anywhere (focus can sit on the Save button or the page after a failed save).
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !e.defaultPrevented) onDone();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [onDone]);

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      if (master) await update.mutateAsync({ id: master.id ?? "", body: formToUpdateRequest(kind, v), version: master.version ?? 0 });
      else await create.mutateAsync(formToRequest(kind, v));
      onDone();
    } catch (e) {
      if (isApiError(e) && e.code === "COMMON_VERSION_CONFLICT") {
        setFormError(`Someone else changed this ${info.noun}. The list has been refreshed; close this form and try again.`);
        return;
      }
      setFormError(applyApiError(e, form.setError, API_FIELDS));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3 rounded-card p-3 shadow-[inset_0_0_0_1px_var(--line)]" data-testid="master-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <div className="grid gap-3 md:grid-cols-2">
        {carries.includes("code") && (
          <Field label="Code" error={errors.code?.message} hint={kind === "payment-modes" ? "1 to 10 letters or digits. Use CASH for cash: only that code goes to your cash ledger, the rest go to the bank." : "1 to 10 letters or digits, for example RV1."} required>
            <Input autoComplete="off" autoFocus maxLength={10} className="font-mono uppercase" data-testid="master-code" {...form.register("code")} />
          </Field>
        )}
        <Field label={info.nameLabel} error={errors.name?.message} hint={info.nameHint} required>
          <Input autoComplete="off" autoFocus={!carries.includes("code")} data-testid="master-name" {...form.register("name")} />
        </Field>
        {carries.includes("mobile") && (
          <Field label="Mobile" error={errors.mobile?.message} hint="10 digits, optional.">
            <Input inputMode="tel" autoComplete="off" data-testid="master-mobile" {...form.register("mobile")} />
          </Field>
        )}
        {carries.includes("email") && (
          <Field label="Email" error={errors.email?.message} hint="Optional.">
            <Input type="email" autoComplete="off" data-testid="master-email" {...form.register("email")} />
          </Field>
        )}
        {carries.includes("commissionPercent") && (
          <Field label="Commission %" error={errors.commissionPercent?.message} hint="0 to 100, up to 2 decimals. Leave empty if none is set.">
            <Input inputMode="decimal" autoComplete="off" className="font-mono" data-testid="master-commission" {...form.register("commissionPercent")} />
          </Field>
        )}
        {carries.includes("gstin") && (
          <Field label="GSTIN" error={errors.gstin?.message} hint="Optional. For example 33AAJCN0778N1ZZ.">
            <Input autoComplete="off" maxLength={15} className="font-mono uppercase" data-testid="master-gstin" {...form.register("gstin")} />
          </Field>
        )}
        {carries.includes("pan") && (
          <Field label="PAN" error={errors.pan?.message} hint="Optional. Needed if tax is deducted from their commission.">
            <Input autoComplete="off" maxLength={10} className="font-mono uppercase" data-testid="master-pan" {...form.register("pan")} />
          </Field>
        )}
      </div>
      {carries.includes("body") && (
        <Field label="Terms" error={errors.body?.message} hint="Up to 2000 characters." required>
          <Textarea rows={6} data-testid="master-body" {...form.register("body")} />
        </Field>
      )}
      {master && (
        <label className="flex min-h-8 cursor-pointer items-start gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
          <Checkbox className="mt-0.5" {...form.register("active")} />
          <span>Active</span>
        </label>
      )}
      <div className="flex items-center justify-end gap-1">
        <Button variant="ghost" size="sm" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" size="sm" loading={isSubmitting} data-testid="master-save">
          Save
        </Button>
      </div>
    </form>
  );
}
