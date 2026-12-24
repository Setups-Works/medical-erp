"use client";

import type { GstRegistration } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, type DataColumn } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useGstRegistrations } from "../queries";
import { registrationName, stateText } from "../utils";

const NameCell = ({ r }: { r: GstRegistration }) => {
  const { legal, trade } = registrationName(r);
  return (
    <span className="flex min-w-0 flex-col">
      <span className="flex items-center gap-2">
        <span className="truncate text-[13.5px] font-medium text-ink">{legal}</span>
        {r.primary && <Badge tint="blue">Primary</Badge>}
      </span>
      {trade && <span className="truncate text-[12.5px] text-ink-3">{trade}</span>}
    </span>
  );
};

const COLUMNS: DataColumn<GstRegistration>[] = [
  { id: "name", header: "Legal name", track: "minmax(0,2fr)", cell: (r) => <NameCell r={r} /> },
  { id: "gstin", header: "GSTIN", track: "minmax(0,1.5fr)", cell: (r) => <span className="font-mono text-[13px] text-ink">{r.gstin}</span> },
  { id: "type", header: "Registration type", track: "minmax(0,1.3fr)", cell: (r) => <span className="text-[13px] text-ink-2">{r.registrationTypeLabel ?? r.registrationType}</span> },
  { id: "state", header: "State", track: "minmax(0,1.3fr)", cell: (r) => <span className="truncate text-[13px] text-ink-2">{stateText(r) || "—"}</span> },
  { id: "pan", header: "PAN", track: "minmax(0,1fr)", cell: (r) => <span className="font-mono text-[13px] text-ink-2">{r.pan || "—"}</span> },
];

function stacked(r: GstRegistration) {
  return (
    <>
      <NameCell r={r} />
      <span className="flex flex-wrap items-center gap-x-3 gap-y-0.5 text-[12.5px] text-ink-3">
        <span className="font-mono">{r.gstin}</span>
        <span>{r.registrationTypeLabel ?? r.registrationType}</span>
      </span>
      <span className="flex flex-wrap items-center gap-x-3 gap-y-0.5 text-[12.5px] text-ink-3">
        <span>{stateText(r) || "—"}</span>
        {r.pan && <span className="font-mono">PAN {r.pan}</span>}
      </span>
    </>
  );
}

/** The business's GST registrations, read only (the company's own details are changed in Company settings). */
export function RegistrationsTab() {
  const registrations = useGstRegistrations();
  return (
    <div className="flex flex-col gap-3">
      <p className="text-[12.5px] text-ink-3" data-testid="registrations-note">
        Change registrations in Company settings.
      </p>
      {registrations.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void registrations.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(registrations.error, "Couldn't load the GST registrations.")}
        </Callout>
      ) : (
        <DataList
          items={registrations.data?.items ?? []}
          getKey={(r) => r.id ?? r.gstin ?? ""}
          columns={COLUMNS}
          stacked={stacked}
          loading={registrations.isPending}
          emptyTitle="No GST registrations yet."
          data-testid="registration-list"
        />
      )}
    </div>
  );
}
