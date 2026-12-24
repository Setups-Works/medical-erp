import Link from "next/link";
import { PageHero } from "@/components/layout/PageHero";
import { Section } from "@/components/layout/Section";
import { Icon } from "@/components/ui/Icon";
import { legalQuestions, policies, policy } from "@/content/legal";
import { PolicyCard } from "@/features/LegalPage";
import { pageMeta } from "@/lib/seo";

export const metadata = pageMeta("Legal", "Privacy, terms, disclaimer, cookies, refunds, data processing and every other policy, in plain words.", "/legal/");

export default function LegalHub() {
  return (
    <>
      <PageHero title="The small print, made readable" lead="Every policy in one place, each with a short version on top. Written so you can read them without a lawyer."
        stage={
          <ul className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            {legalQuestions.map((x, i) => (
              <li key={x.q}>
                <Link href={policy(x.slug).href} className={`group flex h-full min-h-[270px] flex-col justify-between gap-8 rounded-panel p-6 transition-colors sm:p-7 ${i === 0 ? "bg-green text-paper hover:bg-green-deep" : "bg-green-wash hover:bg-mint"}`}>
                  <span className="text-[clamp(1.5rem,2.1vw,1.85rem)] leading-[1.08] font-semibold tracking-[-0.034em] text-balance">{x.q}</span>
                  <span><span className={`block text-[17px] leading-[1.45] ${i === 0 ? "text-mint" : "text-ink-2"}`}>{x.a}</span><Icon name="arrow" className="mt-4 size-6 transition-transform duration-500 ease-out-expo group-hover:translate-x-1" /></span>
                </Link>
              </li>
            ))}
          </ul>
        } />
      <Section tone="soft" title="All policies">
        <ul className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4 lg:[&>:nth-last-child(-n+2)]:col-span-2">{policies.map((p) => <li key={p.slug}><PolicyCard policy={p} /></li>)}</ul>
      </Section>
    </>
  );
}
