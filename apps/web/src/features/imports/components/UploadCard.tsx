"use client";

import { useRef, useState } from "react";
import { useSearchParams } from "next/navigation";
import type { ImportJobView, ImportTypeView } from "@marunthagam/api-client";
import { Badge, Button, Callout, Checkbox, Field, Icon, Input, Select, cn, formatCount, formatFileSize } from "@marunthagam/ui";
import { fetchTemplate, useImportSources, useUploadImport } from "../queries";
import { ACCEPT, fileProblem, firstFile, importMessage } from "../utils";
import { DownloadButton } from "./DownloadButton";

const OURS = "ours";

/** Why upload is off, in words, or null when this person may import this type. */
function lockedReason(type: ImportTypeView, canManage: boolean): string | null {
  if (!canManage) return "You can see imports but not start one. Ask the business owner for access.";
  if (!type.allowed) return `You don't have permission to import ${type.label.toLowerCase()}. Ask the business owner for access.`;
  return null;
}

/**
 * Step 1 of an import: what the file must contain (every column, its help and an example come from the API), the
 * template, and the file. Nothing is added to the pharmacy's data by uploading: the file is only checked.
 */
export function UploadCard({ type, canManage, onUploaded }: { type: ImportTypeView; canManage: boolean; onUploaded: (job: ImportJobView) => void }) {
  const upload = useUploadImport();
  const input = useRef<HTMLInputElement>(null);
  const [file, setFile] = useState<File | null>(null);
  const [dragging, setDragging] = useState(false);
  const [createMissing, setCreateMissing] = useState(false);
  // /admin/migration links here with the program already chosen.
  const requested = useSearchParams().get("source");
  const [chosen, setSource] = useState(requested ?? OURS);
  const sources = useImportSources();
  const fromOther = sources.data?.enabled ? (sources.data.items ?? []) : [];
  const source = fromOther.some((s) => s.code === chosen) ? chosen : OURS;
  const locked = lockedReason(type, canManage);
  const problem = file ? fileProblem(file, type) : null;

  const choose = (f: File | null) => {
    upload.reset();
    setFile(f);
  };
  const send = async () => {
    if (!file || problem || locked) return;
    try {
      onUploaded(await upload.mutateAsync({ type: type.type, file, createMissing: type.canCreateMasters && createMissing, source: source === OURS ? undefined : source }));
    } catch {
      /* shown from upload.error */
    }
  };

  return (
    <section className="flex flex-col gap-4 rounded-card bg-raised p-4 shadow-[inset_0_0_0_1px_var(--line)]" aria-label="Upload a file" data-testid="upload-card">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="min-w-0">
          <h2 className="text-[16px] font-medium text-ink">Upload a file</h2>
          <p className="mt-0.5 text-[13px] text-ink-3">
            CSV or Excel (.xlsx), up to {formatFileSize(type.maxFileBytes)} and {formatCount(type.maxRows)} rows. The file is checked first; nothing is added until you approve.
          </p>
        </div>
        <DownloadButton label="Download template" fileName={`${type.type}-template.csv`} fetcher={() => fetchTemplate(type.type)} testId="download-template" />
      </div>

      <ul className="grid gap-x-6 gap-y-2 sm:grid-cols-2" aria-label="Columns" data-testid="import-columns">
        {type.columns.map((c) => (
          <li key={c.key} className="flex min-w-0 flex-col gap-0.5 text-[13px]">
            <span className="flex flex-wrap items-center gap-2">
              <span className="font-medium text-ink">{c.label}</span>
              <Badge tint={c.required ? "amber" : "slate"}>{c.required ? "Required" : "Optional"}</Badge>
            </span>
            {c.help && <span className="text-ink-3">{c.help}</span>}
            {c.example && (
              <span className="text-ink-3">
                e.g. <span className="font-mono text-[12.5px] text-ink-2">{c.example}</span>
              </span>
            )}
          </li>
        ))}
      </ul>

      {locked ? (
        <Callout tone="info" title="Upload is off">
          <span data-testid="upload-locked">{locked}</span>
        </Callout>
      ) : (
        <div className="flex flex-col gap-3">
          <div
            onDragOver={(e) => {
              e.preventDefault();
              setDragging(true);
            }}
            onDragLeave={() => setDragging(false)}
            onDrop={(e) => {
              e.preventDefault();
              setDragging(false);
              choose(firstFile(e.dataTransfer.files));
            }}
            className={cn("flex flex-col items-center gap-2 rounded-tile border border-dashed border-line-2 px-4 py-6 text-center", dragging && "bg-hover")}
            data-testid="import-dropzone"
          >
            <Icon name="upload" className="size-5 text-ink-3" />
            {file ? (
              <p className="flex flex-wrap items-center justify-center gap-2 text-[13.5px] text-ink">
                <Icon name="file" className="text-ink-3" />
                <span className="font-medium break-all" data-testid="import-file-name">
                  {file.name}
                </span>
                <span className="text-ink-3">{formatFileSize(file.size)}</span>
              </p>
            ) : (
              <p className="text-[13.5px] text-ink-3">Drop a file here, or choose one.</p>
            )}
            {/* w-px replaces the shared Input's w-full, which beat sr-only and pushed the page 132px sideways. */}
            <Input ref={input} type="file" accept={ACCEPT} className="sr-only w-px" tabIndex={-1} aria-label="Import file" onChange={(e) => choose(firstFile(e.target.files))} data-testid="import-file-input" />
            <Button variant="outline" onClick={() => input.current?.click()} data-testid="choose-file">
              {file ? "Choose another file" : "Choose file"}
            </Button>
          </div>
          {problem && (
            <p role="alert" className="text-[13px] text-critical" data-testid="import-file-problem">
              {problem}
            </p>
          )}
          {fromOther.length > 0 && (
            <Field label="This file is from" hint="Our template, or an export from your old software. The columns are read by the names that software uses; check the review before you approve.">
              <Select value={source} onValueChange={setSource} options={[{ value: OURS, label: "Our template" }, ...fromOther.map((s) => ({ value: s.code ?? "", label: s.label ?? "" }))]} data-testid="import-source" />
            </Field>
          )}
          {type.canCreateMasters && (
            <label className="flex min-h-8 cursor-pointer items-start gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
              <Checkbox className="mt-0.5" checked={createMissing} onChange={(e) => setCreateMissing(e.target.checked)} data-testid="create-missing" />
              <span>
                <span className="block">Create missing manufacturers</span>
                <span className="block text-[12.5px] text-ink-3">Names that aren&rsquo;t in your list are shown as &ldquo;will be created&rdquo; to review before you approve. Off: those rows are errors.</span>
              </span>
            </label>
          )}
          {upload.isError && <Callout tone="critical">{importMessage(upload.error, "Couldn't upload the file. Try again.")}</Callout>}
          <div>
            <Button onClick={() => void send()} disabled={!file || Boolean(problem)} loading={upload.isPending} data-testid="upload-submit">
              {upload.isPending ? "Uploading and checking" : "Upload and check"}
            </Button>
          </div>
        </div>
      )}
    </section>
  );
}
