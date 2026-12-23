"use client";

import { useEffect, useState } from "react";
import { createPortal } from "react-dom";

const CSS = "#meno-print-only { display: none; } @media print { body > *:not(#meno-print-only) { display: none !important; } #meno-print-only { display: block; color: black; padding: 12mm; } @page { margin: 0; } }";

/** Prints `children` and nothing else, then calls `onDone`. The browser's "Save as PDF" makes the PDF. */
export function PrintOnly({ children, onDone }: { children: React.ReactNode; onDone: () => void }) {
  const [host, setHost] = useState<HTMLElement | null>(null);
  useEffect(() => {
    const el = document.createElement("div");
    el.id = "meno-print-only";
    document.body.appendChild(el);
    setHost(el);
    return () => el.remove();
  }, []);
  useEffect(() => {
    if (!host) return;
    const timer = setTimeout(() => {
      window.print();
      onDone();
    }, 50);
    return () => clearTimeout(timer);
  }, [host, onDone]);
  return host
    ? createPortal(
        <>
          <style>{CSS}</style>
          {children}
        </>,
        host,
      )
    : null;
}
