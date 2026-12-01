import Link from "next/link";
import { links } from "@/content/site";
import { AnimatedHeadline } from "./AnimatedHeadline";
import { ArrowIcon } from "./ArrowIcon";
import { Eyebrow } from "./Eyebrow";

/** Top of every inner page: eyebrow, animated headline, lead and calls to action over a faded grid. */
export function PageHero({
  eyebrow,
  title,
  lead,
  primary = { label: "Book a demo", href: links.demo },
  secondary,
  children,
}: {
  eyebrow: string;
  title: { text: string; sun?: boolean }[];
  lead?: string;
  primary?: { label: string; href: string } | null;
  secondary?: { label: string; href: string };
  children?: React.ReactNode;
}) {
  return (
    <section className="phero">
      <div className="wrap">
        <div className="fade-up">
          <Eyebrow>{eyebrow}</Eyebrow>
        </div>
        <AnimatedHeadline parts={title} />
        {lead ? (
          <p className="lead fade-up" style={{ ["--d" as string]: "120ms" }}>
            {lead}
          </p>
        ) : null}
        {primary || secondary ? (
          <div className="hero__ctas fade-up" style={{ ["--d" as string]: "180ms" }}>
            {primary ? (
              <Link href={primary.href} className="btn btn--sun">
                <ArrowIcon size={16} />
                {primary.label}
              </Link>
            ) : null}
            {secondary ? (
              <Link href={secondary.href} className="btn btn--ghost btn--lg">
                {secondary.label}
              </Link>
            ) : null}
          </div>
        ) : null}
        {children}
      </div>
    </section>
  );
}
