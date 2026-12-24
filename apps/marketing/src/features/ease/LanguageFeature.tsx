"use client";

import { useInView, useReducedMotion } from "motion/react";
import { useEffect, useRef, useState } from "react";
import { languages, type Lang } from "@/content/languages";
import { cn } from "@/lib/cn";
import { LanguageScreen } from "./LanguageDemo";

/** The three names are the switch. It shows each language once, then waits for a choice. `children` sit under the names. */
export function LanguageFeature({ children }: { children?: React.ReactNode }) {
  const [lang, setLang] = useState<Lang>("en");
  const [touched, setTouched] = useState(false);
  const root = useRef<HTMLDivElement>(null);
  const seen = useInView(root, { once: true, amount: 0.5 });
  const still = useReducedMotion();
  useEffect(() => {
    if (!seen || still || touched) return;
    const t = (["ta", "hi", "en"] as const).map((l, i) => setTimeout(() => setLang(l), 1900 * (i + 1)));
    return () => t.forEach(clearTimeout);
  }, [seen, still, touched]);
  return (
    <div ref={root} className="grid grid-cols-[minmax(0,1fr)] items-center gap-8 lg:grid-cols-[minmax(0,4fr)_minmax(0,7fr)] lg:gap-[5vw]">
      <div>
        <div role="group" aria-label="Language of the screen" className="flex flex-wrap gap-x-6 lg:block">
          {languages.map((l) => (
            <button key={l.code} type="button" lang={l.code} aria-pressed={lang === l.code} onClick={() => { setTouched(true); setLang(l.code); }}
              className={cn("block py-1.5 text-left text-[clamp(1.9rem,4.4vw,3.9rem)] leading-[1.24] font-semibold tracking-[-0.03em] transition-[color,translate] duration-500 ease-out-expo", lang === l.code ? "text-green lg:translate-x-3" : "text-ink-3/60 hover:text-ink")}>{l.name}</button>
          ))}
        </div>
        {children}
      </div>
      <LanguageScreen lang={lang} />
    </div>
  );
}
