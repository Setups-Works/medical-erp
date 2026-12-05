import Link from "next/link";
import { links } from "@/content/site";
import { ArrowIcon } from "./ArrowIcon";

/** Closing call to action used at the bottom of every page. */
export function CtaBand({
  title = "Run your pharmacy on software that keeps up with the counter",
  secondary = { label: "Explore all features", href: "/features/" },
}: {
  title?: string;
  secondary?: { label: string; href: string } | null;
}) {
  return (
    <section className="final">
      <div className="wrap">
        <h2 className="h2 reveal">{title}</h2>
        <div className="hero__ctas reveal" style={{ marginTop: 32 }}>
          <Link href={links.demo} className="btn btn--sun">
            <ArrowIcon size={16} />
            Book a demo
          </Link>
          {secondary ? (
            <Link href={secondary.href} className="btn btn--ghost btn--lg">
              {secondary.label}
            </Link>
          ) : null}
        </div>
      </div>
    </section>
  );
}
