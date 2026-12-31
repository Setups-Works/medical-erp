"use client";

import { useState } from "react";
import { Button } from "@marunthagam/ui";
import { useItems, useManufacturers } from "@/features/catalog/queries";
import { searchTerm } from "@/features/catalog/utils";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { problemMessage } from "@/lib/problem";

type Props = { kind: "COMPANY" | "PRODUCT"; error?: string; onChange: (id: string) => void };

/** Search and pick the company or medicine a target is about. */
export function SubjectPicker({ kind, error, onChange }: Props) {
  const [picked, setPicked] = useState<string | null>(null);
  const label = kind === "COMPANY" ? "Company" : "Medicine";
  if (picked !== null)
    return (
      <div className="flex flex-wrap items-center gap-2 text-[13.5px]" data-testid="target-subject">
        <span className="text-ink-3">{label}</span>
        <span className="font-medium text-ink">{picked}</span>
        <Button
          type="button"
          variant="ghost"
          size="sm"
          onClick={() => {
            setPicked(null);
            onChange("");
          }}
        >
          Change
        </Button>
      </div>
    );
  const pick = (id: string, name: string) => {
    setPicked(name);
    onChange(id);
  };
  return kind === "COMPANY" ? <CompanySearch error={error} onPick={pick} /> : <MedicineSearch error={error} onPick={pick} />;
}

type SearchProps = { error?: string; onPick: (id: string, name: string) => void };

function CompanySearch({ error, onPick }: SearchProps) {
  const [text, setText] = useState("");
  const q = searchTerm(useDebouncedValue(text));
  const hits = useManufacturers({ q, active: true }, 0);
  return (
    <SearchPicker
      label="Company"
      placeholder="Search by name"
      testId="target-company"
      text={text}
      onTextChange={setText}
      hits={hits.data?.items?.map((m) => ({ id: m.id ?? "", title: m.name ?? "" }))}
      searching={hits.isFetching}
      active={Boolean(q)}
      error={hits.isError ? problemMessage(hits.error, "Couldn't search the companies.") : null}
      emptyText="No active company matches."
      fieldError={error}
      required
      onPick={(id) => onPick(id, hits.data?.items?.find((m) => m.id === id)?.name ?? "")}
    />
  );
}

function MedicineSearch({ error, onPick }: SearchProps) {
  const [text, setText] = useState("");
  const q = searchTerm(useDebouncedValue(text));
  const hits = useItems({ q, status: "ACTIVE" }, 0);
  return (
    <SearchPicker
      label="Medicine"
      placeholder="Search by name or code"
      testId="target-item"
      text={text}
      onTextChange={setText}
      hits={hits.data?.items?.map((i) => ({ id: i.id ?? "", title: i.name ?? "", code: i.code }))}
      searching={hits.isFetching}
      active={Boolean(q)}
      error={hits.isError ? problemMessage(hits.error, "Couldn't search the medicines.") : null}
      emptyText="No active medicine matches." emptyAdd="medicine"
      fieldError={error}
      required
      onPick={(id) => onPick(id, hits.data?.items?.find((i) => i.id === id)?.name ?? "")}
    />
  );
}
