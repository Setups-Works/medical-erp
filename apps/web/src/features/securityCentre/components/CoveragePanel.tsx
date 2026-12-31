"use client";

import type { SecurityAdmin, SecurityCentre } from "@marunthagam/api-client";
import { Card, DataTable, formatDate, type TableColumn } from "@marunthagam/ui";

/** Passkey coverage (administrators and everyone) and who can manage users. */
export function CoveragePanel({ centre }: { centre: SecurityCentre }) {
  const c = centre.coverage;
  const columns: TableColumn<SecurityAdmin>[] = [
    { key: "name", header: "Person", cell: (a) => <><span className="font-medium text-ink">{a.name}</span><span className="block text-[12.5px] text-ink-3">{a.email}</span></> },
    { key: "keys", header: "Passkeys", numeric: true, cell: (a) => a.passkeys },
    { key: "last", header: "Last signed in", cell: (a) => (a.lastLoginAt ? formatDate(a.lastLoginAt.slice(0, 10)) : "Never") },
  ];
  return (
    <div className="flex flex-col gap-3" data-testid="security-coverage">
      <dl className="grid grid-cols-2 gap-3 md:grid-cols-4">
        {[["Administrators with a passkey", `${c?.adminsWithPasskey ?? 0} of ${c?.admins ?? 0}`], ["Administrator coverage", `${c?.adminPercent ?? 0}%`], ["People with a passkey", `${c?.usersWithPasskey ?? 0} of ${c?.users ?? 0}`], ["Everyone's coverage", `${c?.userPercent ?? 0}%`]].map(([label, value]) => (
          <Card key={label} className="flex flex-col gap-1 p-4"><dt className="text-[12px] text-ink-3">{label}</dt><dd className="font-display text-[20px] leading-none font-semibold tabular-nums text-ink">{value}</dd></Card>
        ))}
      </dl>
      <h2 className="text-[13px] font-medium text-ink">People who can manage users</h2>
      <DataTable label="Administrators" rows={centre.admins ?? []} getKey={(a) => a.id ?? ""} columns={columns} emptyTitle="Nobody can manage users." data-testid="security-admins" />
    </div>
  );
}
