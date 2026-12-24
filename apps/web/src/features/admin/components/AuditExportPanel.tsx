"use client";

import { useState } from "react";
import { Button, Callout, Card, DatePicker, Field, Select } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useExportAudit } from "@/features/reports/queries";
import { dayRange } from "@/features/reports/utils";

const FORMATS = [
  { value: "CSV", label: "CSV (opens in Excel)" },
  { value: "JSON", label: "JSON (for other systems)" },
];

/** Download the audit log (ADM-18): a period and a format. Each entry carries its chain number and hash. */
export function AuditExportPanel() {
  const exporter = useExportAudit();
  const [format, setFormat] = useState<"CSV" | "JSON">("CSV");
  const [fromDay, setFromDay] = useState("");
  const [toDay, setToDay] = useState("");
  const [done, setDone] = useState<string | null>(null);

  const download = async () => {
    setDone(null);
    try {
      setDone(await exporter.mutateAsync({ format, ...dayRange(fromDay, toDay) }));
    } catch {
      // the error shows below from the mutation
    }
  };

  return (
    <Card className="flex max-w-3xl flex-col gap-4 p-4" data-testid="audit-export">
      <div>
        <h2 className="text-[15px] font-medium text-ink">Download the audit log</h2>
        <p className="text-[13px] text-ink-3">Oldest first, with each entry&rsquo;s number and hash. A very long period may be cut short; pick a shorter one to get the rest. The download is recorded in the log.</p>
      </div>
      <div className="grid gap-3 sm:grid-cols-3">
        <Field label="From">
          <DatePicker value={fromDay} max={toDay || undefined} onChange={setFromDay} placeholder="Start" />
        </Field>
        <Field label="To">
          <DatePicker value={toDay} min={fromDay || undefined} onChange={setToDay} placeholder="Today" />
        </Field>
        <Field label="File type">
          <Select value={format} onValueChange={(v) => setFormat(v as "CSV" | "JSON")} options={FORMATS} />
        </Field>
      </div>
      {exporter.isError && <Callout tone="critical">{problemMessage(exporter.error, "Couldn't download the audit log.")}</Callout>}
      {done && <Callout tone="success">Downloaded {done}.</Callout>}
      <div>
        <Button onClick={() => void download()} loading={exporter.isPending} data-testid="audit-download">
          Download
        </Button>
      </div>
    </Card>
  );
}
