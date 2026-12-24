"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useEffect, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { isApiError, type ReorderLevel } from "@marunthagam/api-client";
import { Button, Callout, Field, Icon, Input, Select } from "@marunthagam/ui";
import { reorderLevelForm, type ReorderLevelForm as LevelFormInput, type ReorderLevelValues } from "@marunthagam/validation";
import { useItems } from "@/features/catalog/queries";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { applyApiError } from "@/lib/problem";
import { useSaveReorderLevel } from "../queries";
import { REORDER_API_FIELDS, emptyLevelForm, levelToForm, qtyOrUndefined, type BranchChoice } from "../utils";

const CONFLICT = "Someone else changed this level just now. Reload to see their values, then save again.";
const ALREADY_SET = "This medicine already has a reorder level at this branch. Change it from the Reorder levels list.";

/**
 * Set the reorder level of one medicine at one branch (create), or change one (edit: medicine and branch are fixed, the
 * level's version is the If-Match). Minimum is required, maximum and reorder quantity are optional. Zod mirrors the API
 * (max not below min, reorder quantity above 0); the API's own refusals show under the box they belong to. A 409 offers
 * Reload, which puts the latest values from the list into the boxes. Esc closes the form.
 */
export function ReorderLevelForm({ level, branches, branchesNote, onDone }: { level?: ReorderLevel; branches: readonly BranchChoice[]; branchesNote?: string; onDone: () => void }) {
  const save = useSaveReorderLevel();
  const [formError, setFormError] = useState<string | null>(null);
  const [conflict, setConflict] = useState(false);
  const [search, setSearch] = useState("");
  const [picked, setPicked] = useState<{ id: string; name: string } | null>(level?.itemId ? { id: level.itemId, name: level.itemName ?? "" } : null);
  const q = searchTerm(useDebouncedValue(search));
  const results = useItems({ q, status: "ACTIVE" }, 0);
  const form = useForm<LevelFormInput, unknown, ReorderLevelValues>({
    resolver: zodResolver(reorderLevelForm),
    defaultValues: level ? levelToForm(level) : { ...emptyLevelForm, branchId: branches.length === 1 ? (branches[0]?.id ?? "") : "" },
  });
  const { errors, isSubmitting } = form.formState;

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !e.defaultPrevented) onDone();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [onDone]);

  const pick = (id: string, name: string) => {
    setPicked({ id, name });
    form.setValue("itemId", id, { shouldValidate: true });
  };

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    setConflict(false);
    try {
      await save.mutateAsync({ itemId: v.itemId, body: { branchId: v.branchId, minQty: v.minQty, maxQty: qtyOrUndefined(v.maxQty), reorderQty: qtyOrUndefined(v.reorderQty) }, version: level?.version });
      onDone();
    } catch (e) {
      if (isApiError(e) && e.code === "COMMON_VERSION_CONFLICT") {
        setConflict(true);
        setFormError(CONFLICT);
      } else if (isApiError(e) && e.code === "COMMON_PRECONDITION_REQUIRED" && !level) setFormError(ALREADY_SET);
      else setFormError(applyApiError(e, form.setError, REORDER_API_FIELDS));
    }
  });

  const reload = () => {
    if (level) form.reset(levelToForm(level));
    setConflict(false);
    setFormError(null);
  };

  const list = q && !picked ? (results.data?.items ?? []) : [];
  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3" data-testid="level-form">
      {formError && (
        <Callout
          tone="critical"
          action={
            conflict ? (
              <Button type="button" variant="outline" size="sm" onClick={reload} data-testid="level-reload">
                Reload
              </Button>
            ) : undefined
          }
        >
          {formError}
        </Callout>
      )}
      <Field label="Medicine" error={errors.itemId?.message} required>
        {picked ? (
          <div className="flex h-9 items-center justify-between gap-2 rounded-ctl px-3 text-[13.5px] shadow-[inset_0_0_0_1px_var(--line)]" data-testid="level-item">
            <span className="truncate">{picked.name}</span>
            {!level && (
              <Button
                type="button"
                variant="ghost"
                size="sm"
                onClick={() => {
                  setPicked(null);
                  form.setValue("itemId", "");
                }}
              >
                Change
              </Button>
            )}
          </div>
        ) : (
          <div className="flex flex-col gap-1">
            <div className="relative flex items-center">
              <Icon name="search" className="pointer-events-none absolute left-3 text-ink-3" />
              <Input
                type="search"
                autoFocus
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                onKeyDown={(e) => {
                  const first = list[0];
                  if (e.key === "Enter") {
                    e.preventDefault();
                    if (first?.id) pick(first.id, first.name ?? "");
                  }
                }}
                placeholder="Search a medicine by name or code"
                aria-label="Search medicines"
                className="pl-9"
                data-testid="level-search"
              />
            </div>
            {tooShort && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
            {q && !results.isPending && list.length === 0 && <p className="text-[12.5px] text-ink-3">No medicine matches.</p>}
            {results.isError && <p className="text-[12.5px] text-ink-3">The medicine list isn’t available to you. Medicines come from the medicine master.</p>}
            {list.length > 0 && (
              <ul className="max-h-48 divide-y divide-line overflow-auto rounded-ctl shadow-[inset_0_0_0_1px_var(--line)]" data-testid="level-results">
                {list.map((i) => (
                  <li key={i.id}>
                    <button
                      type="button"
                      className="flex w-full items-center justify-between gap-2 px-3 py-2 text-left text-[13.5px] hover:bg-hover focus-visible:bg-hover focus-visible:outline-none"
                      onClick={() => pick(i.id ?? "", i.name ?? "")}
                    >
                      <span className="truncate">{i.name}</span>
                      {i.code && <span className="font-mono text-[12px] text-ink-3">{i.code}</span>}
                    </button>
                  </li>
                ))}
              </ul>
            )}
          </div>
        )}
      </Field>
      {level ? (
        <p className="text-[13.5px] text-ink-2">
          Branch: <span className="font-medium text-ink">{level.branchName}</span> <span className="text-ink-3">(a level belongs to one branch)</span>
        </p>
      ) : (
        <Field label="Branch" error={errors.branchId?.message} hint={branchesNote} required>
          <Controller control={form.control} name="branchId" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={branches.map((b) => ({ value: b.id, label: b.name }))} placeholder="Choose the branch" />} />
        </Field>
      )}
      <Field label="Minimum" error={errors.minQty?.message} hint="At or below this, the medicine shows as low. 0 means only when it runs out." required>
        <Controller control={form.control} name="minQty" render={({ field }) => <Input ref={field.ref} value={field.value} onChange={field.onChange} onBlur={field.onBlur} inputMode="decimal" autoComplete="off" maxLength={19} className="font-mono" data-testid="level-min" />} />
      </Field>
      <div className="grid gap-3 md:grid-cols-2">
        <Field label="Maximum" error={errors.maxQty?.message} hint="Not below the minimum." optional>
          <Controller control={form.control} name="maxQty" render={({ field }) => <Input ref={field.ref} value={field.value} onChange={field.onChange} onBlur={field.onBlur} inputMode="decimal" autoComplete="off" maxLength={19} className="font-mono" data-testid="level-max" />} />
        </Field>
        <Field label="Reorder quantity" error={errors.reorderQty?.message} hint="More than 0. Used when there is no maximum." optional>
          <Controller control={form.control} name="reorderQty" render={({ field }) => <Input ref={field.ref} value={field.value} onChange={field.onChange} onBlur={field.onBlur} inputMode="decimal" autoComplete="off" maxLength={19} className="font-mono" data-testid="level-reorder" />} />
        </Field>
      </div>
      <div className="flex items-center justify-end gap-1">
        <Button type="button" variant="ghost" size="sm" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" size="sm" loading={isSubmitting} data-testid="level-save">
          Save level
        </Button>
      </div>
    </form>
  );
}
