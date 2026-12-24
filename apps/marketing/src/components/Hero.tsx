import Link from "next/link";
import { links } from "@/content/site";
import { AnimatedHeadline } from "./AnimatedHeadline";
import { ArrowIcon } from "./ArrowIcon";
import { MetricPill } from "./MetricPill";

export function Hero() {
  return (
    <section className="hero" id="top">
      <div className="wrap">
        <div className="fade-up">
          <MetricPill />
        </div>
        <AnimatedHeadline
          parts={[
            { text: "Pharmacy billing that " },
            { text: "never stops at the counter", sun: true },
            { text: ", with stock and GST always right" },
          ]}
        />
        <p className="lead fade-up" style={{ ["--d" as string]: "120ms" }}>
          Marunthagam is one platform for medical shops, pharmacy chains and distributors in India. Bill fast from the keyboard, keep
          every batch and expiry in check, and see today&apos;s sales from anywhere — even when the internet doesn&apos;t
          cooperate.
        </p>
        <div className="hero__ctas fade-up" style={{ ["--d" as string]: "180ms" }}>
          <Link href={links.demo} className="btn btn--sun">
            <ArrowIcon size={16} />
            Book a demo
          </Link>
          <a href="#try" className="btn btn--ghost btn--lg">
            Try the billing screen
          </a>
        </div>
        <div className="hero__facts fade-up" style={{ ["--d" as string]: "240ms" }}>
          <span>
            <b>Retail + Wholesale</b> · one platform
          </span>
          <span>
            <b>Offline</b> desktop billing
          </span>
          <span>
            <b>Made for Indian GST</b> · prepare &amp; export
          </span>
        </div>
      </div>
    </section>
  );
}
