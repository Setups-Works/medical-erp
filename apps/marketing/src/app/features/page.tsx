import Link from "next/link";
import { CtaBand } from "@/components/layout/CtaBand";
import { PageHero } from "@/components/layout/PageHero";
import { Icon } from "@/components/ui/Icon";
import { ease, extras } from "@/content/ease";
import { FeatureExplorer } from "@/features/FeatureExplorer";
import { pageMeta } from "@/lib/seo";

export const metadata = pageMeta("Features", "Every feature for retail and wholesale pharmacies: billing, stock, purchase, GST, accounts, compliance, reports and more.", "/features/");

export default function FeaturesPage() {
  return (
    <>
      <PageHero title="Every feature, in plain words" lead="Start with the ones you’ll use all day, or search the full list below. Anything marked planned isn’t ready yet."
        stage={
          <div className="grid gap-4">
            <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
              {extras.map((e, i) => <Link key={e.href} href={e.href} className={`group flex min-h-[230px] flex-col justify-between gap-6 rounded-panel p-7 transition-colors ${i === 0 ? "bg-green text-paper hover:bg-green-deep" : "bg-green-wash hover:bg-mint"}`}><span className="flex items-start justify-between"><Icon name={e.icon} className="size-10" /><Icon name="arrow" className="size-7 transition-transform duration-500 ease-out-expo group-hover:translate-x-1.5" /></span><span><span className="block text-[clamp(1.5rem,2.3vw,2rem)] leading-[1.1] font-semibold tracking-[-0.034em]">{e.label}</span><span className={`mt-2 block ${i === 0 ? "text-mint" : "text-ink-2"}`}>{e.note}</span></span></Link>)}
            </div>
            <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
              {ease.map((e) => <Link key={e.href} href={e.href} className="group flex items-center gap-4 rounded-card bg-soft p-5 transition-colors hover:bg-green-wash"><span className="grid size-12 shrink-0 place-items-center rounded-[16px] bg-paper text-green"><Icon name={e.icon} className="size-6" /></span><span><span className="block font-medium">{e.label}</span><span className="block text-[14px] leading-snug text-ink-3">{e.note}</span></span></Link>)}
            </div>
          </div>
        } />
      <FeatureExplorer />
      <CtaBand />
    </>
  );
}
