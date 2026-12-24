"use client";

import { useEffect, useRef, useState } from "react";

type Bill = { key: string; synced: boolean };

const SALE_EVERY_MS = 1500;
const SYNC_EVERY_MS = 420;

/**
 * Simulates one counter: bills keep being made; when the internet drops they wait on the PC, and when it returns they
 * drain to the cloud one by one, each exactly once. Plays by itself until the visitor flips the switch.
 */
export function OfflineDemo() {
  const [online, setOnline] = useState(true);
  const [bills, setBills] = useState<Bill[]>([]);
  const [made, setMade] = useState(0);
  const [visible, setVisible] = useState(false);
  const [auto, setAuto] = useState(true);
  const next = useRef(2001);
  const rootRef = useRef<HTMLDivElement>(null);
  const reduced = useRef(false);

  useEffect(() => {
    reduced.current = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    const el = rootRef.current;
    if (!el) return;
    const io = new IntersectionObserver((entries) => setVisible(entries.some((e) => e.isIntersecting)), { threshold: 0.3 });
    io.observe(el);
    return () => io.disconnect();
  }, []);

  // New sales while visible.
  useEffect(() => {
    if (!visible || reduced.current) return;
    const id = window.setInterval(() => {
      const key = `R-${next.current++}`;
      setMade((m) => m + 1);
      // Keep every unsynced bill and only the latest synced ones, so the list stays short.
      setBills((b) => [...b.filter((x) => x.synced).slice(-12), ...b.filter((x) => !x.synced), { key, synced: false }]);
    }, SALE_EVERY_MS);
    return () => window.clearInterval(id);
  }, [visible]);

  // Drain the queue while online.
  useEffect(() => {
    if (!online || !visible) return;
    const id = window.setInterval(() => {
      setBills((b) => {
        const i = b.findIndex((x) => !x.synced);
        if (i < 0) return b;
        return b.map((x, xi) => (xi === i ? { ...x, synced: true } : x));
      });
    }, SYNC_EVERY_MS);
    return () => window.clearInterval(id);
  }, [online, visible]);

  // Autoplay: drop the connection for a while, then bring it back, until the visitor takes over.
  useEffect(() => {
    if (!auto || !visible || reduced.current) return;
    const id = window.setTimeout(() => setOnline((o) => !o), online ? 4500 : 7500);
    return () => window.clearTimeout(id);
  }, [auto, visible, online]);

  const queued = bills.filter((b) => !b.synced);
  const synced = bills.filter((b) => b.synced).slice(-12).reverse();

  const toggle = () => {
    setAuto(false);
    setOnline((o) => !o);
  };

  return (
    <div ref={rootRef} className="card off reveal reveal--scale">
      <div className="off__top">
        <div>
          <div className="micro">Live simulation · Counter 1</div>
          <div style={{ fontSize: 22, fontWeight: 300, letterSpacing: "-0.02em", marginTop: 4 }}>
            {online ? "Online: bills sync as they're made" : "Offline: billing carries on"}
          </div>
        </div>
        <button type="button" role="switch" aria-checked={online} className="switch" onClick={toggle}>
          <span className="switch__track" />
          Internet {online ? "on" : "off"}
          {auto ? <span className="micro" style={{ marginLeft: 4 }}>· auto</span> : null}
        </button>
      </div>

      <div className="off__lanes">
        <div className="off__box">
          <div className="micro">Counter PC · desktop app</div>
          <div style={{ display: "flex", alignItems: "baseline", gap: 10, marginTop: 12 }}>
            <span className="off__big num">{made}</span>
            <span style={{ fontSize: 13, color: "var(--muted)" }}>bills made</span>
          </div>
          <div style={{ fontSize: 13, color: "var(--muted)", marginTop: 10 }}>
            Waiting to sync: <b className="num" style={{ color: queued.length ? "var(--amber-ink)" : "var(--ink)" }}>{queued.length}</b>
          </div>
          <div className="off__chips" aria-hidden="true">
            {queued.slice(-12).map((b) => (
              <span key={b.key} className="bill-chip bill-chip--queued">
                {b.key}
              </span>
            ))}
          </div>
        </div>

        <div className={online ? "wire" : "wire wire--down"} aria-hidden="true">
          <span>{online ? "syncing" : "no internet"}</span>
          <span className="wire__line" />
          <span>{online ? "exactly once" : "queued safely"}</span>
        </div>

        <div className="off__box">
          <div className="micro">Marunthagam cloud</div>
          <div style={{ display: "flex", alignItems: "baseline", gap: 10, marginTop: 12 }}>
            <span className="off__big num">{made - queued.length}</span>
            <span style={{ fontSize: 13, color: "var(--muted)" }}>bills received</span>
          </div>
          <div style={{ fontSize: 13, color: "var(--muted)", marginTop: 10 }}>
            Duplicates: <b style={{ color: "var(--green-ink)" }}>0</b> · each bill carries its own ID
          </div>
          <div className="off__chips" aria-hidden="true">
            {synced.map((b) => (
              <span key={b.key} className="bill-chip bill-chip--synced">
                ✓ {b.key}
              </span>
            ))}
          </div>
        </div>
      </div>
    </div>
  );
}
