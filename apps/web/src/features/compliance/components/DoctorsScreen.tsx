"use client";

import { useState } from "react";
import type { Doctor } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, Pagination, ReportPage, SearchInput, Segmented, type DataColumn } from "@marunthagam/ui";
import { FormSheet } from "@/components/FormSheet";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { DOCTOR_PAGE_SIZE, useDoctorOptions, useDoctors } from "../queries";
import { MIN_SEARCH, clinicText, doctorSearchTerm, doctorSubtitle, registrationText } from "../utils";
import { DoctorForm } from "./DoctorForm";

const VIEW = "compliance.doctor.view";
const MANAGE = "compliance.doctor.manage";

type Status = "ACTIVE" | "INACTIVE" | "ALL";
const STATUS_OPTIONS = [
  { value: "ACTIVE", label: "Active" },
  { value: "INACTIVE", label: "Inactive" },
  { value: "ALL", label: "All" },
] as const;

/**
 * Doctor master (/masters/doctors, PTY-05, PTY-32): the prescribing doctors with registration number + state council,
 * specialisation, clinic and address. Search by name, registration number, clinic or mobile; add and edit in the drawer;
 * doctors are made inactive, never deleted. Needs compliance.doctor.view; changing needs compliance.doctor.manage.
 * Keyboard: "/" focuses search, rows are buttons, Esc closes the drawer.
 */
export function DoctorsScreen() {
  const permissions = usePermissions();
  const allowed = permissions.has(VIEW);
  const canManage = permissions.has(MANAGE);
  const denied = !permissions.isPending && !permissions.isError && !allowed;
  const [search, setSearch] = useState("");
  const q = doctorSearchTerm(useDebouncedValue(search));
  const [status, setStatus] = useState<Status>("ACTIVE");
  const [page, setPage] = useState(0);
  // "new" is the add form; a doctor is the edit form for the row as it was opened (its version guards the save).
  const [editing, setEditing] = useState<Doctor | "new" | null>(null);
  const doctors = useDoctors({ q, active: status === "ALL" ? undefined : status === "ACTIVE" }, page, allowed);
  const options = useDoctorOptions(allowed && canManage);
  const states = (options.data?.states ?? []).map((s) => ({ value: s.code ?? "", label: s.name ?? "" }));

  const header = {
    eyebrow: "Masters",
    title: "Doctors",
    description: "The doctors whose prescriptions you dispense against.",
  };

  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see the doctor list. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;
  const filtered = Boolean(q) || status !== "ACTIVE";

  const filters = (
    <div className="flex flex-col gap-2">
      <div className="flex flex-col gap-2 sm:flex-row sm:items-center">
        <SearchInput
          value={search}
          onChange={(v) => {
            setSearch(v);
            setPage(0);
          }}
          placeholder="Name, reg. no., clinic or mobile"
          label="Search doctors"
          data-testid="doctor-search"
        />
        <Segmented
          aria-label="Status"
          value={status}
          onValueChange={(v) => {
            setStatus(v as Status);
            setPage(0);
          }}
          options={STATUS_OPTIONS}
        />
      </div>
      {tooShort && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} characters to search.</p>}
    </div>
  );

  return (
    <>
      <ReportPage
        {...header}
        actions={
          canManage ? (
            <Button onClick={() => setEditing("new")} disabled={!options.data} data-testid="doctor-add">
              Add doctor
            </Button>
          ) : undefined
        }
        filters={filters}
        footer={<Pagination page={page} size={DOCTOR_PAGE_SIZE} totalItems={doctors.data?.totalItems ?? 0} totalPages={doctors.data?.totalPages ?? 0} onPageChange={setPage} busy={doctors.isFetching} noun="doctors" />}
      >
        {options.isError && <Callout tone="critical">{problemMessage(options.error, "Couldn't load the states for the form.")}</Callout>}
        {doctors.isError ? (
          <Callout
            tone="critical"
            action={
              <Button variant="outline" size="sm" onClick={() => void doctors.refetch()}>
                Try again
              </Button>
            }
          >
            {problemMessage(doctors.error, "Couldn't load the doctors.")}
          </Callout>
        ) : (
          <DataList
            items={doctors.data?.items ?? []}
            getKey={(d) => d.id ?? ""}
            columns={COLUMNS}
            stacked={stacked}
            onSelect={canManage && options.data ? (d) => setEditing(d) : undefined}
            loading={doctors.isPending}
            emptyTitle={filtered ? "No doctors match." : "No doctors yet."}
            data-testid="doctor-list"
          />
        )}
      </ReportPage>
      <FormSheet open={editing !== null} title={editing === "new" ? "Add doctor" : "Edit doctor"} onClose={() => setEditing(null)}>
        {editing !== null && <DoctorForm doctor={editing === "new" ? undefined : editing} states={states} onDone={() => setEditing(null)} />}
      </FormSheet>
    </>
  );
}

const name = (d: Doctor) => (
  <span className="flex min-w-0 flex-wrap items-center gap-2">
    <span className={d.active ? "truncate font-medium text-ink" : "truncate font-medium text-ink-3"}>{d.name}</span>
    {!d.active && <Badge tint="slate">Inactive</Badge>}
  </span>
);

const COLUMNS: DataColumn<Doctor>[] = [
  {
    id: "name",
    header: "Doctor",
    track: "minmax(0,2fr)",
    cell: (d) => (
      <span className="flex min-w-0 flex-col">
        {name(d)}
        {doctorSubtitle(d) && <span className="truncate text-[12.5px] text-ink-3">{doctorSubtitle(d)}</span>}
      </span>
    ),
  },
  { id: "registration", header: "Registration", track: "minmax(0,1.4fr)", cell: (d) => <span className="truncate">{registrationText(d)}</span> },
  { id: "clinic", header: "Clinic", track: "minmax(0,1.4fr)", cell: (d) => <span className="truncate">{clinicText(d)}</span> },
  { id: "phone", header: "Mobile", track: "minmax(0,0.8fr)", cell: (d) => <span className="font-mono">{d.phone ?? "—"}</span> },
];

const stacked = (d: Doctor) => (
  <span className="flex min-w-0 flex-col gap-0.5">
    {name(d)}
    {doctorSubtitle(d) && <span className="text-[12.5px] text-ink-3">{doctorSubtitle(d)}</span>}
    <span className="text-[12.5px] text-ink-3">{[d.regNo ? registrationText(d) : null, d.clinic || d.city ? clinicText(d) : null, d.phone].filter(Boolean).join(" · ")}</span>
  </span>
);
