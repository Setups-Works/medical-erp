import { ButtonLink } from "@/components/ui/Button";
import { Tag } from "@/components/ui/Panel";
import { Sheet } from "@/components/ui/Sheet";
import { safe, ways } from "@/content/network";
import { rupees } from "@/lib/money";
import { CompareDemo } from "./CompareDemo";
import { medicines, ranked } from "./offers";

const sample = medicines[0]!;
const best = ranked(sample.offers, sample.start)[0]!;
const packs = sample.start + best.free;

const title = "text-[clamp(1.6rem,2.8vw,2.3rem)] leading-[1.1] tracking-[-0.034em]";

/** The comparison as a page of its own: the idea, a worked example, the demo, where prices come from and what ordering does. */
export function CompareSheet({ open, onClose }: { open: boolean; onClose: () => void }) {
  return (
    <Sheet open={open} onClose={onClose} title="Compare your distributors">
      <div className="grid gap-7 rounded-panel bg-soft p-6 sm:p-9 lg:grid-cols-2 lg:items-center lg:gap-12">
        <p className="text-[clamp(1.25rem,2.1vw,1.7rem)] leading-[1.3] font-medium tracking-[-0.022em] text-ink-3"><strong className="font-semibold text-ink">The cheapest rate isn’t always the cheapest strip.</strong> A scheme gives you strips you don’t pay for. Marunthagam counts them, takes off any discount, and shows what each strip really costs.</p>
        <dl className="num rounded-card bg-paper p-5 text-[16px] sm:p-7 sm:text-[17px]">
          <div className="flex justify-between gap-4 pb-3.5"><dt className="text-ink-2">{sample.start} strips at {rupees(best.rate)}</dt><dd className="shrink-0 font-medium">{rupees(best.amount)}</dd></div>
          <div className="flex justify-between gap-4 border-t border-line py-3.5"><dt className="text-ink-2">Free with the scheme</dt><dd className="shrink-0 font-medium">{best.free} strips</dd></div>
          <div className="flex justify-between gap-4 border-t border-line py-3.5"><dt className="text-ink-2">Strips you receive</dt><dd className="shrink-0 font-medium">{packs}</dd></div>
          <div className="flex items-baseline justify-between gap-4 border-t border-line pt-4"><dt className="font-medium">Real cost a strip</dt><dd className="text-[32px] leading-none font-semibold tracking-[-0.035em] text-green">{rupees(best.each)}</dd></div>
        </dl>
      </div>

      <section className="pt-12 sm:pt-16">
        <h3 className={title}>Try it</h3>
        <p className="mt-2 mb-6 max-w-[62ch] text-ink-2">Pick a medicine and set how many strips you need. The offers are put in order again, cheapest real cost first. A distributor who is short drops to the bottom.</p>
        <CompareDemo />
      </section>

      <section className="pt-12 sm:pt-16">
        <h3 className={title}>Where the prices come from</h3>
        <div className="mt-6 grid gap-4 md:grid-cols-3">
          {ways.map((w) => <div key={w.t} className="rounded-card bg-soft p-6"><Tag tone={w.tag === "Live" ? "green" : "plain"}>{w.tag}</Tag><h4 className="mt-4 text-[20px] leading-tight font-semibold tracking-[-0.022em]">{w.t}</h4><p className="mt-2 text-[16px] text-ink-2">{w.d}</p></div>)}
        </div>
      </section>

      <section className="pt-12 sm:pt-16">
        <h3 className={title}>What happens when you order</h3>
        <dl className="mt-6 grid gap-x-12 md:grid-cols-2">
          {safe.map((s) => <div key={s.t} className="border-t border-line py-5"><dt className="text-[19px] font-semibold tracking-[-0.02em]">{s.t}</dt><dd className="mt-1.5 max-w-[52ch] text-[16px] text-ink-2">{s.d}</dd></div>)}
        </dl>
      </section>

      <div className="mt-8 flex flex-wrap items-center justify-between gap-5 rounded-panel bg-green-wash p-6 sm:p-9">
        <p className="max-w-[30ch] text-[clamp(1.25rem,2vw,1.6rem)] leading-[1.2] font-semibold tracking-[-0.028em]">Link your first distributor with a code</p>
        <div className="flex flex-wrap gap-3"><ButtonLink href="/network/#connect">Link with a code</ButtonLink><ButtonLink href="/network/" variant="outline" className="bg-paper">How the network works</ButtonLink></div>
      </div>
    </Sheet>
  );
}
