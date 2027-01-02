import type { SalesPrintView } from "@marunthagam/api-client";
import { isThermal, receiptLines } from "@marunthagam/ui/receipt";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useRef, useState } from "react";
import { Linking } from "react-native";
import { api } from "@/api/client";
import { problemMessage } from "@/api/problem";
import { type FoundPrinter, bluetoothPrinter, findPrinters, hasBluetooth } from "@/devices/bluetooth";
import { printPdf, sharePdf } from "@/devices/papers";
import { phonePrinter } from "@/devices/phonePrinter";
import { type KnownPrinter, type PrinterConfig, PrinterProblem, lastPrinter } from "@/devices/printer";
import { useDocumentId } from "@/offline/id";
import { Button, Callout, Card, Field, ListRow, Segmented, Sheet, Skeleton, type Tone } from "@/ui";

type Props = { open: boolean; onClose: () => void; invoiceId: string; /** Cash handed back, which only the counter knows. */ changeDue?: string };
type Status = { tone: Tone; text: string; settings?: boolean };

const printKey = (id: string) => ["invoice-print", id] as const;
/** The permission a screen checks before it offers this sheet. */
export const PRINT_PERMISSION = "sales.invoice.print";

/** Print a posted bill, again too, or share its PDF. The server counts every copy; from the second on the paper says "Duplicate copy". */
export function PrintBillSheet({ open, onClose, invoiceId, changeDue }: Props) {
  const view = useQuery({ queryKey: printKey(invoiceId), queryFn: () => api.get("/api/v1/sales/invoices/{id}/print", { params: { id: invoiceId } }), enabled: open, gcTime: 0 });
  const bill = view.data;
  return (
    <Sheet open={open} onClose={onClose} title="Print or share" description={bill?.invoice?.docNo}>
      {bill ? (
        <Choices bill={bill} invoiceId={invoiceId} changeDue={changeDue} />
      ) : view.isError ? (
        <>
          <Callout tone="critical">{problemMessage(view.error, "Couldn't load the bill for printing.")}</Callout>
          <Button block variant="outline" title="Try again" onPress={() => void view.refetch()} />
        </>
      ) : (
        <Skeleton height={120} />
      )}
    </Sheet>
  );
}

function Choices({ bill, invoiceId, changeDue }: { bill: SalesPrintView; invoiceId: string; changeDue?: string }) {
  const client = useQueryClient();
  const layouts = bill.templates ?? [];
  const [template, setTemplate] = useState(bill.suggestedTemplate ?? layouts[0]?.code ?? "");
  const [choosing, setChoosing] = useState(false);
  const [printer, setPrinter] = useState<KnownPrinter | null>(null);
  const [status, setStatus] = useState<Status | null>(null);
  const [sharing, setSharing] = useState(false);
  // One number for one piece of paper: every retry asks for the same copy until it has printed.
  const copyId = useDocumentId();
  const roll = isThermal(template);
  const widths = bill.bluetoothPrinter?.columns ?? [];
  const columns = (template === "THERMAL_2" ? widths[0] : widths.at(-1)) ?? 32;

  useEffect(() => void lastPrinter.read().then(setPrinter), []);

  const report = (e: unknown, otherwise: string) => setStatus({ tone: "critical", text: e instanceof PrinterProblem ? e.message : problemMessage(e, otherwise), settings: e instanceof PrinterProblem && e.settings });

  const print = useMutation({
    mutationFn: async (to: KnownPrinter | null) => {
      const record = () => api.post("/api/v1/sales/invoices/{id}/prints", { params: { id: invoiceId }, body: { template }, idempotencyKey: copyId.id });
      if (!roll) {
        const { copy } = await record();
        return printPdf(api.download("/api/v1/sales/invoices/{id}/pdf", { params: { id: invoiceId }, query: { copyNo: copy?.copyNo } }), "bill.pdf");
      }
      const device = to ? bluetoothPrinter(bill.bluetoothPrinter ?? {}, to) : phonePrinter();
      try {
        await device.open();
        const done = await record();
        return await device.print({ lines: receiptLines(bill, done.copy ?? null, columns, { changeDue, verifyOrigin: bill.webAddress, token: done.verifyToken }), columns });
      } finally {
        await device.close();
      }
    },
    onMutate: () => setStatus(null),
    onSuccess: (printed, to) => {
      if (!printed) return setStatus({ tone: "info", text: "Nothing was printed." });
      copyId.renew();
      if (to) setStatus({ tone: "success", text: `Sent to ${to.name}.` });
      void client.invalidateQueries({ queryKey: printKey(invoiceId) });
    },
    onError: (e) => report(e, "Couldn't print the bill."),
  });

  const share = async () => {
    setSharing(true);
    setStatus(null);
    try {
      await sharePdf(api.download("/api/v1/sales/invoices/{id}/pdf", { params: { id: invoiceId } }), "bill.pdf");
    } catch (e) {
      report(e, "Couldn't share the bill.");
    } finally {
      setSharing(false);
    }
  };

  // In the same sheet: a phone can't always open a second one while the first is closing.
  if (choosing) {
    const use = (p: KnownPrinter) => {
      const chosen = { id: p.id, name: p.name };
      void lastPrinter.keep(chosen);
      setPrinter(chosen);
      setChoosing(false);
      print.mutate(chosen);
    };
    return <ChoosePrinter config={bill.bluetoothPrinter ?? {}} onChoose={use} onBack={() => setChoosing(false)} />;
  }

  const busy = print.isPending || sharing;
  const direct = roll && hasBluetooth();
  return (
    <>
      {layouts.length > 1 ? (
        <Field label="Paper">
          <Segmented label="Paper" value={template} onValueChange={setTemplate} options={layouts.map((l) => ({ value: l.code ?? "", label: l.name ?? l.code ?? "" }))} />
        </Field>
      ) : null}
      {bill.printCount ? <Callout>{`Printed before. This one says "Duplicate copy ${bill.nextCopyNo}".`}</Callout> : null}
      {status ? <Callout tone={status.tone}>{status.text}</Callout> : null}
      {status?.settings ? <Button block variant="outline" title="Open settings" onPress={() => void Linking.openSettings()} /> : null}
      {direct ? (
        <>
          <Button block size="lg" icon="printer" title={printer ? `Print on ${printer.name}` : "Print on a receipt printer"} loading={print.isPending && !!print.variables} disabled={busy} onPress={() => (printer ? print.mutate(printer) : setChoosing(true))} />
          {printer ? <Button block variant="ghost" title="Choose another printer" disabled={busy} onPress={() => setChoosing(true)} /> : null}
        </>
      ) : null}
      <Button block size={direct ? undefined : "lg"} variant={direct ? "outline" : "default"} icon={direct ? undefined : "printer"} title="Print with the phone" loading={print.isPending && !print.variables} disabled={busy} onPress={() => print.mutate(null)} />
      <Button block variant="outline" icon="upload" title="Share as a PDF" loading={sharing} disabled={busy} onPress={() => void share()} />
    </>
  );
}

/** The receipt printers around the phone. The phone asks for Bluetooth on "Look for printers", so the reason stands above it. */
function ChoosePrinter({ config, onChoose, onBack }: { config: PrinterConfig; onChoose: (p: KnownPrinter) => void; onBack: () => void }) {
  const [found, setFound] = useState<FoundPrinter[]>([]);
  const [searching, setSearching] = useState(false);
  const [searched, setSearched] = useState(false);
  const [problem, setProblem] = useState<Status | null>(null);
  const search = useRef<AbortController>(undefined);
  useEffect(() => () => search.current?.abort(), []);

  const look = async () => {
    const mine = (search.current = new AbortController());
    setFound([]);
    setProblem(null);
    setSearching(true);
    try {
      await findPrinters(config, (p) => setFound((all) => [...all.filter((o) => o.id !== p.id), { ...p, sure: p.sure || all.some((o) => o.id === p.id && o.sure) }]), mine.signal);
    } catch (e) {
      const known = e instanceof PrinterProblem;
      if (!mine.signal.aborted) setProblem({ tone: "warning", text: known ? e.message : "Couldn't look for printers. Try again.", settings: known && e.settings });
    }
    if (mine.signal.aborted) return;
    setSearching(false);
    setSearched(true);
  };

  const choose = (p: FoundPrinter) => {
    search.current?.abort();
    onChoose(p);
  };
  // Printers first, then by name, so a row does not jump away under a finger while others are found.
  const rows = [...found].sort((a, b) => Number(b.sure) - Number(a.sure) || a.name.localeCompare(b.name));
  return (
    <>
      <Callout>Bluetooth is used only to find your receipt printer and print on it. Switch the printer on and keep it near.</Callout>
      {problem ? <Callout tone="warning">{problem.text}</Callout> : null}
      {problem?.settings ? <Button block variant="outline" title="Open settings" onPress={() => void Linking.openSettings()} /> : null}
      {rows.length ? (
        <Card list>
          {rows.map((p) => (
            <ListRow key={p.id} icon="printer" title={p.name} sub={p.sure ? "Receipt printer" : undefined} onPress={() => choose(p)} />
          ))}
        </Card>
      ) : searched && !problem ? (
        <Callout tone="warning">No printer found. Some older printers don&apos;t work this way: go back and choose Print with the phone.</Callout>
      ) : null}
      <Button block title={searched || problem ? "Look again" : "Look for printers"} loading={searching} onPress={() => void look()} />
      <Button block variant="ghost" title="Back" onPress={onBack} />
    </>
  );
}
