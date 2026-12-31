"use client";

import { useEffect, useRef, useState, type ComponentType } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { Badge, Button, Callout, Card, DatePicker, Field, Input, PageHeader, Select, Skeleton, isoDateInZone } from "@marunthagam/ui";
import { searchTerm } from "@/features/catalog/utils";
import { useSuppliers } from "@/features/party/queries";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { useCreatePurchaseInvoice } from "../entryQueries";
import { useImportMapping, useSaveImportMapping } from "../importQueries";
import { downloadInboxFile, useInboxBill } from "../inboxQueries";
import { readImagesTable, readScannedPdfTable } from "../ocrTable";
import { readPdfTable } from "../pdfTable";
import { triggerBlobDownload } from "@/features/admin/imports/queries";
import { codeKey, guessColumns, lineProblems, mapRows, parseCsv, templateCsv, toEntryLine } from "../importUtils";
import { ImportCodeRow, type Chosen } from "./ImportCodeRow";
import type { OnboardProps } from "./OnboardMedicines";
import { SearchPicker } from "./SearchPicker";
import { useDocEyebrow } from "@/features/branches/useDocEyebrow";

const PERMISSION = "purchase.import.manage";
const STEPS = ["File", "Columns", "Medicines", "Review"] as const;
const NONE = "none";

function Steps({ at }: { at: number }) {
  return (
    <ol className="flex flex-wrap gap-2" aria-label="Steps" data-testid="import-steps">
      {STEPS.map((s, i) => (
        <li key={s} aria-current={i === at ? "step" : undefined}>
          <Badge tint={i === at ? "blue" : i < at ? "green" : "slate"}>{`${i + 1}. ${s}`}</Badge>
        </li>
      ))}
    </ol>
  );
}

/** The bill wizard: file, columns, medicines, review and draft. {@code Medicines} replaces the matching list (MKT-09 adds new medicines there). */
export function BillWizard({ Medicines }: { Medicines?: ComponentType<OnboardProps> }) {
  const [step, setStep] = useState(0);
  const [supplier, setSupplier] = useState<{ id: string; name: string } | null>(null);
  const [supplierText, setSupplierText] = useState("");
  const supplierHits = useSuppliers({ q: searchTerm(useDebouncedValue(supplierText)), active: true }, 0);
  const [table, setTable] = useState<string[][] | null>(null);
  const [fileName, setFileName] = useState("");
  const [fileError, setFileError] = useState<string | null>(null);
  const [columns, setColumns] = useState<Record<string, string>>({});
  const [chosen, setChosen] = useState<Record<string, Chosen>>({});
  const fileInput = useRef<HTMLInputElement>(null);
  const router = useRouter();
  const create = useCreatePurchaseInvoice();
  const draftKey = useIdempotencyKey();
  const [invoiceNo, setInvoiceNo] = useState("");
  const [invoiceDate, setInvoiceDate] = useState(() => isoDateInZone("Asia/Kolkata"));
  const [draftError, setDraftError] = useState<string | null>(null);
  const [reading, setReading] = useState(false);
  const mapping = useImportMapping(supplier?.id ?? "");
  const save = useSaveImportMapping(supplier?.id ?? "");

  const fields = mapping.data?.fields ?? [];
  const maxItems = mapping.data?.maxItems ?? 0;
  const headers = table?.[0] ?? [];
  const lines = table ? mapRows(table, columns) : [];
  const codes = new Map<string, { code: string; name: string; row: number }>();
  for (const l of lines) {
    const key = codeKey(l.supplierCode ?? "");
    if (key && !codes.has(key)) codes.set(key, { code: (l.supplierCode ?? "").trim(), name: l.itemName ?? "", row: Number(l.rowNumber) });
  }
  const unmatched = [...codes.keys()].filter((k) => !chosen[k]).length;
  const choose = (key: string, v: Chosen | undefined) => setChosen((now) => { const next = { ...now }; if (v) next[key] = v; else delete next[key]; return next; });
  const missing = fields.filter((f) => f.required && !columns[f.key ?? ""]);

  const readFile = async (file: File | undefined) => {
    setFileError(null);
    setTable(null);
    if (!file) return;
    setFileName(file.name);
    let rows: string[][];
    const explain = (e: unknown, what: string) => {
      const reason = e instanceof Error ? e.message : "";
      return reason === "NO_TEXT" ? `No text could be read from this ${what}. Attach it to the invoice and key the lines, or ask the distributor for a CSV.` : reason === "NO_TABLE" ? `Couldn't find the table of medicines in this ${what}. Ask the distributor for a CSV, or key the lines in.` : `Couldn't read this ${what}.`;
    };
    if (/\.pdf$/i.test(file.name)) {
      try {
        rows = await readPdfTable(file);
      } catch (e) {
        if (!(e instanceof Error) || e.message !== "NO_TEXT") return setFileError(explain(e, "PDF"));
        // A PDF that is only a picture of a page: read it like a photo.
        setReading(true);
        try {
          rows = await readScannedPdfTable(file);
        } catch (e2) {
          return setFileError(explain(e2, "PDF"));
        } finally {
          setReading(false);
        }
      }
    } else if (/\.(png|jpe?g)$/i.test(file.name)) {
      setReading(true);
      try {
        rows = await readImagesTable([file]);
      } catch (e) {
        return setFileError(explain(e, "photo"));
      } finally {
        setReading(false);
      }
    } else if (/\.csv$/i.test(file.name)) {
      rows = parseCsv(await file.text());
    } else {
      return setFileError("Choose a CSV, a PDF or a photo (JPEG or PNG). From Excel, use Save as and pick CSV.");
    }
    if (rows.length < 2) return setFileError("This file has no lines under its header.");
    setTable(rows);
  };

  // From the purchase inbox: the emailed file (and its supplier, when known) is already chosen.
  const [inboxId, setInboxId] = useState("");
  useEffect(() => setInboxId(new URLSearchParams(window.location.search).get("inbox") ?? ""), []);
  const inbox = useInboxBill(inboxId).data;
  const loaded = useRef("");
  useEffect(() => {
    if (!inbox?.id || !inbox.hasFile || loaded.current === inbox.id) return;
    loaded.current = inbox.id;
    if (inbox.supplierId) setSupplier({ id: inbox.supplierId, name: inbox.supplierName ?? "" });
    void downloadInboxFile(inbox.id)
      .then((blob) => readFile(new File([blob], inbox.fileName ?? "bill.csv")))
      .catch((e: unknown) => setFileError(problemMessage(e, "Couldn't open the emailed file.")));
  });

  const toColumns = () => {
    setColumns(guessColumns(headers, mapping.data?.columns ?? {}, fields.map((f) => f.key ?? "")));
    setStep(1);
  };
  const toMedicines = () => {
    const remembered: Record<string, Chosen> = {};
    for (const i of mapping.data?.items ?? []) {
      if (i.usable && i.supplierCode && i.itemId) remembered[i.supplierCode] = { itemId: i.itemId, itemName: i.itemName ?? "" };
    }
    setChosen((now) => ({ ...remembered, ...now }));
    setStep(2);
  };
  const toReview = async () => {
    const items = [...codes.keys()].flatMap((k) => (chosen[k] ? [{ supplierCode: k, itemId: chosen[k]!.itemId }] : []));
    try {
      await save.mutateAsync({ columns, items });
      setStep(3);
    } catch {
      /* shown from save.error */
    }
  };

  const ready = lines.flatMap((l) => {
    const medicine = chosen[codeKey(l.supplierCode ?? "")];
    return medicine && lineProblems(l).length === 0 ? [toEntryLine(l, medicine.itemId)] : [];
  });
  const createDraft = async () => {
    setDraftError(null);
    if (!supplier || invoiceNo.trim() === "") return setDraftError("Enter the supplier's invoice number.");
    try {
      const saved = await create.mutateAsync({ idempotencyKey: draftKey.get(), body: { supplierId: supplier.id, supplierInvoiceNo: invoiceNo.trim(), supplierInvoiceDate: invoiceDate, lines: ready } });
      draftKey.reset();
      router.push(`/purchase/invoices/new/?id=${saved.id}`);
    } catch (e) {
      draftKey.reset();
      setDraftError(problemMessage(e, "Couldn't create the draft."));
    }
  };

  return (
    <div className="flex flex-col gap-4">
      <Steps at={step} />
      {step === 0 && (
        <Card className="flex flex-col gap-4" data-testid="import-file-step">
          {supplier ? (
            <div className="flex flex-wrap items-center gap-2">
              <span className="text-[12.5px] text-ink-3">Supplier</span>
              <span className="text-[13.5px] font-medium text-ink" data-testid="import-supplier">{supplier.name}</span>
              <Button type="button" variant="ghost" size="sm" onClick={() => { setSupplier(null); setChosen({}); }}>Change</Button>
            </div>
          ) : (
            <SearchPicker
              label="Supplier"
              hint="Whose bill is this? Their columns and item codes are remembered."
              placeholder="Search a supplier"
              testId="import-supplier-picker"
              text={supplierText}
              onTextChange={setSupplierText}
              hits={supplierHits.data?.items?.map((s) => ({ id: s.id ?? "", title: s.name ?? "", code: s.code, detail: s.gstin }))}
              searching={supplierHits.isFetching}
              active
              error={supplierHits.isError ? problemMessage(supplierHits.error, "Couldn't search the suppliers.") : null}
              emptyText="No active supplier matches." emptyAdd="supplier"
              onPick={(id) => setSupplier({ id, name: supplierHits.data?.items?.find((s) => s.id === id)?.name ?? "" })}
            />
          )}
          <Field label="The bill as a CSV, PDF or photo" hint="The file stays on this computer: only the column names and item codes are saved. A photo or a scanned PDF is read by text recognition, which takes up to a minute and can misread, so check every column.">
            <div>
              <Input ref={fileInput} type="file" accept=".csv,text/csv,.pdf,application/pdf,image/png,image/jpeg" className="sr-only w-px" tabIndex={-1} aria-label="Bill file" data-testid="import-file" onChange={(e) => void readFile(e.target.files?.[0])} />
              <Button type="button" variant="outline" onClick={() => fileInput.current?.click()} data-testid="import-choose">
                Choose file
              </Button>
            </div>
          </Field>
          {fields.length > 0 && (
            <Button type="button" variant="ghost" size="sm" className="self-start" onClick={() => triggerBlobDownload(new Blob([templateCsv(fields.map((f) => f.label ?? ""))], { type: "text/csv" }), "purchase-bill-template.csv")} data-testid="import-template">
              Download a blank CSV with our columns
            </Button>
          )}
          {fileError && <p role="alert" className="text-[13px] text-critical" data-testid="import-file-error">{fileError}</p>}
          {reading && <p className="text-[13px] text-ink-3" role="status" data-testid="import-reading">Reading the picture. This can take a minute.</p>}
          {table && <p className="text-[13px] text-ink-3">{`${fileName}: ${table.length - 1} lines`}</p>}
          {mapping.isError && <Callout tone="critical">{problemMessage(mapping.error, "Couldn't load what was saved for this supplier.")}</Callout>}
          <Button className="self-start" disabled={!supplier || !table || !mapping.data} onClick={toColumns} data-testid="import-next">
            Next: columns
          </Button>
        </Card>
      )}
      {step === 1 && (
        <Card className="flex flex-col gap-4" data-testid="import-columns-step">
          <p className="text-[13px] text-ink-3">Check which column of the file is which. Starred ones are needed.</p>
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
            {fields.map((f) => (
              <Field key={f.key} label={f.label ?? ""} required={f.required}>
                <Select value={columns[f.key ?? ""] || NONE} onValueChange={(v) => setColumns((c) => ({ ...c, [f.key ?? ""]: v === NONE ? "" : v }))} options={[{ value: NONE, label: "Not in the file" }, ...headers.filter(Boolean).map((h) => ({ value: h, label: h }))]} />
              </Field>
            ))}
          </div>
          {missing.length > 0 && <p className="text-[13px] text-critical" data-testid="import-missing">{`Choose the column for ${missing.map((f) => f.label).join(", ")}.`}</p>}
          <div className="flex gap-2">
            <Button variant="outline" onClick={() => setStep(0)}>Back</Button>
            <Button disabled={missing.length > 0} onClick={toMedicines} data-testid="import-next">Next: medicines</Button>
          </div>
        </Card>
      )}
      {step === 2 && (
        <Card className="flex flex-col gap-3" data-testid="import-medicines-step">
          <p className="text-[13px] text-ink-3" data-testid="import-unmatched">
            {unmatched === 0 ? "Every item code has a medicine." : `${unmatched} of ${codes.size} item codes need a medicine. You can leave some and match them next time.`}
          </p>
          {Medicines && table ? (
            <Medicines codes={[...codes.entries()].map(([key, c]) => ({ key, ...c }))} table={table} columns={columns} chosen={chosen} onChoose={choose} />
          ) : (
          <ul className="flex flex-col divide-y divide-line rounded-tile shadow-[inset_0_0_0_1px_var(--line)]">
            {[...codes.entries()].map(([key, c], i) => (
              <ImportCodeRow key={key} code={c.code} name={c.name} index={i} chosen={chosen[key]} onChoose={(v) => choose(key, v)} />
            ))}
          </ul>
          )}
          {maxItems > 0 && codes.size > maxItems && <Callout tone="warning">{`Up to ${maxItems} item codes can be saved at once. Split the file.`}</Callout>}
          {save.isError && <Callout tone="critical">{problemMessage(save.error, "Couldn't save the mapping.")}</Callout>}
          <div className="flex gap-2">
            <Button variant="outline" onClick={() => setStep(1)}>Back</Button>
            <Button loading={save.isPending} disabled={maxItems > 0 && codes.size > maxItems} onClick={() => void toReview()} data-testid="import-next">Save and review</Button>
          </div>
        </Card>
      )}
      {step === 3 && (
        <div className="flex flex-col gap-3" data-testid="import-review-step">
          <Callout tone="success">The columns and item codes are saved for {supplier?.name}. Their next bill matches on its own.</Callout>
          <Card className="flex flex-col gap-3" data-testid="import-draft">
            <p className="text-[13px] text-ink-3">{`${ready.length} of ${lines.length} lines read cleanly and have a medicine. They become a draft you review before it goes into stock.${ready.length < lines.length ? " Fix the rest in the file or enter them on the draft." : ""}`}</p>
            <div className="grid gap-3 sm:grid-cols-2">
              <Field label="Supplier invoice number">
                <Input maxLength={40} autoComplete="off" value={invoiceNo} onChange={(e) => setInvoiceNo(e.target.value)} data-testid="import-invoice-no" />
              </Field>
              <Field label="Invoice date">
                <DatePicker value={invoiceDate} onChange={setInvoiceDate} max={isoDateInZone("Asia/Kolkata")} />
              </Field>
            </div>
            {draftError && <p role="alert" className="text-[13px] text-critical" data-testid="import-draft-error">{draftError}</p>}
            <Button className="self-start" loading={create.isPending} disabled={ready.length === 0} onClick={() => void createDraft()} data-testid="import-create-draft">Create draft purchase invoice</Button>
          </Card>
          <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]">
            {lines.map((l) => {
              const medicine = chosen[codeKey(l.supplierCode ?? "")];
              const problems = [...lineProblems(l), ...(medicine ? [] : ["No medicine matched"])];
              return (
                <li key={l.rowNumber} className="flex flex-col gap-1 px-4 py-3" data-testid="import-line">
                  <span className="break-words text-[13.5px] font-medium text-ink">{medicine?.itemName ?? l.itemName ?? l.supplierCode}</span>
                  <span className="text-[12.5px] text-ink-3">{`Row ${l.rowNumber} · batch ${l.batchNo} · exp ${l.expiry} · ${l.qty}${l.freeQty ? ` + ${l.freeQty} free` : ""} × ${l.rate} · MRP ${l.mrp}`}</span>
                  {problems.length > 0 && <span className="text-[12.5px] text-critical">{problems.join(" · ")}</span>}
                </li>
              );
            })}
          </ul>
          <Button variant="outline" className="self-start" onClick={() => { setStep(0); setTable(null); setChosen({}); }}>Read another file</Button>
        </div>
      )}
    </div>
  );
}

/**
 * Purchase import (/purchase/import, PUR-04, Hub #512): the mapping wizard. It reads a distributor's CSV bill in the
 * browser, remembers per supplier which column and which item code means what, and shows the lines matched to
 * medicines, then creates a draft purchase invoice from the lines that read cleanly (PUR-16, CSV only; reading a PDF or
 * photo needs an OCR service and is not built).
 */
export function PurchaseImportScreen() {
  const permissions = usePermissions();
  const eyebrow = useDocEyebrow("Purchase");
  const allowed = permissions.isError || permissions.has(PERMISSION);
  return (
    <div className="flex flex-col gap-4" data-testid="purchase-import">
      <PageHeader eyebrow={eyebrow} title="Purchase import" className="mb-0" />
      {permissions.isPending ? (
        <Skeleton className="h-40" />
      ) : allowed ? (
        <BillWizard />
      ) : (
        <Callout tone="warning">You don&rsquo;t have permission to import purchase bills. Ask the business owner if you need it.</Callout>
      )}
      <p className="text-[13px] text-ink-3">
        Importing medicines, suppliers or customers instead?{" "}
        <Link href="/admin/imports/" className="font-medium text-ink underline" data-testid="purchase-import-centre-link">
          Open the Import centre
        </Link>
      </p>
    </div>
  );
}
