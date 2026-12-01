import Link from "next/link";
import { editions } from "@/content/site";
import { Eyebrow } from "./Eyebrow";
import { ProductCarousel } from "./ProductCarousel";

/** Products carousel (design.md §5.7): illustration panel in the category's striped colour → eyebrow → H3 → body. */
export function EditionCards() {
  return (
    <section className="sec center" id="editions">
      <div className="wrap">
        <Eyebrow>Two editions · one platform</Eyebrow>
        <h2 className="h2">Everything your pharmacy runs on, from the counter to the CA</h2>
      </div>
      <ProductCarousel labels={editions.map((e) => e.tag)}>
        {editions.map((e) => (
          <Link href={e.href} className="card prod" key={e.tag}>
            <div className={`prod__art stripes ${e.art}`} style={{ height: 240 }}>
              <div className="prod__mock">
                <div style={{ fontSize: 11, fontWeight: 700, letterSpacing: "0.08em", color: e.ink }}>{e.mockTitle}</div>
                {e.rows.map((r) => (
                  <div className="prod__row" key={r.a}>
                    <span>{r.a}</span>
                    <b style={{ color: e.ink }}>{r.b}</b>
                  </div>
                ))}
              </div>
            </div>
            <div className="prod__body">
              <div className="prod__tag" style={{ color: e.ink }}>
                {e.tag}
              </div>
              <h3 className="h3" style={{ marginTop: 10 }}>
                {e.title}
              </h3>
              <p className="body" style={{ marginTop: 8 }}>
                {e.body}
              </p>
              <span className="prod__more">
                Learn more
                <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" aria-hidden="true">
                  <path d="M5 12h14M13 6l6 6-6 6" />
                </svg>
              </span>
            </div>
          </Link>
        ))}
      </ProductCarousel>
    </section>
  );
}
