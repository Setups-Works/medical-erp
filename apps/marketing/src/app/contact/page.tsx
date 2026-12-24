import Link from "next/link";
import { PageHero } from "@/components/layout/PageHero";
import { Icon } from "@/components/ui/Icon";
import { EnquiryForm } from "@/features/EnquiryForm";
import { site } from "@/content/site";
import { pageMeta } from "@/lib/seo";

export const metadata = pageMeta("Contact", `Ask ${site.company} about ${site.name}.`, "/contact/");

export default function ContactPage() {
  const web = site.companyUrl.replace("https://", "");
  const ways = [
    ...(site.email ? [{ t: "Email", v: site.email, href: `mailto:${site.email}`, icon: "send" as const }] : []),
    { t: site.company, v: web, href: site.companyUrl, icon: "globe" as const },
    { t: "Quick answers", v: "Common questions", href: "/faq/", icon: "chat" as const },
    { t: "Want to use it?", v: "Join the early list", href: "/early-access/", icon: "check" as const },
  ];
  return (
    <>
      <PageHero title="Ask us anything" lead="A feature you depend on, a printer you own, a rule you’re unsure about. If the answer is “not yet”, that’s what we’ll say." aside={<EnquiryForm subject={`Question about ${site.name}`} button="Prepare my message" />} />
      <section aria-label="Other ways" className="wrap grid gap-4 pb-28 sm:grid-cols-2 lg:grid-cols-4">
        {ways.map((w) => <Link key={w.t} href={w.href} className="group flex min-h-[190px] flex-col justify-between gap-8 rounded-panel bg-green-wash p-7 transition-colors hover:bg-mint"><span className="flex items-start justify-between text-green"><Icon name={w.icon} className="size-8" /><Icon name="arrow" className="size-6 transition-transform duration-500 ease-out-expo group-hover:translate-x-1" /></span><span><span className="block text-ink-2">{w.t}</span><span className="block text-[22px] leading-tight font-semibold tracking-[-0.026em]">{w.v}</span></span></Link>)}
      </section>
    </>
  );
}
