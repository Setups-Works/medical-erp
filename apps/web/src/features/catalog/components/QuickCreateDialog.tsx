"use client";

import { useState } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { Button, Callout, Checkbox, Dialog, DialogContent, Field, Input } from "@marunthagam/ui";
import { keys } from "@/lib/query/keys";
import { problemMessage } from "@/lib/problem";
import { useCreateCategory, useCreateStorageCondition, useCreateUnit } from "../queries";
import { KIND_CATEGORY, KIND_THERAPEUTIC_CLASS } from "../utils";

/** What can be created without leaving Add medicine; each one uses the same API as its own master page. */
export type QuickKind = "category" | "therapeuticClass" | "storage" | "unit";

const FORM_ID = "quick-create-form";
const TITLES: Record<QuickKind, string> = { category: "Add a category", therapeuticClass: "Add a therapeutic class", storage: "Add a storage condition", unit: "Add a unit" };
const UNIT_CODE = /^[A-Za-z0-9]{1,10}$/;
const TEMPERATURE = /^-?\d{1,3}(\.\d)?$/;

type Props = {
  kind: QuickKind;
  onClose: () => void;
  /** The new row's id, so the form can pick it at once. */
  onCreated: (id: string) => void;
};

/**
 * A small "add new" dialog opened from a dropdown on Add medicine, so a missing category, therapeutic class, storage
 * condition or unit is created on this page with the master's own endpoint (the API still checks permission, limits and
 * duplicates). The form's lists reload and the new row is chosen. Render it only while open.
 */
export function QuickCreateDialog({ kind, onClose, onCreated }: Props) {
  const qc = useQueryClient();
  const createCategory = useCreateCategory();
  const createStorage = useCreateStorageCondition();
  const createUnit = useCreateUnit();
  const [name, setName] = useState("");
  const [code, setCode] = useState("");
  const [minTemp, setMinTemp] = useState("");
  const [maxTemp, setMaxTemp] = useState("");
  const [flag, setFlag] = useState(false); // cold chain (storage) or "allows decimals" (unit)
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [formError, setFormError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const check = () => {
    const e: Record<string, string> = {};
    const n = name.trim();
    if (!n) e.name = "Enter a name.";
    else if (n.length > (kind === "unit" ? 200 : 100)) e.name = `Use at most ${kind === "unit" ? 200 : 100} characters.`;
    if (kind === "unit" && !UNIT_CODE.test(code.trim())) e.code = "Use 1 to 10 letters or digits.";
    if (kind === "storage") {
      if (minTemp.trim() && !TEMPERATURE.test(minTemp.trim())) e.minTemp = "A temperature like 2 or 25.5.";
      if (maxTemp.trim() && !TEMPERATURE.test(maxTemp.trim())) e.maxTemp = "A temperature like 8 or 25.5.";
    }
    setErrors(e);
    return Object.keys(e).length === 0;
  };

  const save = async (ev?: React.BaseSyntheticEvent) => {
    ev?.preventDefault();
    ev?.stopPropagation(); // the dialog sits inside the Add medicine form: never submit that one
    setFormError(null);
    if (!check()) return;
    setBusy(true);
    try {
      const n = name.trim();
      let id: string | undefined;
      if (kind === "category" || kind === "therapeuticClass") {
        id = (await createCategory.mutateAsync({ kind: kind === "category" ? KIND_CATEGORY : KIND_THERAPEUTIC_CLASS, name: n })).id;
      } else if (kind === "storage") {
        id = (await createStorage.mutateAsync({ name: n, minTempC: minTemp.trim() ? Number(minTemp) : undefined, maxTempC: maxTemp.trim() ? Number(maxTemp) : undefined, coldChain: flag })).id;
      } else {
        id = (await createUnit.mutateAsync({ code: code.trim().toUpperCase(), name: n, allowsDecimal: flag })).id;
      }
      await qc.invalidateQueries({ queryKey: keys.catalog.addOptions });
      if (id) onCreated(id);
      onClose();
    } catch (e) {
      setFormError(problemMessage(e, "Couldn't add it. Try again."));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Dialog open onOpenChange={(o) => !o && !busy && onClose()}>
      <DialogContent
        title={TITLES[kind]}
        description="It is added to the master list and chosen here. Edit it later on its own page."
        footer={
          <>
            <Button variant="outline" onClick={onClose} disabled={busy}>Cancel</Button>
            <Button type="submit" form={FORM_ID} loading={busy} data-testid="quick-create-save">Add</Button>
          </>
        }
        data-testid="quick-create-dialog"
        onOpenAutoFocus={(e) => {
          e.preventDefault();
          (e.currentTarget as HTMLElement).querySelector<HTMLElement>(`#${FORM_ID} input`)?.focus();
        }}
      >
        <form id={FORM_ID} onSubmit={save} noValidate className="flex flex-col gap-4">
          {formError && <Callout tone="critical">{formError}</Callout>}
          {kind === "unit" && (
            <Field label="Code" error={errors.code} hint="Short, for example STRIP or BTL." required>
              <Input autoComplete="off" className="font-mono" value={code} onChange={(e) => setCode(e.target.value)} data-testid="quick-create-code" />
            </Field>
          )}
          <Field label="Name" error={errors.name} required>
            <Input autoComplete="off" value={name} onChange={(e) => setName(e.target.value)} data-testid="quick-create-name" />
          </Field>
          {kind === "storage" && (
            <div className="grid gap-4 sm:grid-cols-2">
              <Field label="Lowest °C" error={errors.minTemp} optional>
                <Input inputMode="decimal" autoComplete="off" className="font-mono" value={minTemp} onChange={(e) => setMinTemp(e.target.value)} />
              </Field>
              <Field label="Highest °C" error={errors.maxTemp} optional>
                <Input inputMode="decimal" autoComplete="off" className="font-mono" value={maxTemp} onChange={(e) => setMaxTemp(e.target.value)} />
              </Field>
            </div>
          )}
          {(kind === "storage" || kind === "unit") && (
            <label className="flex min-h-8 cursor-pointer items-center gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
              <Checkbox checked={flag} onChange={(e) => setFlag(e.target.checked)} />
              {kind === "storage" ? "Cold chain (keep refrigerated)" : "Allows decimals (for example 0.5 ml)"}
            </label>
          )}
        </form>
      </DialogContent>
    </Dialog>
  );
}
