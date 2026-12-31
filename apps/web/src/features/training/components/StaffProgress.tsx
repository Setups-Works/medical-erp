"use client";

import { useState } from "react";
import type { TrainingStaffRow } from "@marunthagam/api-client";
import { Badge, Callout, DataTable, Pagination, SearchInput, formatDate, type TableColumn } from "@marunthagam/ui";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { problemMessage } from "@/lib/problem";
import { TRAINING_PAGE_SIZE, useTrainingStaff } from "../queries";

const COLUMNS: TableColumn<TrainingStaffRow>[] = [
  { key: "name", header: "Person", className: "py-2 min-w-[130px]", cell: (r) => <span className="flex flex-col"><span className="font-medium text-ink" translate="no">{r.name}</span><span className="text-[12px] text-ink-3">{r.roles?.join(", ")}</span></span> },
  { key: "passed", header: "Lessons passed", className: "whitespace-nowrap", cell: (r) => `${r.passed} of ${r.lessons}` },
  { key: "open", header: "Still to pass", className: "min-w-[200px]", cell: (r) => r.open?.join(", ") || "None" },
  { key: "last", header: "Last quiz", className: "whitespace-nowrap", cell: (r) => (r.lastAt ? formatDate(r.lastAt) : "None yet") },
  { key: "certificate", header: "Certificate", className: "whitespace-nowrap", cell: (r) => (r.certificateNumber ? <Badge tint={r.certificateCurrent ? "green" : "amber"}>{r.certificateCurrent ? r.certificateNumber : `${r.certificateNumber} (older lessons)`}</Badge> : "None yet") },
];

/** Everyone the signed-in person sees on the Users page, with the lessons their permissions ask for. */
export function StaffProgress() {
  const [search, setSearch] = useState("");
  const [page, setPage] = useState(0);
  const q = useDebouncedValue(search.trim().slice(0, 100), 300);
  const staff = useTrainingStaff(q, page);
  const d = staff.data;
  return (
    <div className="flex flex-col gap-3">
      <SearchInput label="Search staff" placeholder="Search by name, email or mobile" value={search} onChange={(v) => { setSearch(v); setPage(0); }} />
      {staff.isError ? <Callout tone="critical">{problemMessage(staff.error, "Couldn’t load the staff.")}</Callout> : (
        <DataTable label="Staff progress" rows={d?.items ?? []} getKey={(r) => r.userId ?? ""} columns={COLUMNS} loading={staff.isPending} emptyTitle="Nobody found." data-testid="training-staff" />
      )}
      <Pagination page={page} size={TRAINING_PAGE_SIZE} totalItems={d?.totalItems ?? 0} totalPages={d?.totalPages ?? 0} onPageChange={setPage} busy={staff.isFetching} noun="people" />
    </div>
  );
}
