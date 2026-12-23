"use client";

import { useEffect, useRef, useState } from "react";
import { createScanGate } from "@/features/counts/scan";

/** The part of the browser's BarcodeDetector used here; TypeScript has no type for it yet. */
type Detector = { detect: (source: HTMLVideoElement) => Promise<{ rawValue: string }[]> };
type DetectorClass = new () => Detector;
const detectorClass = () => (typeof window === "undefined" ? undefined : (window as unknown as { BarcodeDetector?: DetectorClass }).BarcodeDetector);

/**
 * Barcodes read by the phone's camera, where the browser can do it itself (ADR-0028); `supported` is false elsewhere and
 * the screen offers its typed box only. A code is reported once until it has left the view. Show `video` while `on`.
 */
export function useBarcodeCamera(onCode: (raw: string) => void | Promise<void>, onFailed: () => void) {
  const [supported, setSupported] = useState(false);
  const [on, setOn] = useState(false);
  const video = useRef<HTMLVideoElement>(null);
  const gate = useRef(createScanGate());
  // The camera loop outlives a render; it always calls the latest handlers.
  const latest = useRef({ onCode, onFailed });
  latest.current = { onCode, onFailed };
  useEffect(() => setSupported(Boolean(detectorClass()) && Boolean(navigator.mediaDevices?.getUserMedia)), []);

  useEffect(() => {
    const Detector = detectorClass();
    if (!on || !Detector) return;
    let stopped = false;
    let stream: MediaStream | null = null;
    let timer: ReturnType<typeof setTimeout>;
    const detector = new Detector();
    const tick = async () => {
      const el = video.current;
      if (stopped || !el) return;
      try {
        for (const hit of el.readyState >= 2 ? await detector.detect(el) : []) {
          if (gate.current(hit.rawValue, Date.now())) await latest.current.onCode(hit.rawValue);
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
        setOn(false);
        latest.current.onFailed();
      });
    return () => {
      stopped = true;
      clearTimeout(timer);
      stream?.getTracks().forEach((t) => t.stop());
    };
  }, [on]);

  return { supported, on, toggle: () => setOn((v) => !v), video };
}
