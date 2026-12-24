"use client";

import Link from "next/link";
import { useState } from "react";
import type { CustomerHistoryDoctor, CustomerHistoryPrescription } from "@marunthagam/api-client";
import { Button, Callout, DataTable, Field, Pagination, Select, formatDate, type TableColumn } from "@marunthagam/ui";
import { usePrescriptionOptions } from "@/features/compliance/queries";
import { purposeLabel } from "@/features/compliance/register";
import { problemMessage } from "@/lib/problem";
import { HISTORY_PAGE_SIZE, useCustomerHistoryPrescriptions } from "../queries";
import { invoiceHref, prescriptionHref } from "../utils";

/** The Select has no empty option value, so "no purpose yet" is a word that is never sent. */
const CHOOSE = "CHOOSE_PURPOSE";

/**
 * Prescriptions and doctors tab. Restricted: nothing is read until a purpose is chosen, and every prescription shown is
 * recorded in the access log (the same rule as the prescription list). No patient name, address or medicine is shown here:
 * a record's own page asks for its purpose again. A prescription belongs to the customer only through the sale it was linked to.
 */
export function CustomerHistoryPrescriptions({ customerId }: { customerId: string }) {
  const [purpose, setPurpose] = useState("");
  const [page, setPage] = useState(0);
  const options = usePrescriptionOptions();
  const list = useCustomerHistoryPrescriptions(customerId, purpose, page);
  const data = list.data;

  const columns: TableColumn<CustomerHistoryPrescription>[] = [
    { key: "rxDate", header: "Date", numeric: true, cell: (r) => formatDate(r.rxDate) },
    {
      key: "rx",
      header: "Prescription",
      cell: (r) =>
        r.id ? (
          <Link href={prescriptionHref(r.id, purpose)} className="font-mono underline underline-offset-2" data-testid="history-rx-link">
            {r.rxNumber || "No number"}
          </Link>
        ) : (
          <span className="font-mono">{r.rxNumber}</span>
        ),
    },
    { key: "schedule", header: "Schedule", cell: (r) => r.schedule },
    { key: "doctor", header: "Doctor", cell: (r) => r.doctorName ?? <span className="text-ink-3">Not recorded</span> },
    {
      key: "bill",
      header: "Bill",
      cell: (r) =>
        r.invoiceId ? (
          <Link href={invoiceHref(r.invoiceId)} className="font-mono underline underline-offset-2">
            {r.invoiceNumber}
          </Link>
        ) : (
          ""
        ),
    },
  ];
  const doctorColumns: TableColumn<CustomerHistoryDoctor>[] = [
    { key: "name", header: "Doctor", cell: (r) => r.doctorName },
    { key: "count", header: "Prescriptions", numeric: true, cell: (r) => String(r.prescriptions) },
  ];
  const purposes = options.data?.accessPurposes ?? [];

  return (
    <div className="flex flex-col gap-3" data-testid="history-prescriptions">
      <div className="max-w-[320px]">
        <Field label="Access purpose" required hint="Each prescription shown is recorded in the access log.">
          <Select
            value={purpose || CHOOSE}
            onValueChange={(v) => {
              setPurpose(v === CHOOSE ? "" : v);
              setPage(0);
            }}
            options={[{ value: CHOOSE, label: "Choose a purpose" }, ...purposes.map((v) => ({ value: v, label: purposeLabel(v) }))]}
          />
        </Field>
      </div>
      {!purpose ? (
        <div className="rounded-tile p-8 text-center shadow-[inset_0_0_0_1px_var(--line)]" data-testid="history-prescriptions-choose">
          <h3 className="text-[15px] font-medium text-ink">Choose an access purpose to see prescriptions.</h3>
          <p className="mt-1 text-[13px] text-ink-3">Patient details are never shown on this page.</p>
        </div>
      ) : list.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void list.refetch()} data-testid="history-prescriptions-retry">
              Try again
            </Button>
          }
        >
          {problemMessage(list.error, "Couldn't load the prescriptions.")}
        </Callout>
      ) : (
        <>
          <div className="flex flex-col gap-2" data-testid="history-doctors">
            <h3 className="text-[14px] font-semibold text-ink">Doctors</h3>
            <DataTable label="Doctors" rows={data?.doctors ?? []} getKey={(r) => r.doctorId ?? r.doctorName ?? ""} columns={doctorColumns} loading={list.isPending} emptyTitle="No doctor is recorded on these prescriptions." data-testid="history-doctors-table" />
            {(data?.withoutDoctor ?? 0) > 0 && (
              <p className="text-[12px] text-ink-3" data-testid="history-without-doctor">
                {data?.withoutDoctor} {data?.withoutDoctor === 1 ? "prescription names" : "prescriptions name"} no doctor.
              </p>
            )}
          </div>
          <div className="flex flex-col gap-2">
            <h3 className="text-[14px] font-semibold text-ink">Prescriptions</h3>
            <DataTable label="Prescriptions" rows={data?.items ?? []} getKey={(r) => r.id ?? r.rxNumber ?? ""} columns={columns} loading={list.isPending} emptyTitle="No prescription is linked to this customer's bills." data-testid="history-prescriptions-table" />
            <Pagination page={page} size={HISTORY_PAGE_SIZE} totalItems={data?.totalItems ?? 0} totalPages={data?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="prescriptions" />
          </div>
        </>
      )}
      <p className="text-[12px] text-ink-3">A prescription counts as this customer&rsquo;s only through the sale it was linked to at the counter.</p>
    </div>
  );
}
