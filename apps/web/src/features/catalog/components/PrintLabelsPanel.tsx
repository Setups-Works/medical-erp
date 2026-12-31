"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import type { ItemSummary, LabelOptions } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, Field, Icon, Input, Select, Skeleton, formatDate, formatMoney } from "@marunthagam/ui";
import { barcodeLabelForm, parseLabelCount } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { hardwareBridge, type HardwareBridge, type LabelPrinterConfig } from "@/lib/desktopHardware";
import { problemMessage } from "@/lib/problem";
import { useGenerateBarcode } from "../addQueries";
import { NOTHING } from "../addUtils";
import { useItemBarcodes, useLabelBatches, useLabelOptions } from "../labelQueries";
import { printLabels } from "../labelPrint";
import { LABEL_TOO_SMALL, rasterLabel, type LabelSymbol } from "../labelRaster";
import { PREVIEW_LABELS, PREVIEW_SCALE, BATCH_FIELDS, labelData, sizeMm, symbolNote } from "../labelUtils";
import { packText } from "../utils";
import { LabelSheet } from "./LabelSheet";
import { MedicinePicker } from "./MedicinePicker";

/**
 * Print labels (INV-15): barcode labels for loose and repacked medicines. Pick the medicine, optionally one of its
 * batches (batch no, expiry and MRP come from stock), one of its barcodes (or make an own-label one), the number of
 * labels, the size, bars or a QR, and what to show; the preview is the label as it prints. Printing goes through the
 * browser's print window, one label per page, or in the desktop app straight to the ESC/POS label printer set up under
 * Devices. Sizes, fields and the job limit come from the API (rule 13).
 */
export function PrintLabelsPanel() {
  const options = useLabelOptions();
  if (options.isError) {
    return (
      <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void options.refetch()}>Try again</Button>}>
        {problemMessage(options.error, "Couldn't load the label options.")}
      </Callout>
    );
  }
  if (!options.data) return <Skeleton className="h-64" />;
  return <PrintLabelsForm options={options.data} />;
}

function PrintLabelsForm({ options }: { options: LabelOptions }) {
  const permissions = usePermissions();
  const canManage = permissions.has("catalog.item.manage");
  const canSeeStock = permissions.has("inventory.stock.view");
  const sizes = options.sizes ?? [];
  const fieldList = options.fields ?? [];
  const maxPerJob = options.maxPerJob ?? 1;

  const [item, setItem] = useState<ItemSummary | null>(null);
  const [barcodeChoice, setBarcodeChoice] = useState("");
  const [batchId, setBatchId] = useState(NOTHING);
  const [sizeChoice, setSizeChoice] = useState("");
  const [fieldChoice, setFieldChoice] = useState<string[] | null>(null);
  const [count, setCount] = useState("1");
  const [attempted, setAttempted] = useState(false);
  const [sent, setSent] = useState(false);
  const [symbol, setSymbol] = useState<LabelSymbol>("BARCODE");
  const [printer, setPrinter] = useState<{ bridge: HardwareBridge; config: LabelPrinterConfig } | null>(null);
  const [sending, setSending] = useState(false);
  const [directError, setDirectError] = useState<string | null>(null);
  const [makeError, setMakeError] = useState<string | null>(null);

  useEffect(() => {
    const bridge = hardwareBridge();
    if (bridge?.printLabels) void bridge.get().then((c) => setPrinter({ bridge, config: c.label ?? { kind: "off" } }));
  }, []);
  const direct = printer !== null && printer.config.kind !== "off";

  const barcodes = useItemBarcodes(item?.id ?? "");
  const batches = useLabelBatches(item?.id ?? "", canSeeStock);
  const generate = useGenerateBarcode();

  const codes = barcodes.data?.items ?? [];
  const code = codes.some((b) => b.code === barcodeChoice) ? barcodeChoice : (codes[0]?.code ?? "");
  const size = sizes.find((s) => s.code === sizeChoice) ?? sizes[0];
  const fields = fieldChoice ?? fieldList.filter((f) => f.defaultOn).map((f) => f.code ?? "");
  const batchList = batches.data?.batches ?? [];
  const batch = batchList.find((b) => b.id === batchId) ?? null;
  const dims = sizeMm(size);

  const parsed = barcodeLabelForm(maxPerJob).safeParse({ itemId: item?.id ?? "", barcode: code, sizeCode: size?.code ?? "", fields, count });
  const errors: Partial<Record<"itemId" | "barcode" | "sizeCode" | "fields" | "count", string>> = {};
  if (!parsed.success) for (const i of parsed.error.issues) errors[i.path[0] as keyof typeof errors] ??= i.message;
  const shown = (key: keyof typeof errors) => (attempted ? errors[key] : undefined);

  const labelCount = parseLabelCount(count, maxPerJob);
  const fieldSet = new Set(fields);
  const data = item ? labelData({ name: item.name ?? "", pack: packText(item), code, batch }) : null;
  const previewCount = Math.min(labelCount ?? 1, PREVIEW_LABELS);
  const needsBatch = fields.some((f) => BATCH_FIELDS.includes(f)) && !batch;

  const print = () => {
    setAttempted(true);
    setSent(false);
    if (!parsed.success || !data || !dims) return;
    const ok = printLabels({ label: data, fields: fieldSet, symbol, widthMm: dims.w, heightMm: dims.h, count: parsed.data.count });
    setSent(ok);
  };

  /** Straight to the label printer: the label is drawn in that printer's own dots. */
  const printDirect = async () => {
    setAttempted(true);
    setSent(false);
    setDirectError(null);
    if (!parsed.success || !data || !dims || !printer?.bridge.printLabels) return;
    const raster = rasterLabel({ label: data, fields: fieldSet, symbol, widthMm: dims.w, heightMm: dims.h, dotsPerMm: printer.config.dotsPerMm ?? 8 });
    if (!raster) return setDirectError(LABEL_TOO_SMALL);
    setSending(true);
    const result = await printer.bridge.printLabels({ ...raster, count: parsed.data.count }).catch(() => ({ ok: false }));
    setSending(false);
    if (result.ok) setSent(true);
    else setDirectError("The label printer didn't answer. Check its cable and paper, then its settings in Devices.");
  };

  const toggle = (fieldCode: string, on: boolean) => setFieldChoice(on ? [...fields, fieldCode] : fields.filter((f) => f !== fieldCode));

  return (
    <div className="flex flex-col gap-4" data-testid="print-labels">
      <Callout tone="info">
        <span data-testid="label-how">
          {direct ? (
            "Labels go straight to the label printer of this computer."
          ) : (
            <>
              Labels print through the print window, one label per page at the chosen size. Pick your label printer there.{" "}
              {printer ? (
                <>
                  To print without that window, set up the label printer in{" "}
                  <Link href="/onboarding/devices/" className="underline">Devices</Link>.
                </>
              ) : (
                "Printing straight to a thermal label printer needs the Marunthagam desktop app: a browser can’t reach the printer by itself."
              )}
            </>
          )}
        </span>
      </Callout>

      <div className="grid gap-6 lg:grid-cols-[minmax(0,380px)_minmax(0,1fr)]">
        <form className="flex min-w-0 flex-col gap-4" onSubmit={(e) => { e.preventDefault(); if (direct) void printDirect(); else print(); }} data-testid="print-labels-form" noValidate>
          <MedicinePicker
            label="Medicine"
            hint="Find the medicine by name, salt or code."
            testId="label-item"
            chosen={item}
            otherId={undefined}
            onChoose={(i) => { setItem(i); setBarcodeChoice(""); setBatchId(NOTHING); setSent(false); setMakeError(null); }}
            onClear={() => { setItem(null); setSent(false); }}
          />
          {attempted && errors.itemId && <p className="text-[12.5px] text-critical" role="alert">{errors.itemId}</p>}

          {item && (
            <>
              {barcodes.isError ? (
                <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void barcodes.refetch()}>Try again</Button>}>
                  {problemMessage(barcodes.error, "Couldn't load this medicine's barcodes.")}
                </Callout>
              ) : barcodes.isPending ? (
                <Skeleton className="h-16" />
              ) : codes.length === 0 ? (
                <div className="flex flex-col gap-2" data-testid="label-no-barcode">
                  <Callout tone="warning">
                    This medicine has no barcode yet. {canManage ? "Make an own-label barcode to print on its labels." : "Ask someone who can change medicines to add one."}
                  </Callout>
                  {canManage && (
                    <div>
                      <Button
                        type="button"
                        variant="outline"
                        loading={generate.isPending}
                        data-testid="label-make-barcode"
                        onClick={() => {
                          setMakeError(null);
                          generate.mutate(item.id ?? "", { onSuccess: (b) => setBarcodeChoice(b.code ?? ""), onError: (e) => setMakeError(problemMessage(e, "Couldn't make the barcode.")) });
                        }}
                      >
                        Make own-label barcode
                      </Button>
                    </div>
                  )}
                  {makeError && <p className="text-[12.5px] text-critical" role="alert">{makeError}</p>}
                </div>
              ) : (
                <Field label="Barcode" hint={code && symbol === "BARCODE" ? symbolNote(code) : undefined} error={shown("barcode")}>
                  <Select value={code} onValueChange={setBarcodeChoice} options={codes.map((b) => ({ value: b.code ?? "", label: `${b.code} (${b.kindLabel})` }))} />
                </Field>
              )}

              {canSeeStock && (
                <Field label="Batch" optional hint={batches.isError ? "Couldn't load the batches. You can still print without one." : "Fills in batch no, expiry and MRP from stock."}>
                  <Select
                    value={batchId}
                    onValueChange={setBatchId}
                    disabled={batches.isPending}
                    options={[
                      { value: NOTHING, label: "No batch" },
                      ...batchList.map((b) => ({ value: b.id ?? "", label: `${b.batchNo} · exp ${formatDate(b.expiryDate)} · ${formatMoney(b.mrp)}` })),
                    ]}
                  />
                </Field>
              )}
            </>
          )}

          <Field label="Number of labels" hint={`Up to ${maxPerJob} in one print.`} error={shown("count")} required>
            <Input inputMode="numeric" value={count} onChange={(e) => { setCount(e.target.value); setSent(false); }} autoComplete="off" className="sm:w-32" data-testid="label-count" />
          </Field>

          <Field label="Label size" error={shown("sizeCode")} required>
            <Select value={size?.code ?? ""} onValueChange={(v) => { setSizeChoice(v); setSent(false); }} options={sizes.map((s) => ({ value: s.code ?? "", label: s.label ?? "" }))} />
          </Field>

          <Field label="Print the code as" hint={symbol === "QR" ? "A QR needs a 2D scanner. It holds the same code." : undefined}>
            <Select value={symbol} onValueChange={(v) => { setSymbol(v as LabelSymbol); setSent(false); setDirectError(null); }} options={[{ value: "BARCODE", label: "Barcode" }, { value: "QR", label: "QR code" }]} />
          </Field>

          <fieldset className="flex flex-col gap-1" data-testid="label-fields">
            <legend className="mb-1 text-[13px] font-medium text-ink">Show on the label</legend>
            {fieldList.map((f) => (
              <label key={f.code} className="flex min-h-8 cursor-pointer items-center gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
                <Checkbox checked={fieldSet.has(f.code ?? "")} onChange={(e) => toggle(f.code ?? "", e.target.checked)} data-testid={`label-field-${f.code}`} />
                <span>{f.label}</span>
              </label>
            ))}
            {shown("fields") && <p className="text-[12.5px] text-critical" role="alert">{shown("fields")}</p>}
          </fieldset>

          <div className="flex flex-wrap items-center gap-2">
            <Button type="submit" loading={sending} data-testid="label-print">
              <Icon name="printer" />
              Print labels
            </Button>
            {direct && (
              <Button type="button" variant="outline" onClick={print} data-testid="label-print-window">
                Use the print window
              </Button>
            )}
            {sent && <span className="text-[13px] text-ink-3" role="status" data-testid="label-sent">{direct ? "Sent to the printer." : "Sent to the print window."}</span>}
          </div>
          {directError && <p className="text-[12.5px] text-critical" role="alert" data-testid="label-direct-error">{directError}</p>}
        </form>

        <section className="flex min-w-0 flex-col gap-2" aria-labelledby="label-preview-title">
          <h2 id="label-preview-title" className="text-[14px] font-medium text-ink">Preview</h2>
          {!item || !data || !dims || fields.length === 0 || !code ? (
            <p className="text-[13px] text-ink-3" data-testid="label-preview-empty">
              {!item ? "Choose a medicine to see its label." : !code ? "Choose or make a barcode to see the label." : "Choose what to show on the label."}
            </p>
          ) : (
            <>
              <div className="max-w-full overflow-x-auto rounded-card p-3 shadow-[inset_0_0_0_1px_var(--line)]" data-testid="label-preview">
                <LabelSheet label={data} fields={fieldSet} symbol={symbol} widthMm={dims.w} heightMm={dims.h} count={previewCount} scale={PREVIEW_SCALE} layout="preview" />
              </div>
              <p className="text-[12.5px] text-ink-3">
                {labelCount !== null && labelCount > previewCount ? `Showing ${previewCount} of ${labelCount} labels, drawn larger than life.` : "Drawn larger than life."}
              </p>
              {needsBatch && <p className="text-[12.5px] text-ink-3">Pick a batch to fill in the batch no, expiry and MRP.</p>}
            </>
          )}
        </section>
      </div>
    </div>
  );
}
