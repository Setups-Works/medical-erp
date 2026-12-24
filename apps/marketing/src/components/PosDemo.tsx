"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";

/*
 * A playable counter-billing demo. Invented catalogue, MRP-inclusive prices kept as integer paise so the maths is
 * exact (no floating-point money). Illustrative only: the real rounding rules live in docs/architecture/CALCULATIONS.md.
 */
type Item = {
  id: string;
  name: string;
  salt: string;
  maker: string;
  pack: string;
  mrp: number; // paise, GST-inclusive
  gst: number; // percent
  batch: string;
  exp: string;
  stock: number;
  sch?: "H" | "H1";
};

const CATALOG: Item[] = [
  { id: "p650", name: "Paracetamol 650 mg", salt: "paracetamol", maker: "Arka Pharma", pack: "15 tabs", mrp: 3060, gst: 5, batch: "DL4521", exp: "08/27", stock: 140 },
  { id: "az500", name: "Azithromycin 500 mg", salt: "azithromycin", maker: "Medilane", pack: "3 tabs", mrp: 11950, gst: 5, batch: "AZ0917", exp: "03/27", stock: 42, sch: "H" },
  { id: "cf200", name: "Cefixime 200 mg", salt: "cefixime", maker: "Sunvia Labs", pack: "10 tabs", mrp: 10900, gst: 5, batch: "CF2291", exp: "01/27", stock: 36, sch: "H1" },
  { id: "pt40", name: "Pantoprazole 40 mg", salt: "pantoprazole", maker: "Arka Pharma", pack: "15 tabs", mrp: 15800, gst: 5, batch: "PT0817", exp: "11/27", stock: 64 },
  { id: "ct10", name: "Cetirizine 10 mg", salt: "cetirizine", maker: "Medilane", pack: "10 tabs", mrp: 2150, gst: 5, batch: "CT5530", exp: "06/28", stock: 210 },
  { id: "ors", name: "ORS sachet, orange", salt: "oral rehydration salts", maker: "Sunvia Labs", pack: "21 g", mrp: 2200, gst: 5, batch: "OR1182", exp: "02/28", stock: 95 },
  { id: "spf", name: "Sunscreen SPF 50", salt: "cosmetic", maker: "Kaveri Care", pack: "50 g", mrp: 39900, gst: 18, batch: "SS0091", exp: "09/27", stock: 12 },
];

function rupees(paise: number) {
  const sign = paise < 0 ? "−" : "";
  const abs = Math.abs(paise);
  return `${sign}₹${Math.floor(abs / 100).toLocaleString("en-IN")}.${String(abs % 100).padStart(2, "0")}`;
}

const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms));

export function PosDemo() {
  const [query, setQuery] = useState("");
  const [active, setActive] = useState(0);
  const [cart, setCart] = useState<{ id: string; qty: number }[]>([]);
  const [rx, setRx] = useState(false);
  const [saved, setSaved] = useState<number | null>(null);
  const [billNo, setBillNo] = useState(1042);
  const [autoplay, setAutoplay] = useState(false);
  const inputRef = useRef<HTMLInputElement>(null);
  const rootRef = useRef<HTMLDivElement>(null);
  const cancelled = useRef(false);
  const touched = useRef(false);

  const results = useMemo(() => {
    const q = query.trim().toLowerCase();
    const list = q ? CATALOG.filter((i) => `${i.name} ${i.salt} ${i.maker}`.toLowerCase().includes(q)) : CATALOG;
    return list.slice(0, 4);
  }, [query]);

  const lines = cart
    .map((l) => {
      const item = CATALOG.find((c) => c.id === l.id);
      if (!item) return null;
      const total = item.mrp * l.qty;
      const taxable = Math.round((total * 100) / (100 + item.gst));
      return { item, qty: l.qty, total, taxable, tax: total - taxable };
    })
    .filter((l): l is NonNullable<typeof l> => l !== null);

  const sum = lines.reduce((s, l) => s + l.total, 0);
  const taxable = lines.reduce((s, l) => s + l.taxable, 0);
  const tax = sum - taxable;
  const grand = Math.round(sum / 100) * 100;
  const needsRx = lines.some((l) => l.item.sch);
  const canSave = lines.length > 0 && (!needsRx || rx) && saved === null;

  const add = useCallback((id: string) => {
    setSaved(null);
    setCart((c) => (c.some((l) => l.id === id) ? c.map((l) => (l.id === id ? { ...l, qty: l.qty + 1 } : l)) : [...c, { id, qty: 1 }]));
    setQuery("");
    setActive(0);
  }, []);

  const changeQty = (id: string, d: number) =>
    setCart((c) => c.map((l) => (l.id === id ? { ...l, qty: l.qty + d } : l)).filter((l) => l.qty > 0));

  const save = useCallback(() => {
    setSaved(billNo);
    setBillNo((n) => n + 1);
  }, [billNo]);

  const reset = () => {
    setCart([]);
    setRx(false);
    setSaved(null);
    setQuery("");
    setActive(0);
  };

  const stopAutoplay = () => {
    touched.current = true;
    cancelled.current = true;
    setAutoplay(false);
  };

  const onKeyDown = (e: React.KeyboardEvent) => {
    if (e.key === "F2") {
      e.preventDefault();
      inputRef.current?.focus();
    } else if (e.key === "F10") {
      e.preventDefault();
      if (canSave) save();
    } else if (e.key === "ArrowDown") {
      e.preventDefault();
      setActive((a) => Math.min(a + 1, results.length - 1));
    } else if (e.key === "ArrowUp") {
      e.preventDefault();
      setActive((a) => Math.max(a - 1, 0));
    } else if (e.key === "Enter" && document.activeElement === inputRef.current) {
      e.preventDefault();
      const r = results[active];
      if (r) add(r.id);
    } else if (e.key === "Escape") {
      setQuery("");
    }
  };

  // A short self-playing run the first time the demo scrolls into view; any click or key hands control over.
  const play = useCallback(async () => {
    cancelled.current = false;
    setAutoplay(true);
    const type = async (text: string) => {
      for (let i = 1; i <= text.length; i++) {
        if (cancelled.current) return;
        setQuery(text.slice(0, i));
        await sleep(110);
      }
    };
    const step = async (fn: () => void, wait: number) => {
      if (cancelled.current) return;
      fn();
      await sleep(wait);
    };
    setCart([]);
    setRx(false);
    setSaved(null);
    await sleep(500);
    await type("para");
    await sleep(350);
    await step(() => add("p650"), 300);
    await step(() => add("p650"), 600);
    await type("cefix");
    await sleep(350);
    await step(() => add("cf200"), 1100);
    await step(() => setRx(true), 900);
    await step(() => {
      setSaved(1042);
      setBillNo(1043);
    }, 0);
    setAutoplay(false);
  }, [add]);

  useEffect(() => {
    const el = rootRef.current;
    if (!el || window.matchMedia("(prefers-reduced-motion: reduce)").matches) return;
    const io = new IntersectionObserver(
      (entries) => {
        if (entries.some((e) => e.isIntersecting) && !touched.current) {
          io.disconnect();
          void play();
        }
      },
      { threshold: 0.45 },
    );
    io.observe(el);
    return () => {
      io.disconnect();
      cancelled.current = true;
    };
  }, [play]);

  return (
    <div
      ref={rootRef}
      className="card pos reveal reveal--scale"
      onKeyDown={onKeyDown}
      onPointerDown={() => autoplay && stopAutoplay()}
      onKeyDownCapture={() => autoplay && stopAutoplay()}
    >
      <div className="pos__bar">
        <span>
          <b>Marunthagam</b> · Counter 1 · <span style={{ color: "var(--green-live)" }}>● Online</span>
        </span>
        <span className="pos__keys">
          <span>
            <span className="kbd">F2</span> Search
          </span>
          <span>
            <span className="kbd">↑↓</span>
            <span className="kbd">↵</span> Add
          </span>
          <span>
            <span className="kbd">F10</span> Save &amp; print
          </span>
        </span>
      </div>

      <div className="pos__grid">
        <div className="pos__pane">
          <div className="pos__search">
            <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" aria-hidden="true" style={{ color: "var(--muted)" }}>
              <circle cx="11" cy="11" r="7" />
              <path d="M20 20l-3.5-3.5" />
            </svg>
            <input
              ref={inputRef}
              value={query}
              onChange={(e) => {
                setQuery(e.target.value);
                setActive(0);
              }}
              placeholder="Type a medicine or salt, e.g. para"
              aria-label="Search medicines"
              aria-controls="pos-results"
              autoComplete="off"
              spellCheck={false}
            />
            <span className="kbd">F2</span>
          </div>
          <div className="pos__results" id="pos-results" role="listbox" aria-label="Matching medicines">
            {results.length === 0 ? (
              <div className="pos__empty">No match. Try “para”, “cef” or “ors”.</div>
            ) : (
              results.map((r, i) => (
                <button
                  type="button"
                  key={r.id}
                  role="option"
                  aria-selected={i === active}
                  className="pos__res"
                  onMouseEnter={() => setActive(i)}
                  onClick={() => add(r.id)}
                >
                  <span>
                    <b style={{ fontWeight: 600 }}>{r.name}</b> <small>· {r.maker}</small>
                    {r.sch ? (
                      <span className="chip chip--line" style={{ marginLeft: 6, fontSize: 11, padding: "1px 6px" }}>
                        SCH {r.sch}
                      </span>
                    ) : null}
                  </span>
                  <span className="num">{rupees(r.mrp)}</span>
                  <small className="mono">
                    {r.batch} · Exp {r.exp} · {r.stock} in stock
                  </small>
                </button>
              ))
            )}
          </div>
          <p style={{ fontSize: 12, color: "var(--muted)", marginTop: 12 }}>
            {autoplay ? "Playing a sample bill… click anywhere to take over." : "Earliest-expiry batch is picked automatically."}
          </p>
        </div>

        <div className="pos__pane">
          <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 8 }}>
            <span className="micro">Bill R-{saved ?? billNo}</span>
            <span style={{ fontSize: 13, color: "var(--muted)" }}>Walk-in · UPI</span>
          </div>

          {lines.length === 0 ? (
            <div className="pos__empty" style={{ textAlign: "center", padding: "48px 8px" }}>
              Bill is empty. Search on the left and press Enter.
            </div>
          ) : (
            lines.map((l) => (
              <div className="pos__line" key={l.item.id}>
                <span>
                  <b style={{ fontWeight: 600 }}>{l.item.name}</b>
                  <span className="bill-line__meta mono" style={{ display: "block" }}>
                    {l.item.batch} · Exp {l.item.exp} · GST {l.item.gst}%
                  </span>
                </span>
                <span className="qty" aria-label={`Quantity of ${l.item.name}`}>
                  <button type="button" onClick={() => changeQty(l.item.id, -1)} aria-label="Decrease">
                    −
                  </button>
                  <span className="num">{l.qty}</span>
                  <button type="button" onClick={() => changeQty(l.item.id, 1)} aria-label="Increase">
                    +
                  </button>
                </span>
                <span className="num" style={{ minWidth: 76, textAlign: "right" }}>
                  {rupees(l.total)}
                </span>
              </div>
            ))
          )}

          {needsRx ? (
            rx ? (
              <div className="pos__warn pos__warn--ok">
                <span>✓ Rx captured · Dr. A. Menon (Reg. 48213){lines.some((l) => l.item.sch === "H1") ? " · H1 register entry ready" : ""}</span>
              </div>
            ) : (
              <div className="pos__warn" role="alert">
                <span>Prescription needed for a Schedule {lines.some((l) => l.item.sch === "H1") ? "H1" : "H"} medicine.</span>
                <button type="button" className="btn btn--dark" style={{ height: 32, fontSize: 13 }} onClick={() => setRx(true)}>
                  Add Rx details
                </button>
              </div>
            )
          ) : null}

          <div className="totals num">
            <div>
              <span>Taxable value</span>
              <span>{rupees(taxable)}</span>
            </div>
            <div>
              <span>GST (CGST + SGST)</span>
              <span>{rupees(tax)}</span>
            </div>
            <div>
              <span>Round off</span>
              <span>{rupees(grand - sum)}</span>
            </div>
            <div className="totals__grand">
              <span>Total</span>
              <span>{rupees(grand)}</span>
            </div>
          </div>

          <div className="pos__actions">
            <button type="button" className="btn btn--sun" style={{ padding: "12px 20px" }} disabled={!canSave} onClick={save}>
              <span className="kbd" style={{ background: "transparent" }}>
                F10
              </span>
              Save &amp; print
            </button>
            <button type="button" className="btn btn--ghost" onClick={reset}>
              New bill
            </button>
            {!autoplay && saved !== null ? (
              <button type="button" className="link-arrow" style={{ background: "none", border: 0, cursor: "pointer", font: "inherit" }} onClick={() => void play()}>
                ↻ Replay
              </button>
            ) : null}
          </div>

          {saved !== null ? (
            <div className="printout" aria-live="polite">
              <div className="receipt mono">
                <div style={{ justifyContent: "center", fontWeight: 700 }}>Marunthagam DEMO PHARMACY · BILL R-{saved}</div>
                {lines.map((l) => (
                  <div key={l.item.id}>
                    <span>
                      {l.item.name} ×{l.qty}
                    </span>
                    <span>{rupees(l.total).replace("₹", "")}</span>
                  </div>
                ))}
                <div className="receipt__rule" style={{ fontWeight: 700, color: "var(--ink)" }}>
                  <span>TOTAL (incl. GST)</span>
                  <span>{rupees(grand)}</span>
                </div>
              </div>
            </div>
          ) : null}
        </div>
      </div>
    </div>
  );
}
