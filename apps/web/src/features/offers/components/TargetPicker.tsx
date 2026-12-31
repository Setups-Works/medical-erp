"use client";

import { useState } from "react";
import { Button, Field, Icon, Input, Select } from "@marunthagam/ui";
import type { OfferTargetValues } from "@marunthagam/validation";
import { useItems, useManufacturers } from "@/features/catalog/queries";
import { searchTerm } from "@/features/catalog/utils";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { problemMessage } from "@/lib/problem";

type Type = OfferTargetValues["type"];
type Props = {
  label: string;
  hint?: string;
  /** Which part of an offer these are: the medicines it is on, or the ones given ("get" side). */
  reward: boolean;
  /** A combo is made of medicines, each with a number of packs. */
  combo?: boolean;
  categories: { value: string; label: string }[];
  targets: OfferTargetValues[];
  onChange: (next: OfferTargetValues[]) => void;
  error?: string;
  testId: string;
};

const TYPE_OPTIONS = [
  { value: "ITEM", label: "Medicine" },
  { value: "CATEGORY", label: "Category" },
  { value: "MANUFACTURER", label: "Manufacturer" },
];

/** The medicines, categories and manufacturers an offer covers. Picking adds a row; the cross takes it off. */
export function TargetPicker({ label, hint, reward, combo, categories, targets, onChange, error, testId }: Props) {
  const [type, setType] = useState<Type>("ITEM");
  const mine = targets.filter((t) => t.reward === reward);
  const add = (id: string, name: string) => {
    if (!id || mine.some((t) => t.id === id)) return;
    onChange([...targets, { type: combo ? "ITEM" : type, id, name, qty: combo ? "1" : "", reward }]);
  };
  return (
    <fieldset className="flex flex-col gap-2" data-testid={testId}>
      <legend className="mb-1 text-[13px] font-medium text-ink">{label}</legend>
      {hint && <p className="text-[12.5px] text-ink-3">{hint}</p>}
      {mine.length > 0 && (
        <ul className="divide-y divide-line rounded-ctl shadow-[inset_0_0_0_1px_var(--line)]">
          {mine.map((t) => (
            <li key={t.id} className="flex items-center gap-2 px-3 py-1.5 text-[13.5px]">
              <span className="min-w-0 flex-1 truncate">{t.name}</span>
              {combo ? (
                <Input
                  inputMode="numeric"
                  maxLength={3}
                  className="h-8 w-16 text-right tabular-nums"
                  aria-label={`Packs of ${t.name}`}
                  value={t.qty}
                  onChange={(e) => onChange(targets.map((x) => (x === t ? { ...x, qty: e.target.value.trim() } : x)))}
                />
              ) : (
                <span className="text-[12px] text-ink-3">{TYPE_OPTIONS.find((o) => o.value === t.type)?.label}</span>
              )}
              <Button type="button" variant="ghost" size="sm" aria-label={`Remove ${t.name}`} onClick={() => onChange(targets.filter((x) => x !== t))}>
                <Icon name="x" />
              </Button>
            </li>
          ))}
        </ul>
      )}
      <div className={combo ? "" : "grid gap-2 sm:grid-cols-[150px_minmax(0,1fr)] sm:items-start"}>
        {!combo && (
          <Field label="Add by">
            <Select value={type} onValueChange={(v) => setType(v as Type)} options={TYPE_OPTIONS} />
          </Field>
        )}
        {type === "CATEGORY" && !combo ? (
          <Field label="Category">
            <Select value="" onValueChange={(v) => add(v, categories.find((c) => c.value === v)?.label ?? "")} options={categories} placeholder="Choose a category" />
          </Field>
        ) : type === "MANUFACTURER" && !combo ? (
          <MakerSearch testId={testId} onPick={add} />
        ) : (
          <ItemSearch testId={testId} onPick={add} />
        )}
      </div>
      {error && (
        <p role="alert" className="text-[12.5px] text-critical">
          {error}
        </p>
      )}
    </fieldset>
  );
}

type SearchProps = { testId: string; onPick: (id: string, name: string) => void };

export function ItemSearch({ testId, onPick }: SearchProps) {
  const [text, setText] = useState("");
  const q = searchTerm(useDebouncedValue(text));
  const hits = useItems({ q, status: "ACTIVE" }, 0);
  return (
    <SearchPicker
      label="Medicine"
      placeholder="Search by name or code"
      testId={`${testId}-item`}
      text={text}
      onTextChange={setText}
      hits={hits.data?.items?.map((i) => ({ id: i.id ?? "", title: i.name ?? "", code: i.code }))}
      searching={hits.isFetching}
      active={Boolean(q)}
      error={hits.isError ? problemMessage(hits.error, "Couldn't search the medicines.") : null}
      emptyText="No active medicine matches." emptyAdd="medicine"
      onPick={(id) => {
        onPick(id, hits.data?.items?.find((i) => i.id === id)?.name ?? "");
        setText("");
      }}
    />
  );
}

function MakerSearch({ testId, onPick }: SearchProps) {
  const [text, setText] = useState("");
  const q = searchTerm(useDebouncedValue(text));
  const hits = useManufacturers({ q, active: true }, 0);
  return (
    <SearchPicker
      label="Manufacturer"
      placeholder="Search by name"
      testId={`${testId}-maker`}
      text={text}
      onTextChange={setText}
      hits={hits.data?.items?.map((m) => ({ id: m.id ?? "", title: m.name ?? "" }))}
      searching={hits.isFetching}
      active={Boolean(q)}
      error={hits.isError ? problemMessage(hits.error, "Couldn't search the manufacturers.") : null}
      emptyText="No active manufacturer matches."
      onPick={(id) => {
        onPick(id, hits.data?.items?.find((m) => m.id === id)?.name ?? "");
        setText("");
      }}
    />
  );
}
