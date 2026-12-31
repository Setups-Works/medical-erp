"use client";

import Link from "next/link";
import { useMemo, useRef, useState } from "react";
import { toast } from "sonner";
import type { ImportColumnView, ImportTemplateView, ImportValidationResult } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, EmptyState, Field, Icon, Input, PageHeader, Skeleton, Wordmark, cn, formatDate } from "@marunthagam/ui";
import { checkImportFile } from "@marunthagam/validation";
import { useTheme } from "@/hooks/useTheme";
import { problemMessage } from "@/lib/problem";
import { useDownloadFailedRows, useDownloadImportTemplate, useImportTemplates, useValidateImportWorkbook } from "../queries";

const TYPE_LABEL: Record<string, string> = {
  TEXT: "Text",
  DROPDOWN: "Dropdown",
  DECIMAL: "Number",
  INTEGER: "Whole no.",
  DATE: "YYYY-MM-DD",
  GSTIN: "GSTIN (15)",
  PAN: "PAN (10)",
  PIN: "PIN (6)",
  PHONE: "Mobile (10)",
  EMAIL: "Email",
  HSN: "HSN (4/6/8)",
  FSSAI: "FSSAI (14)",
  UDYAM: "Udyam",
  IFSC: "IFSC (11)",
};

/** /admin/imports/templates (PLT-32): smart Excel templates, upload validation table, failed-rows download. */
export function ImportTemplatesScreen() {
  const { scheme, toggle } = useTheme();
  const overview = useImportTemplates();
  const downloadTemplate = useDownloadImportTemplate();
  const validateWorkbook = useValidateImportWorkbook();
  const downloadFailed = useDownloadFailedRows();

  const [selectedCode, setSelectedCode] = useState<string | null>(null);
  const [columnSearch, setColumnSearch] = useState("");
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [fileError, setFileError] = useState<string | null>(null);
  const [result, setResult] = useState<ImportValidationResult | null>(null);
  const [errorSearch, setErrorSearch] = useState("");
  const fileInputRef = useRef<HTMLInputElement | null>(null);

  const templates = overview.data?.templates ?? [];
  const activeTemplate: ImportTemplateView | undefined = useMemo(() => {
    if (!templates.length) return undefined;
    return templates.find((t) => t.code === selectedCode) ?? templates[0];
  }, [templates, selectedCode]);

  const filteredColumns = useMemo(() => {
    const cols = activeTemplate?.columns ?? [];
    const q = columnSearch.trim().toLowerCase();
    if (!q) return cols;
    return cols.filter(
      (c) =>
        (c.label ?? "").toLowerCase().includes(q) ||
        (c.hint ?? "").toLowerCase().includes(q) ||
        (c.tooltip ?? "").toLowerCase().includes(q),
    );
  }, [activeTemplate, columnSearch]);

  const filteredErrors = useMemo(() => {
    const errs = result?.errors ?? [];
    const q = errorSearch.trim().toLowerCase();
    if (!q) return errs;
    return errs.filter(
      (e) =>
        String(e.rowNumber ?? "").includes(q) ||
        (e.columnLabel ?? "").toLowerCase().includes(q) ||
        (e.message ?? "").toLowerCase().includes(q) ||
        (e.value ?? "").toLowerCase().includes(q),
    );
  }, [result, errorSearch]);

  const recentJobs = overview.data?.recentJobs ?? [];

  const handleSelectTemplate = (code: string) => {
    setSelectedCode(code);
    setColumnSearch("");
    setSelectedFile(null);
    setFileError(null);
    setResult(null);
    setErrorSearch("");
    if (fileInputRef.current) fileInputRef.current.value = "";
  };

  const handleDownloadTemplate = async (tpl: ImportTemplateView) => {
    const code = tpl.code ?? "";
    const fallbackName = tpl.fileName ?? `meno-${code.toLowerCase()}.xlsx`;
    try {
      const filename = await downloadTemplate.mutateAsync({ code, fallbackName });
      toast.success(`Downloaded ${filename}`);
    } catch (e) {
      toast.error(problemMessage(e, "Could not download this template."));
    }
  };

  const handleFileChange = (file: File | null) => {
    setSelectedFile(file);
    setResult(null);
    setFileError(file ? checkImportFile(file) : null);
  };

  const handleValidate = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!activeTemplate?.code) return;
    const problem = checkImportFile(selectedFile);
    if (problem) {
      setFileError(problem);
      return;
    }
    setFileError(null);
    try {
      const res = await validateWorkbook.mutateAsync({ code: activeTemplate.code, file: selectedFile! });
      setResult(res);
      if ((res.failedRows ?? 0) === 0) {
        toast.success(`All ${res.validRows ?? 0} rows passed validation.`);
      } else {
        toast.warning(`${res.failedRows} row(s) need fixes before importing.`);
      }
    } catch (err) {
      toast.error(problemMessage(err, "Could not validate this workbook."));
    }
  };

  const handleDownloadFailedRows = async (jobId: string, templateCode: string) => {
    const fallbackName = `meno-${templateCode.toLowerCase().replace(/_/g, "-")}-failed-rows.xlsx`;
    try {
      const filename = await downloadFailed.mutateAsync({ jobId, fallbackName });
      toast.success(`Downloaded ${filename}`);
    } catch (err) {
      toast.error(problemMessage(err, "Could not download failed rows."));
    }
  };

  return (
    <div className="flex min-h-dvh flex-col bg-paper">
      <header className="flex h-12 items-center justify-between border-b border-line px-4 sm:px-6">
        <div className="flex items-center gap-3">
          <Link href="/dashboard/" className="rounded-tab" aria-label="Marunthagam home">
            <Wordmark size={24} />
          </Link>
          <span className="text-[12.5px] text-ink-4">/</span>
          <span className="text-[13px] font-medium text-ink-2">Administration · Import templates</span>
        </div>
        <div className="flex items-center gap-2">
          <Link
            href="/dashboard/"
            className="inline-flex h-8 items-center gap-1.5 rounded-ctl px-2.5 text-[13px] text-ink-2 hover:bg-hover hover:text-ink"
          >
            <Icon name="arrow-left" />
            <span className="hidden sm:inline">Dashboard</span>
          </Link>
          <Button variant="ghost" size="icon" onClick={toggle} aria-label={scheme === "dark" ? "Switch to light" : "Switch to dark"}>
            <Icon name={scheme === "dark" ? "sun" : "moon"} />
          </Button>
        </div>
      </header>

      <main className="mx-auto w-full max-w-[1280px] flex-1 px-4 py-6 sm:px-6">
        <PageHeader
          eyebrow="Administration · Imports"
          title="Import templates"
          description="Download Excel templates with grey example hints, ≤ 255-character cell tooltips, defaults, locked dropdown master data, and in-sheet validation. Upload a filled workbook to review row errors and download only failed rows."
          actions={
            activeTemplate ? (
              <Button
                onClick={() => void handleDownloadTemplate(activeTemplate)}
                loading={downloadTemplate.isPending}
                data-testid="download-active-template"
              >
                <Icon name="download" />
                Download {activeTemplate.sheetName} (.xlsx)
              </Button>
            ) : undefined
          }
        />

        {overview.isPending && (
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
            <Skeleton className="h-36" />
            <Skeleton className="h-36" />
            <Skeleton className="h-36" />
            <Skeleton className="h-36" />
          </div>
        )}

        {overview.error && (
          <Callout
            tone="critical"
            title="Could not load import templates"
            action={
              <Button variant="outline" size="sm" onClick={() => void overview.refetch()}>
                <Icon name="refresh" />
                Try again
              </Button>
            }
          >
            {problemMessage(overview.error, "Check your connection and try again.")}
          </Callout>
        )}

        {overview.data && activeTemplate && (
          <div className="space-y-5">
            <section aria-label="Available templates" className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
              {templates.map((tpl) => {
                const selected = tpl.code === activeTemplate.code;
                const cols = tpl.columns ?? [];
                const requiredCount = cols.filter((c) => c.required).length;
                const dropdownCount = cols.filter((c) => c.type === "DROPDOWN").length;
                return (
                  <button
                    key={tpl.code}
                    type="button"
                    onClick={() => handleSelectTemplate(tpl.code ?? "")}
                    data-testid={`template-card-${tpl.code}`}
                    className={cn(
                      "flex flex-col items-start gap-2 rounded-card p-4 text-left transition-[background-color,box-shadow] duration-150",
                      selected ? "bg-accent-wash shadow-[inset_0_0_0_1.5px_var(--ink)]" : "bg-raised shadow-[inset_0_0_0_1px_var(--line)] hover:bg-hover",
                    )}
                  >
                    <div className="flex w-full items-center justify-between gap-2">
                      <span className="inline-flex items-center gap-1.5 text-[13.5px] font-semibold text-ink">
                        <Icon name="file-spreadsheet" className="text-ink-3" />
                        {tpl.name}
                      </span>
                      <Badge tint={selected ? "blue" : "slate"}>{tpl.phase}</Badge>
                    </div>
                    <p className="line-clamp-2 text-[12.5px] text-ink-3">{tpl.description}</p>
                    <div className="mt-auto flex flex-wrap items-center gap-3 pt-1 font-mono text-[11.5px] tabular-nums text-ink-3">
                      <span>{cols.length} cols</span>
                      <span>{requiredCount} required</span>
                      <span>{dropdownCount} dropdowns</span>
                    </div>
                  </button>
                );
              })}
            </section>

            <div className="grid grid-cols-1 gap-5 lg:grid-cols-12">
              <Card className="space-y-4 lg:col-span-5">
                <div>
                  <h2 className="text-[15px] font-semibold text-ink">Upload &amp; dry-run validate</h2>
                  <p className="mt-1 text-[13px] text-ink-3">
                    Validate <span className="font-medium text-ink">{activeTemplate.name}</span> before importing. No master records are written during dry-run validation.
                  </p>
                </div>

                <form onSubmit={handleValidate} className="space-y-3" noValidate>
                  <Field
                    label="Filled Excel workbook (.xlsx)"
                    hint="Keep Row 1 headers intact. Grey Row 2 hints and untouched default rows are skipped automatically."
                    error={fileError ?? undefined}
                  >
                    <input
                      ref={fileInputRef}
                      id="import-workbook-file"
                      type="file"
                      accept=".xlsx,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                      data-testid="import-file-input"
                      onChange={(e) => handleFileChange(e.target.files?.[0] ?? null)}
                      className="block w-full rounded-ctl bg-side px-3 py-2 text-[13px] text-ink shadow-[inset_0_0_0_1px_var(--line-2)] file:mr-3 file:rounded-tab file:border-0 file:bg-sunken file:px-2.5 file:py-1 file:text-[12px] file:font-medium file:text-ink hover:file:bg-hover"
                    />
                  </Field>

                  <div className="flex flex-wrap items-center gap-2">
                    <Button
                      type="submit"
                      variant="outline"
                      loading={validateWorkbook.isPending}
                      data-testid="validate-workbook-btn"
                    >
                      <Icon name="upload" />
                      Validate workbook
                    </Button>
                    {result?.failedRowsDownloadAvailable && result.jobId && (
                      <Button
                        type="button"
                        variant="outline"
                        loading={downloadFailed.isPending}
                        onClick={() => void handleDownloadFailedRows(result.jobId!, result.templateCode ?? activeTemplate.code ?? "")}
                        data-testid="download-failed-rows-btn"
                      >
                        <Icon name="download" />
                        Download failed rows ({result.failedRows})
                      </Button>
                    )}
                  </div>
                </form>

                {result && (
                  <div className="space-y-3 border-t border-line pt-4" data-testid="validation-summary">
                    <div className="grid grid-cols-3 gap-2">
                      <div className="rounded-tile bg-side p-2.5 shadow-[inset_0_0_0_1px_var(--line)]">
                        <p className="text-[11.5px] text-ink-3">Checked rows</p>
                        <p className="mt-0.5 font-mono text-[18px] font-semibold tabular-nums text-ink">{result.totalRows ?? 0}</p>
                      </div>
                      <div className="rounded-tile bg-side p-2.5 shadow-[inset_0_0_0_1px_var(--line)]">
                        <p className="text-[11.5px] text-ink-3">Valid</p>
                        <p className="mt-0.5 font-mono text-[18px] font-semibold tabular-nums text-success">{result.validRows ?? 0}</p>
                      </div>
                      <div className="rounded-tile bg-side p-2.5 shadow-[inset_0_0_0_1px_var(--line)]">
                        <p className="text-[11.5px] text-ink-3">Failed</p>
                        <p
                          className={cn(
                            "mt-0.5 font-mono text-[18px] font-semibold tabular-nums",
                            (result.failedRows ?? 0) > 0 ? "text-critical" : "text-ink",
                          )}
                        >
                          {result.failedRows ?? 0}
                        </p>
                      </div>
                    </div>

                    {(result.failedRows ?? 0) === 0 ? (
                      <Callout tone="success" title="Workbook is ready">
                        All {result.validRows} rows passed validation with zero errors.
                      </Callout>
                    ) : (
                      <Callout tone="warning" title={`${result.failedRows} row(s) have errors`}>
                        Review the row-numbered error table or download the failed-rows workbook to fix only the broken rows.
                      </Callout>
                    )}
                  </div>
                )}

                <div className="border-t border-line pt-4">
                  <h3 className="text-[13px] font-semibold text-ink">Built-in workbook safeguards</h3>
                  <ul className="mt-2 space-y-1.5 text-[12.5px] text-ink-3">
                    <li className="flex items-start gap-2">
                      <Icon name="check" className="mt-0.5 size-3.5 text-success" />
                      <span>Row 2 holds italic grey hint examples so staff know the exact format.</span>
                    </li>
                    <li className="flex items-start gap-2">
                      <Icon name="check" className="mt-0.5 size-3.5 text-success" />
                      <span>Every column carries a cell tooltip (≤ 255 chars) and starter defaults.</span>
                    </li>
                    <li className="flex items-start gap-2">
                      <Icon name="check" className="mt-0.5 size-3.5 text-success" />
                      <span>Dropdowns point to the hidden, locked <code className="font-mono text-ink">_MasterData</code> tab.</span>
                    </li>
                    <li className="flex items-start gap-2">
                      <Icon name="check" className="mt-0.5 size-3.5 text-success" />
                      <span>Excel <code className="font-mono text-ink">STOP</code> validation blocks bad entries while typing.</span>
                    </li>
                  </ul>
                </div>
              </Card>

              <div className="space-y-5 lg:col-span-7">
                {result && (result.errors?.length ?? 0) > 0 && (
                  <Card className="space-y-3" data-testid="validation-errors-card">
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <div>
                        <h2 className="text-[15px] font-semibold text-ink">Row-level errors</h2>
                        <p className="text-[12.5px] text-ink-3">
                          {result.errors?.length} issue(s) across {result.failedRows} row(s) in <span className="font-mono text-ink">{result.fileName}</span>
                        </p>
                      </div>
                      <div className="w-full sm:w-56">
                        <Input
                          value={errorSearch}
                          onChange={(e) => setErrorSearch(e.target.value)}
                          placeholder="Filter by row, column, message…"
                          aria-label="Filter row errors"
                        />
                      </div>
                    </div>

                    <div className="overflow-x-auto rounded-tile shadow-[inset_0_0_0_1px_var(--line)]">
                      <table className="w-full border-collapse text-left text-[13px]">
                        <thead className="bg-side text-[12px] font-medium text-ink-3">
                          <tr className="border-b border-line">
                            <th className="px-3 py-2 text-right font-mono">Row #</th>
                            <th className="px-3 py-2">Column</th>
                            <th className="px-3 py-2">Value</th>
                            <th className="px-3 py-2">What to fix</th>
                          </tr>
                        </thead>
                        <tbody className="divide-y divide-line">
                          {filteredErrors.map((err, idx) => (
                            <tr key={`${err.rowNumber}-${err.columnKey}-${idx}`} className="hover:bg-hover">
                              <td className="px-3 py-2 text-right font-mono tabular-nums text-ink">{err.rowNumber}</td>
                              <td className="px-3 py-2 font-medium text-ink">{err.columnLabel}</td>
                              <td className="px-3 py-2 font-mono text-[12px] text-ink-3">{err.value || "—"}</td>
                              <td className="px-3 py-2 text-critical">{err.message}</td>
                            </tr>
                          ))}
                        </tbody>
                      </table>
                    </div>
                  </Card>
                )}

                <Card className="space-y-3">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div>
                      <h2 className="text-[15px] font-semibold text-ink">
                        {activeTemplate.name} — columns ({activeTemplate.columns?.length ?? 0})
                      </h2>
                      <p className="text-[12.5px] text-ink-3">
                        Sheet <code className="font-mono text-ink">{activeTemplate.sheetName}</code> · File <code className="font-mono text-ink">{activeTemplate.fileName}</code>
                      </p>
                    </div>
                    <div className="w-full sm:w-56">
                      <Input
                        value={columnSearch}
                        onChange={(e) => setColumnSearch(e.target.value)}
                        placeholder="Search columns…"
                        aria-label="Search template columns"
                      />
                    </div>
                  </div>

                  <div className="overflow-x-auto rounded-tile shadow-[inset_0_0_0_1px_var(--line)]">
                    <table className="w-full border-collapse text-left text-[13px]">
                      <thead className="bg-side text-[12px] font-medium text-ink-3">
                        <tr className="border-b border-line">
                          <th className="px-3 py-2">Column</th>
                          <th className="px-3 py-2">Type</th>
                          <th className="px-3 py-2">Default</th>
                          <th className="px-3 py-2">Grey hint &amp; cell tooltip</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-line">
                        {filteredColumns.map((col) => (
                          <ColumnRow key={col.key} col={col} />
                        ))}
                      </tbody>
                    </table>
                    {filteredColumns.length === 0 && <EmptyState title="No columns match that search." />}
                  </div>
                </Card>

                {recentJobs.length > 0 && (
                  <Card className="space-y-3" data-testid="recent-jobs-card">
                    <h2 className="text-[15px] font-semibold text-ink">Recent validation runs</h2>
                    <div className="overflow-x-auto rounded-tile shadow-[inset_0_0_0_1px_var(--line)]">
                      <table className="w-full border-collapse text-left text-[13px]">
                        <thead className="bg-side text-[12px] font-medium text-ink-3">
                          <tr className="border-b border-line">
                            <th className="px-3 py-2">Template</th>
                            <th className="px-3 py-2">File</th>
                            <th className="px-3 py-2 text-right font-mono">Valid / Total</th>
                            <th className="px-3 py-2 text-right font-mono">Failed</th>
                            <th className="px-3 py-2">When</th>
                            <th className="px-3 py-2 text-right">Action</th>
                          </tr>
                        </thead>
                        <tbody className="divide-y divide-line">
                          {recentJobs.map((job) => (
                            <tr key={job.jobId} className="hover:bg-hover">
                              <td className="px-3 py-2 font-mono text-[12px] text-ink">{job.templateCode}</td>
                              <td className="px-3 py-2 text-ink-2">{job.fileName}</td>
                              <td className="px-3 py-2 text-right font-mono tabular-nums text-ink">
                                {job.validRows}/{job.totalRows}
                              </td>
                              <td className="px-3 py-2 text-right font-mono tabular-nums text-ink">
                                {(job.failedRows ?? 0) > 0 ? <Badge tint="red">{job.failedRows}</Badge> : <Badge tint="green">0</Badge>}
                              </td>
                              <td className="px-3 py-2 text-[12px] text-ink-3">
                                {job.createdAt ? formatDate(job.createdAt) : "—"}
                              </td>
                              <td className="px-3 py-2 text-right">
                                {(job.failedRows ?? 0) > 0 && job.jobId ? (
                                  <Button
                                    variant="ghost"
                                    size="sm"
                                    onClick={() => void handleDownloadFailedRows(job.jobId!, job.templateCode ?? "IMPORT")}
                                  >
                                    <Icon name="download" />
                                    Failed rows
                                  </Button>
                                ) : (
                                  <span className="text-[12px] text-ink-4">Clean</span>
                                )}
                              </td>
                            </tr>
                          ))}
                        </tbody>
                      </table>
                    </div>
                  </Card>
                )}
              </div>
            </div>
          </div>
        )}
      </main>
    </div>
  );
}

function ColumnRow({ col }: { col: ImportColumnView }) {
  const options = col.options ?? [];
  return (
    <tr className="align-top hover:bg-hover">
      <td className="px-3 py-2.5">
        <div className="flex flex-wrap items-center gap-1.5">
          <span className="font-medium text-ink">{col.label}</span>
          {col.required && <Badge tint="amber">Required</Badge>}
        </div>
      </td>
      <td className="px-3 py-2.5 font-mono text-[12px] text-ink-3">
        {TYPE_LABEL[col.type ?? "TEXT"] ?? col.type}
      </td>
      <td className="px-3 py-2.5 font-mono text-[12px] text-ink">
        {col.defaultValue || <span className="text-ink-4">—</span>}
      </td>
      <td className="px-3 py-2.5">
        <p className="font-mono text-[12px] italic text-ink-4">{col.hint}</p>
        <p className="mt-0.5 text-[12.5px] text-ink-2">{col.tooltip}</p>
        {options.length > 0 && (
          <p className="mt-1 text-[11.5px] text-ink-3">
            Dropdown ({options.length}):{" "}
            <span className="font-mono text-ink-2">
              {options
                .slice(0, 5)
                .map((o) => o.code)
                .join(", ")}
              {options.length > 5 ? ` +${options.length - 5} more` : ""}
            </span>
          </p>
        )}
      </td>
    </tr>
  );
}
