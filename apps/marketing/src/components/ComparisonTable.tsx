"use client";

import { useMemo, useState } from "react";
import { compareCats, compareRows, products } from "@/content/compare";

/** Interactive competitor matrix: filter by area, hide what everyone has, click a column to highlight it. */
export function ComparisonTable() {
  const [cat, setCat] = useState<string>("All");
  const [onlyDiff, setOnlyDiff] = useState(false);
  const [hl, setHl] = useState(-1);

  const rows = useMemo(
    () => compareRows.filter((r) => (cat === "All" || r.cat === cat) && (!onlyDiff || r.v.includes("0"))),
    [cat, onlyDiff],
  );
  const total = rows.length || 1;

  return (
    <div>
      <div className="x-chips" role="tablist" aria-label="Filter by area">
        {["All", ...compareCats].map((c) => (
          <button key={c} type="button" className={c === cat ? "x-chip is-on" : "x-chip"} onClick={() => setCat(c)}>
            {c}
          </button>
        ))}
      </div>

      <div className="x-covers">
        {products.map((p, i) => {
          const n = rows.filter((r) => r.v.charAt(i) === "1").length;
          return (
            <div className="card x-cv" key={p}>
              <span className="micro">{p}</span>
              <b className="num">
                {n}
                <small>/{rows.length}</small>
              </b>
              <span className="x-bar">
                <i style={{ width: `${(n / total) * 100}%` }} />
              </span>
            </div>
          );
        })}
        <div className="card x-cv x-cv--meno">
          <span className="micro">Marunthagam · planned</span>
          <b className="num">
            {rows.length}
            <small>/{rows.length}</small>
          </b>
          <span className="x-bar">
            <i style={{ width: "100%" }} />
          </span>
        </div>
      </div>

      <div className="card x-cmpwrap">
        <table className="x-cmp">
          <thead>
            <tr>
              <th scope="col">Capability</th>
              {products.map((p, i) => (
                <th key={p} scope="col" className={hl === i ? "is-hl" : ""}>
                  <button type="button" onClick={() => setHl(hl === i ? -1 : i)} aria-pressed={hl === i}>
                    {p}
                  </button>
                </th>
              ))}
              <th scope="col" className={hl === 5 ? "x-meno is-hl" : "x-meno"}>
                <button type="button" onClick={() => setHl(hl === 5 ? -1 : 5)} aria-pressed={hl === 5}>
                  Marunthagam
                </button>
              </th>
            </tr>
          </thead>
          <tbody>
            {rows.map((r) => (
              <tr key={r.a}>
                <th scope="row">{r.a}</th>
                {products.map((p, i) => (
                  <td key={p} className={hl === i ? "is-hl" : ""}>
                    {r.v.charAt(i) === "1" ? (
                      <span className="x-yes" aria-label="Advertised">✓</span>
                    ) : (
                      <span className="x-no" aria-label="Not found">—</span>
                    )}
                  </td>
                ))}
                <td className={hl === 5 ? "x-meno is-hl" : "x-meno"}>
                  <span className="chip chip--dark">PLANNED</span> <span className="x-ids">{r.ids}</span>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <label className="x-check">
        <input type="checkbox" checked={onlyDiff} onChange={(e) => setOnlyDiff(e.target.checked)} />
        Hide features every product has (show only where they differ)
      </label>
    </div>
  );
}
