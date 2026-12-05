"use client";

import { useMemo, useState } from "react";
import { glossary } from "@/content/glossary";

export function GlossarySearch() {
  const [q, setQ] = useState("");
  const list = useMemo(() => {
    const s = q.trim().toLowerCase();
    return glossary.filter((g) => !s || (g.t + " " + g.d).toLowerCase().includes(s)).sort((a, b) => a.t.localeCompare(b.t));
  }, [q]);
  return (
    <div>
      <input className="x-inp" type="search" value={q} onChange={(e) => setQ(e.target.value)} placeholder="Search terms, e.g. FEFO, GSTIN, H1" aria-label="Search the glossary" />
      <p className="x-note">{list.length} of {glossary.length} terms</p>
      <dl className="x-gl">
        {list.map((g) => (
          <div className="card x-gi" key={g.t}>
            <dt>{g.t}</dt>
            <dd className="body">{g.d}</dd>
          </div>
        ))}
      </dl>
      {list.length === 0 ? <p className="body">No match. Try another word.</p> : null}
    </div>
  );
}
