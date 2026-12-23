"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { isApiError } from "@meno/api-client";
import { Button, Callout, Field, Input, formatDate } from "@meno/ui";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";
import { problemMessage } from "@/lib/problem";
import { createScanGate, matchLines, parseScan, type ScanLine } from "../scan";

/** The part of the browser's BarcodeDetector used here; TypeScript has no type for it yet. */
type Detector = { detect: (source: HTMLVideoElement) => Promise<{ rawValue: string }[]> };
type DetectorClass = new () => Detector;
const detectorClass = () => (typeof window === "undefined" ? undefined : (window as unknown as { BarcodeDetector?: DetectorClass }).BarcodeDetector);

type Line = ScanLine & { id?: string; itemName?: string };
type Status = { tone: "success" | "warning" | "critical"; text: string };

/**
 * Scan to count (MOB-05). The phone camera where the browser can read barcodes itself (BarcodeDetector); everywhere else a
 * box that takes a hardware scanner or typing. Each scan adds 1 to the row; nothing is saved until "Save counts".
 */
export function CountScanner({ lines, onAdd }: { lines: readonly Line[]; onAdd: (lineId: string) => string }) {
  const client = useQueryClient();
  const [supported, setSupported] = useState(false);
  const [camera, setCamera] = useState(false);
  const [text, setText] = useState("");
  const [status, setStatus] = useState<Status | null>(null);
  const [choices, setChoices] = useState<Line[]>([]);
  const video = useRef<HTMLVideoElement>(null);
  const gate = useRef(createScanGate());
  useEffect(() => setSupported(Boolean(detectorClass()) && Boolean(navigator.mediaDevices?.getUserMedia)), []);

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
  // The camera loop outlives a render; it always calls the latest reader.
  const reader = useRef(read);
  reader.current = read;

  useEffect(() => {
    const Detector = detectorClass();
    if (!camera || !Detector) return;
    let stopped = false;
    let stream: MediaStream | null = null;
    let timer: ReturnType<typeof setTimeout>;
    const detector = new Detector();
    const tick = async () => {
      const el = video.current;
      if (stopped || !el) return;
      try {
        for (const hit of el.readyState >= 2 ? await detector.detect(el) : []) {
          if (gate.current(hit.rawValue, Date.now())) await reader.current(hit.rawValue);
        }
      } catch {
        // One unreadable frame is normal; the next one is tried.
      }
      if (!stopped) timer = setTimeout(() => void tick(), 250);
    };
    navigator.mediaDevices
      .getUserMedia({ video: { facingMode: "environment" }, audio: false })
      .then(async (s) => {
        stream = s;
        if (stopped || !video.current) return s.getTracks().forEach((t) => t.stop());
        video.current.srcObject = s;
        await video.current.play();
        void tick();
      })
      .catch(() => {
        setCamera(false);
        setStatus({ tone: "critical", text: "Couldn’t open the camera. Allow camera access for this site, or use the box below." });
      });
    return () => {
      stopped = true;
      clearTimeout(timer);
      stream?.getTracks().forEach((t) => t.stop());
    };
  }, [camera]);

  return (
    <section className="flex flex-col gap-2" aria-label="Scan to count" data-testid="count-scanner">
      {supported ? (
        <Button type="button" variant="outline" onClick={() => setCamera((c) => !c)} aria-pressed={camera} data-testid="count-camera">
          {camera ? "Stop the camera" : "Scan with the camera"}
        </Button>
      ) : (
        <p className="text-[12.5px] text-ink-3" data-testid="count-no-camera">This browser can’t read barcodes with the camera. Use a barcode scanner, or type the code.</p>
      )}
      {camera && <video ref={video} muted playsInline className="aspect-video w-full rounded-tile bg-hover object-cover" aria-label="Camera view" />}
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
