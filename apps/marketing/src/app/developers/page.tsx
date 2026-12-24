import { CardTrack } from "@/components/layout/CardTrack";
import { CtaBand } from "@/components/layout/CtaBand";
import { PageHero } from "@/components/layout/PageHero";
import { Section } from "@/components/layout/Section";
import { Stagger } from "@/components/motion/Stagger";
import { ButtonLink } from "@/components/ui/Button";
import { ApiDemo } from "@/features/developers/ApiDemo";
import { KeyCard } from "@/features/developers/KeyCard";
import { WebhookDemo } from "@/features/developers/WebhookDemo";
import { pageMeta } from "@/lib/seo";

export const metadata = pageMeta("Developer API", "Scoped API keys, signed webhooks, safe retries and a practice copy, for connecting your own programs to Marunthagam.", "/developers/");

const steps = [
  { t: "Make a key", d: "Tick what the program needs. The secret is shown once.", code: "items.read\norders.write" },
  { t: "Swap it for a token", d: "It lasts 15 minutes, so the secret rarely travels.", code: "curl -u \"KEY_ID:SECRET\" \\\n  -d grant_type=client_credentials \\\n  …/api/v1/oauth/token" },
  { t: "Make the call", d: "The same API the app itself uses.", code: "curl -H \"Authorization: \\\n  Bearer TOKEN\" \\\n  …/api/v1/items" },
];
const manners = [
  { t: "Money is text", d: "“190.0000”, not 190.0. Nothing is lost in rounding on the way.", icon: "file" },
  { t: "Send it twice, get it once", d: "Put an Idempotency-Key on a write. If the line drops, send it again and you get the first answer back.", icon: "shield" },
  { t: "Two people, one record", d: "Send back the version you read. If someone changed it meanwhile, you’re told instead of overwriting them.", icon: "users" },
  { t: "Errors with a fixed name", d: "API_SCOPE_MISSING stays API_SCOPE_MISSING. Decide by the code, not the sentence.", icon: "code" },
  { t: "Told when to slow down", d: "Each key has its own calls a minute, up to 600. Over that, the answer says how many seconds to wait.", icon: "clock" },
  { t: "New fields, never missing ones", d: "Within version 1 we only add. Ignore what you don’t know and your program keeps working.", icon: "plus" },
] as const;
const ideas = [
  { t: "Your web shop", d: "Show real stock and prices, and send each order in as a sales order to confirm." },
  { t: "Your reports", d: "Pull bills and purchases into the spreadsheet or dashboard you already trust." },
  { t: "Your delivery app", d: "Hear when an order is confirmed and send a rider." },
  { t: "Clinic and hospital systems", d: "Send prescriptions, admissions and ward requests straight to the pharmacy." },
];

export default function DevelopersPage() {
  return (
    <>
      <PageHero title="Build on it" lead="A plain REST API with keys that open only what you allow. Take a permission away below and watch the call fail." stage={<ApiDemo />}>
        <ButtonLink href="#start">First call</ButtonLink><ButtonLink href="#webhooks" variant="outline">Webhooks</ButtonLink>
      </PageHero>
      <Section id="start" tone="wash" title="From nothing to a first call">
        <Stagger className="grid grid-cols-[minmax(0,1fr)] gap-4 lg:grid-cols-3">
          {steps.map((s) => <div key={s.t} className="flex flex-col rounded-panel bg-paper p-6 sm:p-8"><h3 className="text-[clamp(1.4rem,2vw,1.8rem)] leading-tight tracking-[-0.03em]">{s.t}</h3><p className="mt-2 mb-6 text-ink-2">{s.d}</p><pre translate="no" tabIndex={0} aria-label={`${s.t}, code`} className="mt-auto min-h-[118px] overflow-x-auto rounded-card bg-soft p-5 font-mono text-[13.5px] leading-[1.7]">{s.code}</pre></div>)}
        </Stagger>
      </Section>
      <Section id="webhooks" title="Don’t keep asking. We’ll tell you." text="Give us an address and we call it when something happens. Leave your program switched off, send a message, then switch it on."><WebhookDemo /><p className="mt-5 max-w-[80ch] text-ink-2">Tries are spread over about 21 hours; here they’re quicker. After ten failed messages in a row the webhook is switched off. Messages cover bills, sales orders, purchases and customer payments. Sales returns and credit notes don’t send one yet.</p></Section>
      <Section title="A key you can hand over calmly" text="Lost it, or parted ways with the developer? It stops working the moment you revoke it." className="pt-0 md:pt-0"><KeyCard /></Section>
      <CardTrack title="Good manners, built in" cards={manners.map((m) => ({ ...m }))} />
      <Section title="What people connect" text="Everything a program does is recorded with the name of its key.">
        <Stagger className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">{ideas.map((x, i) => <div key={x.t} className={`flex min-h-[220px] flex-col justify-between gap-8 rounded-panel p-7 ${i === 0 ? "bg-green text-paper" : "bg-soft"}`}><h3 className="h-card">{x.t}</h3><p className={i === 0 ? "text-mint" : "text-ink-2"}>{x.d}</p></div>)}</Stagger>
      </Section>
      <section className="wrap"><div className="flex flex-col justify-between gap-6 rounded-panel bg-soft p-7 sm:p-10 lg:flex-row lg:items-center"><div><h2 className="text-[clamp(1.6rem,2.8vw,2.4rem)] leading-tight tracking-[-0.036em]">Break the practice copy, not the shop</h2><p className="mt-2 max-w-[62ch] text-ink-2">A practice copy has your medicines and settings but no real customers, stock or bills, and it never sends an email or a text. Build there, then change one key to go live. The full list of calls and the OpenAPI file are inside the app.</p></div><ButtonLink href="/integrations/" variant="outline" className="self-start bg-paper lg:self-auto">Ready-made connections</ButtonLink></div></section>
      <CtaBand title="Tell us what you’d connect" text="Say so when you join the list, and we’ll tell you whether the API covers it today." second={{ label: "Ask a question", href: "/contact/" }} />
    </>
  );
}
