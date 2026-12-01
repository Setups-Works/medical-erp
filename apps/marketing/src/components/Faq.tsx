import Link from "next/link";
import { faqs as allFaqs, links } from "@/content/site";
import { Eyebrow } from "./Eyebrow";

export function Faq({
  items = allFaqs,
  title = "Frequently asked questions",
  showAllLink = false,
}: {
  items?: { q: string; a: string }[];
  title?: string;
  showAllLink?: boolean;
}) {
  return (
    <section className="sec" id="faq">
      <div className="wrap faq-wrap">
        <div className="faq-side">
          <div className="faq-side__inner">
            <Eyebrow>FAQ</Eyebrow>
            <h2 className="faq-title">{title}</h2>
            <p className="body" style={{ fontSize: 17, maxWidth: 360, marginTop: 18 }}>
              Have a question that needs a person to answer? We&apos;re happy to walk you through it.
            </p>
            <div style={{ display: "flex", gap: 24, flexWrap: "wrap", marginTop: 20 }}>
              <Link href={links.demo} style={{ fontSize: 13, fontWeight: 600, letterSpacing: "0.1em" }}>
                → TALK TO THE TEAM
              </Link>
              {showAllLink ? (
                <Link href="/faq/" style={{ fontSize: 13, fontWeight: 600, letterSpacing: "0.1em" }}>
                  → ALL QUESTIONS
                </Link>
              ) : null}
            </div>
          </div>
        </div>
        <div className="faq-list">
          {items.map((f) => (
            <details className="faq reveal" key={f.q}>
              <summary>
                {f.q}
                <svg className="chev" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" aria-hidden="true">
                  <path d="M6 9l6 6 6-6" />
                </svg>
              </summary>
              <p>{f.a}</p>
            </details>
          ))}
        </div>
      </div>
    </section>
  );
}
