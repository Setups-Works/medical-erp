"use client";

import { useCallback, useState } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { isApiError } from "@marunthagam/api-client";
import { Button, Callout, Field, Input, formatDate } from "@marunthagam/ui";
import { useBarcodeCamera } from "@/hooks/useBarcodeCamera";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";
import { problemMessage } from "@/lib/problem";
import { matchLines, parseScan, type ScanLine } from "../scan";

type Line = ScanLine & { id?: string; itemName?: string };
type Status = { tone: "success" | "warning" | "critical"; text: string };

/**
 * Scan to count (MOB-05). The phone camera where the browser can read barcodes itself (BarcodeDetector); everywhere else a
 * box that takes a hardware scanner or typing. Each scan adds 1 to the row; nothing is saved until "Save counts".
 */
export function CountScanner({ lines, onAdd }: { lines: readonly Line[]; onAdd: (lineId: string) => string }) {
  const client = useQueryClient();
  const [text, setText] = useState("");
  const [status, setStatus] = useState<Status | null>(null);
  const [choices, setChoices] = useState<Line[]>([]);

  const count = useCallback(
    (line: Line) => {
      const qty = onAdd(line.id ?? "");
      setChoices([]);
      setStatus({ tone: "success", text: `${line.itemName} ${line.batchNo}: ${qty} counted.` });
      navigator.vibrate?.(60);
    },
    [onAdd],
  );

  const read = useCallback(
    async (raw: string) => {
      const scanned = parseScan(raw);
      if (!scanned) return;
      setChoices([]);
      try {
        let found: { itemId?: string; itemName?: string } | null = null;
        for (const code of scanned.codes) {
          try {
            found = await client.fetchQuery({ queryKey: keys.counts.barcode(code), queryFn: () => api.get("/api/v1/barcodes/lookup", { query: { code } }), staleTime: 5 * 60_000, retry: false });
            break;
          } catch (e) {
            if (!isApiError(e) || e.status !== 404) throw e;
          }
        }
        if (!found) return setStatus({ tone: "warning", text: `No medicine has the code ${scanned.codes[0]}. Type the count on its row.` });
        const rows = matchLines(lines, found.itemId ?? "", scanned);
        if (rows.length === 1 && rows[0]) return count(rows[0]);
        if (rows.length === 0) {
          return setStatus({ tone: "warning", text: `${found.itemName}${scanned.batchNo ? ` batch ${scanned.batchNo}` : ""} isn’t on this count. Set it aside and record it with a stock adjustment.` });
        }
        setChoices(rows);
        setStatus({ tone: "warning", text: `${found.itemName} has ${rows.length} batches here. Check the pack and choose one.` });
      } catch (e) {
        setStatus({ tone: "critical", text: problemMessage(e, "Couldn’t look up that code.") });
      }
    },
    [client, lines, count],
  );
  const camera = useBarcodeCamera(read, () => setStatus({ tone: "critical", text: "Couldn’t open the camera. Allow camera access for this site, or use the box below." }));

  return (
    <section className="flex flex-col gap-2" aria-label="Scan to count" data-testid="count-scanner">
      {camera.supported ? (
        <Button type="button" variant="outline" onClick={camera.toggle} aria-pressed={camera.on} data-testid="count-camera">
          {camera.on ? "Stop the camera" : "Scan with the camera"}
        </Button>
      ) : (
        <p className="text-[12.5px] text-ink-3" data-testid="count-no-camera">This browser can’t read barcodes with the camera. Use a barcode scanner, or type the code.</p>
      )}
      {camera.on && <video ref={camera.video} muted playsInline className="aspect-video w-full rounded-tile bg-hover object-cover" aria-label="Camera view" />}
      <form
        className="flex items-end gap-2"
        onSubmit={(e) => {
          e.preventDefault();
          void read(text);
          setText("");
        }}
      >
        <div className="min-w-0 flex-1">
          <Field label="Barcode" hint="Each scan adds 1 to the batch.">
            <Input value={text} onChange={(e) => setText(e.target.value)} autoComplete="off" maxLength={200} data-testid="count-code" />
          </Field>
        </div>
        <Button type="submit" variant="outline" data-testid="count-code-add">Add</Button>
      </form>
      <div role="status" aria-live="polite">
        {status && <Callout tone={status.tone} data-testid="count-scan-status">{status.text}</Callout>}
      </div>
      {choices.length > 0 && (
        <ul className="flex flex-col gap-1.5" data-testid="count-scan-choices">
          {choices.map((l) => (
            <li key={l.id}>
              <Button type="button" variant="outline" className="w-full justify-start font-mono" onClick={() => count(l)}>
                {`${l.batchNo} · exp ${l.expiry ? formatDate(l.expiry) : "–"}`}
              </Button>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
