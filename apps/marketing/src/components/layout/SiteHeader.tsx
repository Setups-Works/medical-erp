"use client";

import { AnimatePresence, motion } from "motion/react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { ButtonLink } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { ease as easeLinks, extras } from "@/content/ease";
import { modules } from "@/content/modules";
import { cta, mainNav, site } from "@/content/site";
import { cn } from "@/lib/cn";
import { Wordmark } from "./Wordmark";

const ease = [0.16, 1, 0.3, 1] as const;

export function SiteHeader() {
  const path = usePathname();
  const [open, setOpen] = useState<"features" | "menu" | null>(null);
  const root = useRef<HTMLElement>(null);

  useEffect(() => setOpen(null), [path]);
  useEffect(() => {
    if (!open) return;
    const key = (e: KeyboardEvent) => e.key === "Escape" && setOpen(null);
    const down = (e: PointerEvent) => !root.current?.contains(e.target as Node) && setOpen(null);
    window.addEventListener("keydown", key);
    window.addEventListener("pointerdown", down);
    if (open === "menu") document.documentElement.style.overflow = "hidden";
    return () => {
      window.removeEventListener("keydown", key);
      window.removeEventListener("pointerdown", down);
      document.documentElement.style.overflow = "";
    };
  }, [open]);

  const link = (on: boolean) => cn("rounded-full px-2 py-2 text-[15px] whitespace-nowrap xl:px-4 xl:text-[16px] transition-colors hover:text-green", on ? "font-medium text-green" : "text-ink-2");
  return (
    <header ref={root} className="sticky top-0 z-50 bg-paper" onMouseLeave={() => open === "features" && setOpen(null)}>
      <div className="wrap flex h-[76px] items-center justify-between gap-6 lg:gap-3 xl:gap-6">
        <Wordmark />
        <nav aria-label="Main" className="hidden items-center lg:flex">
          <button type="button" aria-expanded={open === "features"} aria-controls="features-menu" onClick={() => setOpen(open === "features" ? null : "features")} onMouseEnter={() => setOpen("features")}
            className={cn(link(path.startsWith("/features") || [...easeLinks, ...extras].some((e) => e.href === path)), "flex items-center gap-1")}>
            Features <Icon name="chevron" className={cn("size-4 transition-transform duration-300", open === "features" && "rotate-180")} />
          </button>
          {mainNav.map((l) => <Link key={l.href} href={l.href} aria-current={path === l.href ? "page" : undefined} onMouseEnter={() => setOpen(null)} className={link(path === l.href)}>{l.label}</Link>)}
        </nav>
        <div className="flex items-center gap-2">
          {site.appUrl && <a href={site.appUrl} className={cn(link(false), "hidden xl:block")}>Sign in</a>}
          <ButtonLink href={cta.href} className="min-h-11 px-5 max-sm:hidden lg:max-xl:px-4 lg:max-xl:text-[15px]">{cta.label}</ButtonLink>
          <button type="button" aria-expanded={open === "menu"} aria-label={open === "menu" ? "Close menu" : "Open menu"} onClick={() => setOpen(open === "menu" ? null : "menu")} className="grid size-11 place-items-center rounded-full bg-soft lg:hidden">
            <Icon name={open === "menu" ? "close" : "menu"} />
          </button>
        </div>
      </div>

      <AnimatePresence>
        {open === "features" && (
          <motion.div id="features-menu" initial={{ clipPath: "inset(0 0 100% 0)" }} animate={{ clipPath: "inset(0 0 -20% 0)" }} exit={{ clipPath: "inset(0 0 100% 0)" }} transition={{ duration: 0.4, ease }}
            className="absolute inset-x-0 top-full hidden border-b border-line bg-paper lg:block">
            <div className="wrap pt-3 pb-8">
              <div className="grid grid-cols-[minmax(0,1fr)_300px] gap-6 xl:grid-cols-[minmax(0,1fr)_340px] xl:gap-10">
              <div>
              <ul className="-ml-4 grid grid-cols-2 content-start gap-x-4 gap-y-1 xl:grid-cols-3">
                {modules.map((m) => (
                  <li key={m.slug}><Link href={`/features/${m.slug}/`} className="block rounded-row px-4 py-2.5 transition-colors hover:bg-soft lg:max-xl:py-2"><span className="block font-medium">{m.name}</span><span className="block text-[14px] leading-snug text-ink-3 lg:max-xl:truncate">{m.note}</span></Link></li>
                ))}
              </ul>
              </div>
              <nav aria-labelledby="ease-menu" className="flex flex-col rounded-panel bg-soft p-4">
                <p id="ease-menu" className="px-3 pt-2 pb-2 font-medium">Everyday ease</p>
                <ul className="flex grow flex-col justify-around">
                  {easeLinks.map((e) => (
                    <li key={e.href}><Link href={e.href} className="group flex items-center gap-4 rounded-card p-3 transition-colors hover:bg-paper">
                      <span className="grid size-11 shrink-0 place-items-center rounded-[14px] bg-paper text-green transition-colors group-hover:bg-green group-hover:text-paper"><Icon name={e.icon} /></span>
                      <span><span className="block font-medium">{e.label}</span><span className="block text-[14px] leading-snug text-ink-3">{e.note}</span></span>
                    </Link></li>
                  ))}
                </ul>
              </nav>
              </div>
              <ul className="mt-4 grid grid-cols-4 gap-2 xl:gap-3">
                {extras.map((e, i) => (
                  <li key={e.href}><Link href={e.href} className={cn("group flex h-full flex-col justify-between gap-4 rounded-card p-4 transition-colors", i ? "bg-green-wash hover:bg-mint" : "bg-green text-paper hover:bg-green-deep")}>
                    <span className="flex items-center justify-between"><Icon name={e.icon} className="size-6" /><Icon name="arrow" className="size-5 transition-transform duration-500 ease-out-expo group-hover:translate-x-1" /></span>
                    <span><span className="block leading-tight font-medium">{e.label}</span><span className={cn("mt-1 block text-[14px] leading-snug", i ? "text-ink-2" : "text-mint")}>{e.note}</span></span>
                  </Link></li>
                ))}
              </ul>
              <p className="mt-4 flex gap-8 font-medium text-green">
                <Link href="/features/" className="inline-flex items-center gap-2">All features <Icon name="arrow" className="size-4" /></Link>
                <Link href="/different/" className="inline-flex items-center gap-2">What stands out <Icon name="arrow" className="size-4" /></Link>
              </p>
            </div>
          </motion.div>
        )}
        {open === "menu" && (
          <motion.nav aria-label="Menu" initial={{ opacity: 0, y: -12 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0, y: -12 }} transition={{ duration: 0.3, ease }}
            className="absolute inset-x-0 top-full h-[calc(100dvh-76px)] overflow-y-auto bg-paper lg:hidden">
            <div className="wrap flex min-h-full flex-col pt-4 pb-8">
              {[{ label: "All features", href: "/features/" }, ...extras, ...easeLinks, ...mainNav, { label: "What stands out", href: "/different/" }, { label: "Questions", href: "/faq/" }, { label: "Contact", href: "/contact/" }].map((l, i) => (
                <motion.div key={l.href} initial={{ opacity: 0, y: 20 }} animate={{ opacity: 1, y: 0 }} transition={{ delay: 0.04 * i, duration: 0.4, ease }}>
                  <Link href={l.href} onClick={() => setOpen(null)} className="block border-b border-line py-3.5 text-[26px] font-semibold tracking-[-0.03em]">{l.label}</Link>
                </motion.div>
              ))}
              <ButtonLink href={cta.href} onClick={() => setOpen(null)} className="mt-8 w-full">{cta.label}</ButtonLink>
              {site.appUrl && <a href={site.appUrl} className="mt-4 text-center font-medium">Sign in</a>}
            </div>
          </motion.nav>
        )}
      </AnimatePresence>
    </header>
  );
}
