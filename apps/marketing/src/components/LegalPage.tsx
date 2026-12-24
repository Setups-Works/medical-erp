import { Eyebrow } from "./Eyebrow";

/** Shell for legal pages. Drafts carry a visible banner until legal review signs them off (LANDING_PAGE.md §8, task 8). */
export function LegalPage({
  eyebrow,
  title,
  updated,
  draft = true,
  sections,
}: {
  eyebrow: string;
  title: string;
  updated: string;
  draft?: boolean;
  sections: { h: string; p?: string[]; list?: string[] }[];
}) {
  return (
    <section className="phero" style={{ textAlign: "left" }}>
      <div className="wrap">
        <div className="legal">
          <div className="fade-up">
            <Eyebrow>{eyebrow}</Eyebrow>
          </div>
          <h1 className="h1 fade-up" style={{ margin: "20px 0 0", fontSize: "clamp(36px, 5vw, 56px)" }}>
            {title}
          </h1>
          <p className="body fade-up" style={{ marginTop: 12 }}>
            Last updated {updated}
          </p>
          {draft ? (
            <div className="legal__draft fade-up" style={{ marginTop: 24 }} role="note">
              <b>Draft — pending legal review.</b> This text is a working draft and is not yet in force. It will be finalised
              before Marunthagam&apos;s public launch.
            </div>
          ) : null}
          {sections.map((s) => (
            <div key={s.h} className="reveal">
              <h2>{s.h}</h2>
              {(s.p ?? []).map((t) => (
                <p key={t.slice(0, 40)}>{t}</p>
              ))}
              {s.list ? (
                <ul>
                  {s.list.map((l) => (
                    <li key={l}>{l}</li>
                  ))}
                </ul>
              ) : null}
            </div>
          ))}
        </div>
      </div>
    </section>
  );
}
