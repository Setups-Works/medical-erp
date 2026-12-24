import { PageHero } from "@/components/layout/PageHero";
import { ButtonLink } from "@/components/ui/Button";

const boxes = ["h-24 w-14 bg-green", "h-16 w-20 bg-mint", "h-28 w-12 bg-amber-pack", "", "", "h-20 w-16 bg-mint-2", "h-24 w-14 bg-green"];

export default function NotFound() {
  return (
    <PageHero title="This page is out of stock" lead="The address may have changed, or it never existed." stage={
      <div aria-hidden className="rounded-panel bg-green-wash px-6 pt-14 pb-12 sm:px-14"><div className="flex items-end justify-between border-b-[14px] border-green-deep">{boxes.map((b, i) => <span key={i} className={b ? `rounded-t-[10px] ${b} max-sm:scale-75 max-sm:origin-bottom` : `h-28 w-20 rounded-t-[10px] border-2 border-b-0 border-dashed border-ink-3 ${i === 4 ? "max-sm:hidden" : ""}`} />)}</div></div>
    }><ButtonLink href="/">Go to the home page</ButtonLink><ButtonLink href="/features/" variant="outline">See the features</ButtonLink></PageHero>
  );
}
