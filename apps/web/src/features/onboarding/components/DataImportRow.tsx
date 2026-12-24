"use client";

import Link from "next/link";
import type { ImportTypeView } from "@marunthagam/api-client";
import { Badge, Button } from "@marunthagam/ui";
import { DownloadButton } from "@/features/imports/components/DownloadButton";
import { StatusBadge } from "@/features/imports/components/StatusBadge";
import { useImportJobs, fetchTemplate } from "@/features/imports/queries";

/** One kind of data to bring in: its template, a link to import it in the Import centre, and where the last import stands. */
export function DataImportRow({ type, source }: { type: ImportTypeView; source?: string }) {
  const code = type.type ?? "";
  const jobs = useImportJobs({ type: code }, 0, Boolean(code));
  const last = jobs.data?.items?.[0];
  return (
    <li className="flex flex-wrap items-center gap-x-4 gap-y-2 px-4 py-3" data-testid={`data-type-${code}`}>
      <span className="min-w-0 flex-1 basis-48">
        <span className="block text-[13.5px] font-medium text-ink">{type.label}</span>
        {last ? (
          <span className="mt-1 flex flex-wrap items-center gap-2 text-[12.5px] text-ink-3">
            <StatusBadge status={last.status} />
            <span>{`${last.validRows ?? 0} ready, ${last.errorRows ?? 0} with problems`}</span>
          </span>
        ) : (
          <span className="block text-[12.5px] text-ink-3">Nothing imported yet.</span>
        )}
      </span>
      {type.allowed ? (
        <>
          <DownloadButton label="Template" fileName={`${code}-template.csv`} fetcher={() => fetchTemplate(code)} testId={`data-template-${code}`} />
          <Link href={`/admin/imports/?type=${encodeURIComponent(code)}${source ? `&source=${encodeURIComponent(source)}` : ""}`} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10" data-testid={`data-import-${code}`}>
            Import
          </Link>
        </>
      ) : (
        <Badge tint="slate">You don&rsquo;t have permission</Badge>
      )}
    </li>
  );
}
