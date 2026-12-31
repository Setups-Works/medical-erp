"use client";

import { useState } from "react";
import type { GstCompany } from "@marunthagam/api-client";
import { Field, Select } from "@marunthagam/ui";
import { indiaToday } from "@/features/platform/utils";

/** The last two years of months, newest first. */
const months = () => {
  const [year, month] = indiaToday().split("-").map(Number);
  return Array.from({ length: 24 }, (_, back) => {
    const index = (year ?? 0) * 12 + (month ?? 1) - 1 - back;
    const value = `${Math.floor(index / 12)}-${String((index % 12) + 1).padStart(2, "0")}`;
    return { value, label: value };
  });
};

/** The month and company a return is prepared for. An empty company means the primary one. */
export function useGstPeriod() {
  const [period, setPeriod] = useState(() => indiaToday().slice(0, 7));
  const [companyId, setCompanyId] = useState("");
  return { period, setPeriod, companyId, setCompanyId, query: { period, companyId: companyId || undefined } };
}

export function GstPeriodBar({ state, companies, selected }: { state: ReturnType<typeof useGstPeriod>; companies?: GstCompany[]; selected?: string }) {
  return (
    <div className="grid gap-3 sm:grid-cols-3">
      <Field label="Month">
        <Select value={state.period} onValueChange={state.setPeriod} options={months()} />
      </Field>
      {(companies?.length ?? 0) > 1 && (
        <Field label="Company">
          <Select value={state.companyId || selected || ""} onValueChange={state.setCompanyId} options={(companies ?? []).map((c) => ({ value: c.id ?? "", label: `${c.name ?? ""} ${c.gstin ?? ""}`.trim() }))} />
        </Field>
      )}
    </div>
  );
}

/** Saves a file the API made. */
export function saveFile(blob: Blob, name: string) {
  const url = URL.createObjectURL(blob);
  const link = document.createElement("a");
  link.href = url;
  link.download = name;
  link.click();
  URL.revokeObjectURL(url);
}
