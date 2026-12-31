import Link from "next/link";
import { PageHero } from "@/components/layout/PageHero";
import { ButtonLink } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { type Policy, policies } from "@/content/legal";

const slug = (s: string) => s.toLowerCase().replace(/[^a-z]+/g, "-").replace(/-$/, "");

export function LegalPage({ policy }: { policy: Policy }) {
  const at = policies.indexOf(policy);
  const others = [1, 2, 3].map((n) => policies[(at + n) % policies.length]!);
  return (
    <>
      <PageHero title={policy.title} lead="Last updated 24 December 2026."
        stage={
          <div className="rounded-panel bg-green p-6 text-paper sm:p-9">
            <h2 className="text-[18px] font-medium text-mint">In short</h2>
            <ul className="mt-5 grid gap-6 md:grid-cols-3 md:gap-10">{policy.short.map((s) => <li key={s} className="flex gap-3 text-[clamp(1.2rem,1.7vw,1.45rem)] leading-[1.25] font-medium tracking-[-0.02em]"><Icon name="check" className="mt-1 size-5 shrink-0 text-mint" />{s}</li>)}</ul>
          </div>
        }><ButtonLink href="/legal/" variant="outline">All policies</ButtonLink></PageHero>
      <div className="wrap grid grid-cols-[minmax(0,1fr)] gap-8 pb-16 md:pb-24 lg:grid-cols-[250px_minmax(0,1fr)] lg:gap-[6vw]">
        <nav aria-label="On this page" className="self-start max-lg:hidden lg:sticky lg:top-28">
          <ul className="grid gap-1">{policy.sections.map((s) => <li key={s.h}><a href={`#${slug(s.h)}`} className="block rounded-row px-4 py-2 text-[16px] text-ink-2 transition-colors hover:bg-soft hover:text-ink">{s.h}</a></li>)}</ul>
        </nav>
        <div>
          {policy.sections.map((s) => (
            <section key={s.h} id={slug(s.h)} className="border-t border-line py-8 first:border-0 first:pt-0 md:py-10">
              <h2 className="text-[clamp(1.45rem,2.3vw,1.95rem)] leading-tight tracking-[-0.032em]">{s.h}</h2>
              <div className="mt-3 grid max-w-[66ch] gap-3 text-[18px] text-ink-2">
                {s.p?.map((p) => <p key={p}>{p}</p>)}
                {s.list && <ul className="grid gap-2">{s.list.map((l) => <li key={l} className="flex gap-3"><Icon name="check" className="mt-1 size-5 shrink-0 text-green" />{l}</li>)}</ul>}
              </div>
            </section>
          ))}
        </div>
      </div>
      <section className="bg-soft py-14 md:py-20">
        <div className="wrap">
          <h2 className="mb-7 text-[clamp(1.6rem,2.8vw,2.4rem)] tracking-[-0.036em]">Read next</h2>
          <ul className="grid gap-4 md:grid-cols-3">{others.map((p) => <li key={p.slug}><PolicyCard policy={p} /></li>)}</ul>
        </div>
      </section>
    </>
  );
}

export function PolicyCard({ policy: p }: { policy: Policy }) {
  return (
    <Link href={p.href} className="group flex h-full min-h-[190px] flex-col justify-between gap-6 rounded-panel bg-paper p-6 transition-colors hover:bg-green hover:text-paper">
      <span className="flex items-start justify-between"><span className="grid size-12 place-items-center rounded-[16px] bg-green-wash text-green"><Icon name={p.icon} className="size-6" /></span><Icon name="arrow" className="size-6 transition-transform duration-500 ease-out-expo group-hover:translate-x-1" /></span>
      <span><span className="block text-[21px] leading-tight font-semibold tracking-[-0.026em]">{p.title}</span><span className="mt-1 block text-[16px] text-ink-2 transition-colors group-hover:text-mint">{p.note}</span></span>
    </Link>
  );
}
