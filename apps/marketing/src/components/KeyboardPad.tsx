"use client";

import { useEffect, useRef, useState } from "react";

const KEYS = [
  { k: "F2", n: "Search item", d: "Focus the item search. Type a name or salt, or scan a barcode." },
  { k: "F4", n: "Customer", d: "Pick a customer or quick-add one by phone number." },
  { k: "F5", n: "Doctor", d: "Attach the prescribing doctor for Schedule drugs." },
  { k: "F6", n: "Batch", d: "Open the batch picker, with first-expiry-first-out as the default." },
  { k: "F8", n: "Hold bill", d: "Park this bill and start another. Recall it any time." },
  { k: "F9", n: "Payment", d: "Split across cash, UPI, card or credit." },
  { k: "F10", n: "Save & print", d: "Post the bill, write the stock movements and print." },
  { k: "Esc", n: "Cancel", d: "Back out of a dialog without losing the bill." },
];

/** Press the real key or click it: shows what each counter shortcut does. */
export function KeyboardPad() {
  const [sel, setSel] = useState<string | null>(null);
  const ref = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const on = (e: KeyboardEvent) => {
      const el = ref.current;
      if (!el) return;
      const r = el.getBoundingClientRect();
      if (r.top > window.innerHeight || r.bottom < 0) return;
      const key = e.key === "Escape" ? "Esc" : e.key;
      if (KEYS.some((x) => x.k === key)) {
        e.preventDefault();
        setSel(key);
      }
    };
    window.addEventListener("keydown", on);
    return () => window.removeEventListener("keydown", on);
  }, []);

  const cur = KEYS.find((x) => x.k === sel);
  return (
    <div className="x-kb" ref={ref}>
      <div className="x-keys">
        {KEYS.map((x) => (
          <button key={x.k} type="button" className={x.k === sel ? "x-key is-hit" : "x-key"} onClick={() => setSel(x.k)}>
            {x.k}
            <small>{x.n}</small>
          </button>
        ))}
      </div>
      <div className="card x-kout" aria-live="polite">
        {cur ? (
          <>
            <b>{cur.k} · {cur.n}</b>
            <p className="body">{cur.d}</p>
          </>
        ) : (
          <>
            <b>Press a key or click one</b>
            <p className="body">Every counter action has a shortcut, so a trained operator never leaves the keyboard. Try F2, F4, F8 or F10.</p>
          </>
        )}
      </div>
    </div>
  );
}
