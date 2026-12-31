"use client";

import { Button } from "@marunthagam/ui";
import { downloadCsv } from "../csv";

/** Print and CSV for one statement. */
export function StatementActions({ name, rows }: { name: string; rows?: string[][] }) {
  return (
    <div className="flex flex-wrap gap-2 print:hidden">
      <Button size="sm" variant="outline" disabled={!rows} onClick={() => window.print()}>
        Print
      </Button>
      <Button size="sm" variant="outline" disabled={!rows} onClick={() => rows && downloadCsv(name, rows)} data-nav="export">
        Download CSV
      </Button>
    </div>
  );
}
