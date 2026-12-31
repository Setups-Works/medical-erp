"use client";

import Link from "next/link";
import { useRef } from "react";
import { policies } from "@/content/legal";
import { footerNav, site } from "@/content/site";
import { MOTION_OK, gsap, onceInView, useGSAP } from "@/lib/gsap";

export function SiteFooter() {
  const ref = useRef<HTMLElement>(null);
  useGSAP(() => {
    gsap.matchMedia().add(MOTION_OK, () => {
      const name = ref.current?.querySelector(".foot-name");
      if (!name) return;
      const tween = gsap.from(".foot-letter", { yPercent: 105, duration: 1.2, ease: "expo.out", stagger: 0.045, paused: true });
      return onceInView(name, () => tween.play(), "0px");
    });
  }, { scope: ref });
  return (
    <footer ref={ref} className="on-dark overflow-hidden bg-green-deep text-paper">
      <div className="wrap pt-20">
        <div className="grid gap-12 lg:grid-cols-[1fr_2.4fr]">
          <div>
            <p className="max-w-[20ch] text-[clamp(1.5rem,2.3vw,2rem)] leading-tight font-semibold tracking-[-0.03em]">Software for the pharmacies people rely on.</p>
            <p className="mt-5 text-mint">From <a href={site.companyUrl} className="underline underline-offset-4 hover:text-paper">{site.company}</a>, India</p>
          </div>
          <div className="grid grid-cols-2 gap-x-6 gap-y-10 sm:grid-cols-4">
            {footerNav.map((g) => (
              <nav key={g.title} aria-label={g.title}>
                <p className="mb-3 font-medium">{g.title}</p>
                <ul>{g.links.map((l) => <li key={l.href}><Link href={l.href} className="inline-block py-1.5 text-[16px] text-mint transition-colors hover:text-paper">{l.label}</Link></li>)}</ul>
              </nav>
            ))}
          </div>
        </div>
        <nav aria-label="Policies" className="mt-14 border-t border-paper/15 pt-6"><ul className="flex flex-wrap gap-x-7 gap-y-1">{policies.map((p) => <li key={p.slug}><Link href={p.href} className="inline-block py-1.5 text-[15px] text-mint transition-colors hover:text-paper">{p.title}</Link></li>)}</ul></nav>
        <p className="mt-6 max-w-[78ch] text-[14px] text-mint-2">
          © {new Date().getFullYear()} {site.company}. Bills, brands, people and figures on this site are invented for illustration. {site.name} prepares GST data for you to file and does not replace the pharmacist’s legal responsibility.
        </p>
      </div>
      <p aria-hidden lang="ta" className="foot-name mt-12 flex h-[11.2vw] justify-center overflow-hidden font-tamil text-[15.6vw] leading-[1.3] font-extrabold text-mint select-none">
        {site.tamilName.map((c, i) => <span key={i} className="foot-letter inline-block">{c}</span>)}
      </p>
    </footer>
  );
}
