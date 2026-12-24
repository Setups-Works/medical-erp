import Link from "next/link";
import { principles } from "@/content/site";
import { Eyebrow } from "./Eyebrow";

/** Case-study layout from the reference, filled with the rules Marunthagam is built on (no invented results). */
export function Principles({ withHeader = true }: { withHeader?: boolean }) {
  return (
    <section className="sec">
      <div className="wrap">
        {withHeader ? (
          <div className="split-head">
            <div>
              <Eyebrow>Built on rules, not hope</Eyebrow>
              <h2 className="h2 h2--left">Your money and stock stay right, by design</h2>
            </div>
            <Link href="/security/" className="link-arrow">
              → How we keep data safe
            </Link>
          </div>
        ) : null}
        <div className="tall-grid">
          {principles.map((p) => (
            <article className="tall lift reveal" key={p.cat} style={{ background: p.bg }}>
              <span className="tall__cat">{p.cat}</span>
              <span>
                <span className="tall__stat num">{p.stat}</span>
                <span className="tall__label">{p.label}</span>
              </span>
            </article>
          ))}
        </div>
      </div>
    </section>
  );
}
