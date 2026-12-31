"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useState } from "react";
import type { PatientHistoryItem } from "@marunthagam/api-client";
import { Badge, Callout, Card, Field, Pagination, ReportPage, Select, Skeleton, formatDate } from "@marunthagam/ui";
import { prescriptionAccessPurposes } from "@marunthagam/validation";
import { purposeLabel } from "@/features/compliance/register";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { PATIENT_HISTORY_PAGE_SIZE, usePatientHistory } from "../queries";

/**
 * Patient history (/compliance/patients/detail?id=, CMP-08): a retail customer's prescriptions with the medicines and quantities, minimum data (no patient name, address, batch
 * or scanned file), shown only while the customer's consent is on record and only after a purpose is chosen; every prescription shown is written to the access log. Needs
 * compliance.patient.read and compliance.prescription.view. A prescription belongs to the customer through the sale it was linked to; only the viewer's own branches are shown.
 */
export function PatientHistoryScreen() {
  const id = useSearchParams().get("id") ?? "";
  const permissions = usePermissions();
  const allowed = permissions.has("compliance.patient.read") && permissions.has("compliance.prescription.view");
  const [purpose, setPurpose] = useState("");
  const [page, setPage] = useState(0);
  const q = usePatientHistory(allowed ? id : "", purpose, page);
  const d = q.data;
  const header = { eyebrow: "Prescription & pharmacy compliance", title: d?.customerName ? `Patient history: ${d.customerName}` : "Patient history", description: "Past prescriptions of a customer who has given consent. Minimum details only; every view is recorded." };
  if (!permissions.isPending && !allowed) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see a patient&rsquo;s prescription history. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  return (
    <ReportPage {...header}>
      <div className="flex flex-col gap-3" data-testid="patient-history">
        {!id ? <Callout tone="warning">Open a patient from the customer&rsquo;s page.</Callout> : (
          <>
            <Field label="Why are you viewing this?" required>
              <Select aria-label="Why you are viewing" className="w-64" value={purpose || undefined} onValueChange={(v) => { setPurpose(v); setPage(0); }} placeholder="Choose a purpose" options={prescriptionAccessPurposes.map((v) => ({ value: v, label: purposeLabel(v) }))} data-testid="patient-purpose" />
            </Field>
            {!purpose ? <p className="text-[13px] text-ink-3" data-testid="patient-choose">Nothing is shown until you choose a purpose. Each prescription you open is recorded with that purpose.</p>
              : q.isError ? <Callout tone="critical">{problemMessage(q.error, "Couldn’t load the history.")}</Callout>
              : q.isPending ? <Skeleton className="h-32" />
              : !d?.consentRecorded ? <Callout tone="info" data-testid="patient-no-consent">This customer has not given consent to keep health details, so their prescription history is closed. Record consent on the <Link className="underline" href={`/masters/customers/detail/?id=${id}`}>customer&rsquo;s page</Link> first.</Callout>
              : (d.items ?? []).length === 0 ? <Callout tone="info" data-testid="patient-empty">No prescription is linked to this customer&rsquo;s bills at the branches you work at.</Callout>
              : (
                <>
                  <ul className="flex flex-col gap-2" data-testid="patient-list">
                    {(d.items ?? []).map((r) => <PrescriptionCard key={r.id} r={r} />)}
                  </ul>
                  <Pagination page={page} size={PATIENT_HISTORY_PAGE_SIZE} totalItems={d.totalItems ?? 0} totalPages={d.totalPages ?? 0} onPageChange={setPage} busy={q.isFetching} noun="prescriptions" />
                </>
              )}
          </>
        )}
      </div>
    </ReportPage>
  );
}

function PrescriptionCard({ r }: { r: PatientHistoryItem }) {
  return (
    <li>
      <Card className="flex flex-col gap-2 p-3.5" data-testid="patient-rx">
        <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
          <span className="font-mono text-[13px] font-medium text-ink">{r.rxNumber ?? "No number"}</span>
          <span className="text-[13px] text-ink-2">{r.rxDate ? formatDate(r.rxDate) : "No date"}</span>
          <Badge tint="slate">Schedule {r.schedule}</Badge>
          {r.doctorName && <span className="text-[13px] text-ink-2">{r.doctorName}</span>}
          {r.invoiceNumber && <span className="text-[12.5px] text-ink-3">Bill {r.invoiceNumber}</span>}
        </div>
        {(r.medicines ?? []).length > 0 && (
          <ul className="flex flex-col gap-0.5 text-[13px] text-ink-2" data-testid="patient-medicines">
            {(r.medicines ?? []).map((m, i) => <li key={i}>{m.drugName} <span className="tabular-nums text-ink-3">× {m.quantity}</span></li>)}
          </ul>
        )}
      </Card>
    </li>
  );
}
