"use client";

import type { ExportFieldClass } from "@marunthagam/api-client";
import { Badge, Callout, DataTable, type TableColumn } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useExportFields, useExportOptions } from "../queries";
import { CLASS_TINT } from "../utils";

/** Data classification (SEC-11): the five classes and which need approval, then the class of each classed field. A field that is not listed is internal. */
export function ClassesPanel() {
  const options = useExportOptions();
  const fields = useExportFields();
  const columns: TableColumn<ExportFieldClass>[] = [
    { key: "source", header: "Export", cell: (r) => r.sourceLabel },
    { key: "column", header: "Field", cell: (r) => r.column },
    { key: "class", header: "Class", cell: (r) => <Badge tint={CLASS_TINT[r.dataClass ?? "INTERNAL"]}>{r.dataClassLabel}</Badge> },
  ];
  return (
    <div className="flex flex-col gap-4" data-testid="export-classes">
      <ul className="flex flex-wrap gap-2" aria-label="Data classes">
        {(options.data?.classes ?? []).map((c) => (
          <li key={c.code}><Badge tint={CLASS_TINT[c.code ?? "INTERNAL"]}>{c.label}{c.approvalRequired ? ": needs approval" : ""}</Badge></li>
        ))}
      </ul>
      <p className="text-[12.5px] text-ink-3">Every export file carries who took it and when. A person who may export restricted data themselves, and a business that switched approval off in Settings, skip the approval; the watermark and the audit entry stay.</p>
      {fields.isError ? <Callout tone="critical">{problemMessage(fields.error, "Couldn’t load the classes.")}</Callout> : (
        <DataTable label="Data class of each field" rows={fields.data ?? []} getKey={(r) => `${r.sourceCode}/${r.column}`} columns={columns} loading={fields.isPending} emptyTitle="No field is classed." data-testid="export-fields" />
      )}
    </div>
  );
}
