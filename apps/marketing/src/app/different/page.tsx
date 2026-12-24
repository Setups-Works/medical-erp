import { CtaBand } from "@/components/layout/CtaBand";
import { PageHero } from "@/components/layout/PageHero";
import { Section } from "@/components/layout/Section";
import { ButtonLink } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { ConnectDemo } from "@/features/network/ConnectDemo";
import { MoreTabs } from "@/features/standouts/MoreTabs";
import { MoveDemo } from "@/features/standouts/MoveDemo";
import { RecallDemo } from "@/features/standouts/RecallDemo";
import { SignalsDemo } from "@/features/standouts/SignalsDemo";
import { SwapDemo } from "@/features/standouts/SwapDemo";
import { VerifyDemo } from "@/features/standouts/VerifyDemo";
import { pageMeta } from "@/lib/seo";

export const metadata = pageMeta("What stands out", "Order from linked distributors, switch a bill to cheaper brands, recall a batch, check a bill by QR and more: the parts of Marunthagam you may not expect.", "/different/");

const jumps = [
  { t: "Order in your distributor’s system", href: "#connect", icon: "link" },
  { t: "Cut a whole bill at once", href: "#swap", icon: "pill" },
  { t: "Move stock before it expires", href: "#move", icon: "move" },
  { t: "Notice odd patterns", href: "#signals", icon: "bell" },
  { t: "Stop a bad batch everywhere", href: "#recall", icon: "shield" },
  { t: "Let anyone check a bill", href: "#verify", icon: "eye" },
] as const;

export default function DifferentPage() {
  return (
    <>
      <PageHero title="The parts you didn’t know to ask for" lead="Every pharmacy package makes a bill. These are the things we built because the bill is only half the day."
        stage={
          <nav aria-label="On this page"><ul className="grid grid-cols-2 gap-3 lg:grid-cols-3 lg:gap-4">
            {jumps.map((j, i) => <li key={j.href}><a href={j.href} className={`group flex h-full min-h-[150px] flex-col justify-between gap-5 rounded-panel p-5 transition-colors sm:p-7 lg:min-h-[190px] ${i % 4 === 0 ? "bg-green text-paper hover:bg-green-deep" : i % 4 === 1 ? "bg-green-wash hover:bg-mint" : i % 4 === 2 ? "bg-soft hover:bg-soft-2" : "bg-amber-wash hover:bg-amber-pack"}`}><Icon name={j.icon} className="size-8" /><span className="text-[clamp(1.1rem,1.9vw,1.6rem)] leading-[1.14] font-semibold tracking-[-0.028em]">{j.t}</span></a></li>)}
          </ul></nav>
        } />
      <Section title="Order inside your distributor’s system" text="A one-time code joins the two businesses. After that your purchase order becomes their sales order, with nothing typed twice." id="connect" className="pt-0 md:pt-0">
        <ConnectDemo />
        <ButtonLink href="/network/#compare" variant="outline" className="mt-6 max-w-full whitespace-normal">Compare all your distributors</ButtonLink>
      </Section>
      <Section id="swap" title="The whole bill, for less" text="See every cheaper brand with the same salt and strength at once. The pharmacist and the customer agree to each switch."><SwapDemo /></Section>
      <Section id="move" title="One branch’s waste, another’s sale" text="Stock about to expire is offered to a branch that will sell it in time. If its own branch can still clear it, it stays put."><MoveDemo /></Section>
      <Section id="signals" title="A quiet word, before it’s a loss" text="Each rule counts what one person did in a week and tells you at the limit you choose. It is a reason to look, not proof of anything."><SignalsDemo /></Section>
      <Section id="recall" title="One bad batch, stopped everywhere" text="A recall blocks the batch at every branch and shows which bills it went out on, so you know who to call."><RecallDemo /></Section>
      <Section id="verify" title="A bill anyone can check" text="Each printed invoice carries its own QR code. Scan it to see whether the bill is real and still valid."><VerifyDemo /></Section>
      <Section id="more" tone="wash" title="Smaller, and just as useful"><MoreTabs /></Section>
      <CtaBand second={{ label: "All features", href: "/features/" }} />
    </>
  );
}
