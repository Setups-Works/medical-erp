"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useEffect, useState } from "react";
import { Controller, useFieldArray, useForm } from "react-hook-form";
import { isApiError, type Composition, type SaltOptions } from "@meno/api-client";
import { Badge, Button, Callout, Card, EmptyState, Field, Icon, Input, Pagination, Select, Skeleton, SuggestInput } from "@meno/ui";
import { MAX_COMPOSITION_LINES, compositionForm, type CompositionForm } from "@meno/validation";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { applyApiError, problemMessage } from "@/lib/problem";
import { SALT_PAGE_SIZE, useCompositions, useCreateComposition, useSaltOptions, useSalts, useSetCompositionActive } from "../queries";
import { MIN_SEARCH, emptyCompositionForm, emptyLine, formToCompositionRequest, searchTerm } from "../utils";
import { FormSheet } from "@/components/FormSheet";

/** Radix Select can't hold an empty value, so "no unit chosen yet" is this code in the box and "" in the form. */
const NO_UNIT = "NONE";

/**
 * Compositions (CAT-15): sets of salts, each with a strength and a unit, such as "Paracetamol 650 mg". The same salts,
 * strengths and units are stored once, whatever the order: the API answers "already in the list". A composition can't
 * be edited (its lines are what it is): add a new one and make the old one inactive. Changing needs catalog.item.manage.
 */
export function CompositionList({ canManage, showInactive }: { canManage: boolean; showInactive: boolean }) {
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [page, setPage] = useState(0);
  const [adding, setAdding] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const options = useSaltOptions();
  const setActive = useSetCompositionActive();
  const compositions = useCompositions({ q, active: showInactive ? undefined : true }, page);

  useEffect(() => setPage(0), [q, showInactive]);

  const toggle = async (c: Composition) => {
    setError(null);
    try {
      await setActive.mutateAsync({ id: c.id ?? "", active: !c.active, version: c.version ?? 0 });
    } catch (e) {
      setError(isApiError(e) && e.code === "COMMON_VERSION_CONFLICT" ? "Someone else changed this composition. The list has been refreshed; try again." : problemMessage(e, "Couldn't save the change."));
    }
  };

  return (
    <Card className="flex flex-col gap-3" data-testid="compositions">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-[13.5px] font-medium text-ink">Compositions</h2>
        {canManage && (
          <Button variant="outline" size="sm" onClick={() => setAdding(true)} data-testid="add-composition">
            Add composition
          </Button>
        )}
      </div>
      <div className="relative flex items-center">
        <Icon name="search" className="pointer-events-none absolute left-3 text-ink-3" />
        <Input type="search" value={search} onChange={(e) => setSearch(e.target.value)} onKeyDown={(e) => e.key === "Escape" && setSearch("")} placeholder="Search by salt" aria-label="Search compositions by salt" className="pl-9" data-testid="composition-search" />
      </div>
      {search.trim().length > 0 && search.trim().length < MIN_SEARCH && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
      {error && <Callout tone="critical">{error}</Callout>}
      <FormSheet open={adding && !!options.data} title="Add composition" onClose={() => setAdding(false)}>
        {options.data && <CompositionForm units={options.data} onDone={() => setAdding(false)} />}
      </FormSheet>
      {compositions.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void compositions.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(compositions.error, "Couldn't load the compositions.")}
        </Callout>
      ) : compositions.isPending ? (
        <Skeleton className="h-32" />
      ) : (compositions.data?.items ?? []).length === 0 ? (
        <EmptyState title={q ? "No compositions match." : "No compositions yet."} />
      ) : (
        <ul className="flex flex-col divide-y divide-line" data-testid="composition-list">
          {(compositions.data?.items ?? []).map((c) => (
            <li key={c.id} className="flex min-h-10 flex-wrap items-center gap-x-3 gap-y-1 py-2">
              <span className={c.active ? "text-[13.5px] text-ink" : "text-[13.5px] text-ink-3"}>{c.name}</span>
              {!c.active && <Badge tint="slate">Inactive</Badge>}
              {canManage && (
                <Button variant="ghost" size="sm" className="ml-auto" onClick={() => void toggle(c)}>
                  {c.active ? "Make inactive" : "Make active"}
                </Button>
              )}
            </li>
          ))}
        </ul>
      )}
      <Pagination page={page} size={SALT_PAGE_SIZE} totalItems={compositions.data?.totalItems ?? 0} totalPages={compositions.data?.totalPages ?? 0} onPageChange={setPage} busy={compositions.isFetching} noun="compositions" />
    </Card>
  );
}

/** The add form: one row per salt (pick it, strength, unit). Esc cancels; the API's answers show above the rows. */
function CompositionForm({ units, onDone }: { units: SaltOptions; onDone: () => void }) {
  const create = useCreateComposition();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<CompositionForm>({ resolver: zodResolver(compositionForm), defaultValues: emptyCompositionForm });
  const lines = useFieldArray({ control: form.control, name: "lines" });
  const { errors, isSubmitting } = form.formState;
  const unitOptions = [{ value: NO_UNIT, label: "Choose" }, ...(units.units ?? []).map((u) => ({ value: u.code ?? "", label: u.label ?? "" }))];

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await create.mutateAsync(formToCompositionRequest(v));
      onDone();
    } catch (e) {
      setFormError(applyApiError(e, form.setError, {}) ?? null);
    }
  });

  return (
    <form
      onSubmit={onSubmit}
      noValidate
      className="flex flex-col gap-3 rounded-card p-3 shadow-[inset_0_0_0_1px_var(--line)]"
      onKeyDown={(e) => {
        if (e.key === "Escape" && !document.querySelector("[role=listbox]")) {
          e.stopPropagation();
          onDone();
        }
      }}
      data-testid="composition-form"
    >
      {formError && <Callout tone="critical">{formError}</Callout>}
      {errors.lines?.message && <Callout tone="critical">{errors.lines.message}</Callout>}
      {lines.fields.map((f, i) => (
        <div key={f.id} className="grid gap-2 sm:grid-cols-[minmax(0,2fr)_minmax(0,1fr)_minmax(0,1fr)_auto] sm:items-start">
          <Field label={`Salt ${i + 1}`} error={errors.lines?.[i]?.saltId?.message}>
            <Controller
              control={form.control}
              name={`lines.${i}.saltName`}
              render={({ field }) => (
                <SaltPicker
                  value={field.value}
                  onPick={(saltId, saltName) => {
                    form.setValue(`lines.${i}.saltId`, saltId, { shouldValidate: form.formState.isSubmitted });
                    field.onChange(saltName);
                  }}
                />
              )}
            />
          </Field>
          <Field label="Strength" error={errors.lines?.[i]?.strength?.message}>
            <Input inputMode="decimal" autoComplete="off" className="font-mono" {...form.register(`lines.${i}.strength`)} />
          </Field>
          <Field label="Unit" error={errors.lines?.[i]?.unit?.message}>
            <Controller control={form.control} name={`lines.${i}.unit`} render={({ field }) => <Select ref={field.ref} value={field.value || NO_UNIT} onValueChange={(v) => field.onChange(v === NO_UNIT ? "" : v)} options={unitOptions} />} />
          </Field>
          {lines.fields.length > 1 && (
            <Button variant="ghost" size="sm" className="sm:mt-6" onClick={() => lines.remove(i)} aria-label={`Remove salt ${i + 1}`}>
              <Icon name="x" />
            </Button>
          )}
        </div>
      ))}
      <div className="flex flex-wrap items-center justify-between gap-2">
        <Button variant="ghost" size="sm" disabled={lines.fields.length >= MAX_COMPOSITION_LINES} onClick={() => lines.append({ ...emptyLine })}>
          Add another salt
        </Button>
        <div className="flex items-center gap-1">
          <Button variant="ghost" size="sm" onClick={onDone}>
            Cancel
          </Button>
          <Button type="submit" size="sm" loading={isSubmitting}>
            Save
          </Button>
        </div>
      </div>
    </form>
  );
}

/**
 * Type to find a salt (2+ letters, active salts only) and pick it from the list. `onPick` gets the salt's id when what
 * is typed is exactly a listed name, and "" otherwise, so a half-typed name can't be saved as a composition.
 */
function SaltPicker({ value, onPick }: { value: string; onPick: (saltId: string, saltName: string) => void }) {
  const q = searchTerm(useDebouncedValue(value, 200));
  const found = useSalts({ q, active: true }, 0, 8);
  const items = q ? (found.data?.items ?? []) : [];

  // The list arrives after the typing: resolve the id once it holds exactly what is typed.
  useEffect(() => {
    const match = items.find((s) => s.name?.toLowerCase() === value.trim().toLowerCase());
    if (match) onPick(match.id ?? "", match.name ?? value);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [found.data, value]);

  return <SuggestInput value={value} onChange={(text) => onPick(items.find((s) => s.name?.toLowerCase() === text.trim().toLowerCase())?.id ?? "", text)} suggestions={items.map((s) => s.name ?? "")} />;
}
