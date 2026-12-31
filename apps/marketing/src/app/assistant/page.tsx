import { CardTrack } from "@/components/layout/CardTrack";
import { CtaBand } from "@/components/layout/CtaBand";
import { PageHero } from "@/components/layout/PageHero";
import { Section } from "@/components/layout/Section";
import { Note } from "@/components/ui/Note";
import { TwoLists } from "@/components/layout/TwoLists";
import { Stagger } from "@/components/motion/Stagger";
import { ButtonLink } from "@/components/ui/Button";
import { arithmetic, can, rules, sent } from "@/content/assistant";
import { AssistantDemo } from "@/features/assistant/AssistantDemo";
import { Facts } from "@/features/ease/Facts";
import { pageMeta } from "@/lib/seo";

export const metadata = pageMeta("AI assistant", "Ask your pharmacy about sales, stock and expiry in plain words. Answers come from your own records, and the assistant can’t change anything.", "/assistant/");

export default function AssistantPage() {
  return (
    <>
      <PageHero title="Ask. Don’t dig through reports." lead="Type a question the way you’d ask your manager. The answer comes with a table from your own records." stage={<><AssistantDemo /><Note of="ai" /></>}>
        <ButtonLink href="#privacy">What gets sent</ButtonLink><ButtonLink href="/features/reports/" variant="outline">All reports</ButtonLink>
      </PageHero>
      <CardTrack title="What it knows about" text="Everything here comes from the same records as your reports, for the branch you’re in." cards={can.map((c) => ({ ...c }))} />
      <Section title="Clever, on a short lead" text="A shop’s figures aren’t the place for a guess."><Facts items={rules} /></Section>
      <Section id="privacy" title="What leaves your shop, and what never does" text="The words are written by an outside AI service. This is all it gets, and only while the assistant is on." className="pt-0 md:pt-0">
        <TwoLists a={{ t: "Sent, to answer that question", items: sent.goes, icon: "send" }} b={{ t: "Never sent", items: sent.stays }} />
        <p className="mt-5 max-w-[78ch] text-ink-2">Questions and answers are kept in Marunthagam for 90 days with those details already removed. It needs the internet; nothing else in the software depends on it.</p>
      </Section>
      <Section tone="wash" title="And some of it is just good arithmetic" text="These help you every day and use no AI at all. They work whether the assistant is on or off.">
        <Stagger className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">{arithmetic.map((x) => <div key={x.t} className="flex min-h-[210px] flex-col justify-between gap-8 rounded-panel bg-paper p-7"><h3 className="h-card">{x.t}</h3><p className="text-[16px] text-ink-2">{x.d}</p></div>)}</Stagger>
      </Section>
      <CtaBand second={{ label: "Universal search", href: "/search/" }} />
    </>
  );
}
