"use client";

import { useRef, useState } from "react";
import { toast } from "sonner";
import type { SupplierOfferList } from "@marunthagam/api-client";
import { Button, Callout, DatePicker, Dialog, DialogContent, Field, Input, Select, isoDateInZone } from "@marunthagam/ui";
import { supplierOfferListForm } from "@marunthagam/validation";
import { searchTerm } from "@/features/catalog/utils";
import { useSuppliers } from "@/features/party/queries";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { guessColumns, mapRows, parseCsv } from "@/features/purchase/importUtils";
import { readPdfTable } from "@/features/purchase/pdfTable";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { problemMessage } from "@/lib/problem";
import { useLoadOfferList } from "../marketplaceQueries";
import { OFFER_FIELDS, readOfferLine, toLineRequest } from "../marketplaceUtils";

const NONE = "none";
const PROBLEMS_SHOWN = 5;
type Lists = { lists?: SupplierOfferList[]; maxLines?: number; validDays?: number };
type Props = { open: boolean; lists: Lists; onClose: () => void; onLoaded: (list: SupplierOfferList) => void };

/** Read a distributor's rate and stock list (CSV or PDF) in the browser and send the lines that read cleanly. */
export function LoadPriceListDialog({ open, onClose, ...rest }: Props) {
  return (
    <Dialog open={open} onOpenChange={(o) => !o && onClose()}>
      {open && <LoadForm onClose={onClose} {...rest} />}
    </Dialog>
  );
}

function LoadForm({ lists, onClose, onLoaded }: Omit<Props, "open">) {
  const load = useLoadOfferList();
  const today = isoDateInZone("Asia/Kolkata");
  const [supplier, setSupplier] = useState<{ id: string; name: string } | null>(null);
  const [text, setText] = useState("");
  const [table, setTable] = useState<string[][] | null>(null);
  const [fileName, setFileName] = useState("");
  const [columns, setColumns] = useState<Record<string, string>>({});
  const [asOf, setAsOf] = useState(today);
  const [validTo, setValidTo] = useState("");
  const [error, setError] = useState<string | null>(null);
  const file = useRef<HTMLInputElement>(null);
  const hits = useSuppliers({ q: searchTerm(useDebouncedValue(text)), active: true }, 0);

  const guess = (rows: string[][] | null, supplierId: string | undefined) => {
    const saved = lists.lists?.find((l) => l.supplierId === supplierId)?.columns ?? {};
    setColumns(rows ? guessColumns(rows[0] ?? [], saved, OFFER_FIELDS.map((f) => f.key)) : {});
  };
  const readFile = async (f: File | undefined) => {
    setError(null);
    setTable(null);
    if (!f) return;
    setFileName(f.name);
    try {
      const rows = /\.pdf$/i.test(f.name) ? await readPdfTable(f) : /\.csv$/i.test(f.name) ? parseCsv(await f.text()) : null;
      if (!rows) return setError("Choose a CSV or a PDF. From Excel, use Save as and pick CSV.");
      if (rows.length < 2) return setError("This file has no lines under its header.");
      setTable(rows);
      guess(rows, supplier?.id);
    } catch {
      setError("Couldn't find a table of medicines in this file. Ask the distributor for a CSV.");
    }
  };

  const missing = OFFER_FIELDS.filter((f) => f.required && !columns[f.key]);
  const read = table && missing.length === 0 ? mapRows(table, columns).map(readOfferLine) : [];
  const good = read.flatMap((r) => (r.line ? [r.line] : []));
  const bad = read.filter((r) => r.problem);
  const max = lists.maxLines ?? 0;

  const save = async () => {
    setError(null);
    const checked = supplierOfferListForm.safeParse({ supplierId: supplier?.id ?? "", asOf, validTo });
    if (!checked.success) return setError(checked.error.issues[0]?.message ?? "Check the price list.");
    try {
      const chosen = Object.fromEntries(Object.entries(columns).filter(([, v]) => v));
      const saved = await load.mutateAsync({ supplierId: checked.data.supplierId, body: { asOf, validTo: validTo || undefined, fileName: fileName.slice(-200), columns: chosen, lines: good.map(toLineRequest) } });
      toast.success(saved.unmatched ? `Loaded ${saved.lineCount} lines. ${saved.unmatched} still to match.` : `Loaded ${saved.lineCount} lines.`);
      onLoaded(saved);
    } catch (e) {
      setError(problemMessage(e, "Couldn't load the price list."));
    }
  };

  return (
    <DialogContent
      title="Load a price list"
      description="The rates, schemes and stock a distributor sent you as a CSV or PDF."
      footer={
        <>
          <Button variant="outline" onClick={onClose} disabled={load.isPending}>
            Cancel
          </Button>
          <Button onClick={() => void save()} loading={load.isPending} disabled={!supplier || good.length === 0 || good.length > max} data-testid="list-save">
            {good.length ? `Load ${good.length} ${good.length === 1 ? "line" : "lines"}` : "Load"}
          </Button>
        </>
      }
    >
      <div className="flex flex-col gap-4">
        {error && <Callout tone="critical">{error}</Callout>}
        {supplier ? (
          <div className="flex flex-wrap items-center gap-2 text-[13.5px]">
            <span className="text-ink-3">Distributor</span>
            <span className="font-medium text-ink">{supplier.name}</span>
            <Button type="button" variant="ghost" size="sm" onClick={() => setSupplier(null)}>
              Change
            </Button>
          </div>
        ) : (
          <SearchPicker
            label="Distributor"
            placeholder="Search your suppliers"
            testId="list-supplier"
            text={text}
            onTextChange={setText}
            hits={hits.data?.items?.map((s) => ({ id: s.id ?? "", title: s.name ?? "", code: s.code, detail: s.gstin }))}
            searching={hits.isFetching}
            active={Boolean(searchTerm(text))}
            error={hits.isError ? problemMessage(hits.error, "Couldn't search the suppliers.") : null}
            emptyText="No active supplier matches. Add them under Suppliers first."
            required
            onPick={(id) => {
              setSupplier({ id, name: hits.data?.items?.find((s) => s.id === id)?.name ?? "" });
              guess(table, id);
            }}
          />
        )}
        <div className="flex flex-wrap items-center gap-3">
          <Input ref={file} type="file" accept=".csv,text/csv,.pdf,application/pdf" className="sr-only w-px" tabIndex={-1} aria-label="Price list file" onChange={(e) => void readFile(e.target.files?.[0])} data-testid="list-file" />
          <Button type="button" variant="outline" onClick={() => file.current?.click()}>
            Choose file
          </Button>
          {table && <span className="text-[13px] text-ink-3">{`${fileName}: ${table.length - 1} lines`}</span>}
        </div>
        <div className="grid gap-3 sm:grid-cols-2">
          <Field label="Date of the list" required>
            <DatePicker value={asOf} onChange={setAsOf} max={today} />
          </Field>
          <Field label="Prices count until" optional hint={`Left empty: ${lists.validDays ?? 0} days from the date of the list.`}>
            <DatePicker value={validTo} onChange={setValidTo} min={today} placeholder="Not given" />
          </Field>
        </div>
        {table && (
          <fieldset className="grid gap-3 sm:grid-cols-2">
            <legend className="mb-2 text-[13px] text-ink-3">Check which column is which.</legend>
            {OFFER_FIELDS.map((f) => (
              <Field key={f.key} label={f.label} required={f.required}>
                <Select value={columns[f.key] || NONE} onValueChange={(v) => setColumns((c) => ({ ...c, [f.key]: v === NONE ? "" : v }))} options={[{ value: NONE, label: "Not in the file" }, ...(table[0] ?? []).filter(Boolean).map((h) => ({ value: h, label: h }))]} />
              </Field>
            ))}
          </fieldset>
        )}
        {table && missing.length > 0 && <p className="text-[13px] text-critical">{`Choose the column for ${missing.map((f) => f.label.toLowerCase()).join(" and ")}.`}</p>}
        {good.length > max && <Callout tone="warning">{`A price list can have up to ${max} lines. Split the file.`}</Callout>}
        {bad.length > 0 && (
          <Callout tone="warning">
            <span data-testid="list-bad">{`${bad.length} of ${read.length} lines can't be read and are left out: ${bad.slice(0, PROBLEMS_SHOWN).map((b) => `row ${b.rowNumber} (${b.problem})`).join(", ")}${bad.length > PROBLEMS_SHOWN ? " and more" : ""}.`}</span>
          </Callout>
        )}
      </div>
    </DialogContent>
  );
}
