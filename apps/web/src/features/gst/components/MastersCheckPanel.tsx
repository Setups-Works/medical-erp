"use client";

import Link from "next/link";
import type { MastersCheck, PartyIssue } from "@marunthagam/api-client";
import { Badge, Callout, Card, DataTable, formatCount, formatDate, type TableColumn } from "@marunthagam/ui";
import { editItemHref } from "@/features/catalog/utils";
import { partyTypeLabel } from "../validationUtils";

type UnratedHsn = NonNullable<MastersCheck["unratedHsns"]>[number];
type ItemWithoutHsn = NonNullable<MastersCheck["itemsWithoutHsn"]>[number];

const HSN_COLUMNS: TableColumn<UnratedHsn>[] = [
  { key: "hsn", header: "HSN", cell: (h) => <span className="font-mono">{h.hsn}</span> },
  { key: "items", header: "Medicines", numeric: true, cell: (h) => formatCount(h.itemCount ?? 0) },
];

const ITEM_COLUMNS: TableColumn<ItemWithoutHsn>[] = [
  {
    key: "name",
    header: "Medicine",
    cell: (i) => (
      <Link href={editItemHref(i.id ?? "")} className="underline-offset-2 hover:underline">
        {i.name}
      </Link>
    ),
  },
];

const PARTY_COLUMNS: TableColumn<PartyIssue>[] = [
  { key: "name", header: "Party", cell: (p) => <span>{p.name}{p.code && <span className="ml-2 font-mono text-[12px] text-ink-3">{p.code}</span>}</span> },
  { key: "type", header: "Type", cell: (p) => partyTypeLabel(p.partyType) },
  { key: "gstin", header: "GSTIN", cell: (p) => <span className="font-mono">{p.gstin}</span> },
  { key: "state", header: "State", cell: (p) => p.stateCode ?? "" },
  { key: "issue", header: "Problem", cell: (p) => p.message },
];

function Section({ title, count, children, testId }: { title: string; count: number; children: React.ReactNode; testId: string }) {
  return (
    <Card className="flex flex-col gap-3" data-testid={testId}>
      <div className="flex items-center justify-between gap-2">
        <h2 className="text-[13.5px] font-medium text-ink">{title}</h2>
        <Badge tint={count > 0 ? "red" : "green"}>{count > 0 ? formatCount(count) : "None"}</Badge>
      </div>
      {children}
    </Card>
  );
}

/**
 * The masters every invoice check leans on (GST-11): medicines without HSN, HSN codes in use with no GST rate today,
 * and parties whose GSTIN fails its check character or disagrees with their state. Fixing happens in those masters.
 */
export function MastersCheckPanel({ data }: { data: MastersCheck }) {
  const noHsn = data.itemsWithoutHsnCount ?? 0;
  const shown = data.itemsWithoutHsn?.length ?? 0;
  const unrated = data.unratedHsns ?? [];
  const parties = data.partyIssues ?? [];
  const allGood = noHsn === 0 && unrated.length === 0 && parties.length === 0;
  return (
    <div className="flex flex-col gap-4" data-testid="masters-check">
      {allGood && <Callout tone="success">Every active medicine has an HSN with a GST rate today, and every GSTIN checks out.</Callout>}
      <Section title="Medicines without an HSN code" count={noHsn} testId="masters-no-hsn">
        {noHsn > 0 && (
          <>
            <DataTable label="Medicines without an HSN code" rows={data.itemsWithoutHsn ?? []} getKey={(i) => i.id ?? i.name ?? ""} columns={ITEM_COLUMNS} emptyTitle="" />
            {noHsn > shown && <p className="text-[12.5px] text-ink-3">Showing the first {formatCount(shown)} of {formatCount(noHsn)}.</p>}
          </>
        )}
      </Section>
      <Section title={`HSN codes with no GST rate on ${formatDate(data.checkedOn)}`} count={unrated.length} testId="masters-unrated">
        {unrated.length > 0 && (
          <>
            <DataTable label="HSN codes with no GST rate" rows={unrated} getKey={(h) => h.hsn ?? ""} columns={HSN_COLUMNS} emptyTitle="" />
            <p className="text-[12.5px] text-ink-3">
              Add their rates in{" "}
              <Link href="/gst/settings/" className="underline underline-offset-2">
                GST configuration
              </Link>
              .
            </p>
          </>
        )}
      </Section>
      <Section title="Parties with GSTIN problems" count={parties.length} testId="masters-parties">
        {parties.length > 0 && <DataTable label="Parties with GSTIN problems" rows={parties} getKey={(p) => p.id ?? p.name ?? ""} columns={PARTY_COLUMNS} emptyTitle="" />}
      </Section>
    </div>
  );
}
