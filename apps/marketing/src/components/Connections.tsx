import { connections } from "@/content/site";
import { BrandMark } from "./BrandMark";
import { ConstellationWires } from "./ConstellationWires";
import { Eyebrow } from "./Eyebrow";

function Tiles({ items }: { items: { a: string; n: string; c: string }[] }) {
  return (
    <ul className="tiles plain">
      {items.map((t) => (
        <li className="card tile lift" key={t.n}>
          <span className="tile__glyph" style={{ background: t.c }} aria-hidden="true">
            {t.a}
          </span>
          <span className="tile__name">{t.n}</span>
        </li>
      ))}
    </ul>
  );
}

export function Connections() {
  return (
    <section className="sec center" id="connections">
      <div className="wrap">
        <Eyebrow>Hardware · files · GST</Eyebrow>
        <h2 className="h2">Works with the scanners, printers and files you already use</h2>
        <div className="constel reveal">
          <ConstellationWires />
          <Tiles items={connections.left} />
          <div className="hub">
            <div className="hub__mid">
              <div className="hub__core">
                <BrandMark size={48} label="Marunthagam" />
              </div>
            </div>
          </div>
          <Tiles items={connections.right} />
        </div>
        <p className="note">Some connections roll out in later phases. Ask us what&apos;s live today.</p>
      </div>
    </section>
  );
}
