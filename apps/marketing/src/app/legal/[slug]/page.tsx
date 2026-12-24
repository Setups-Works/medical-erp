import type { Metadata } from "next";
import { policies, policy } from "@/content/legal";
import { LegalPage } from "@/features/LegalPage";
import { pageMeta } from "@/lib/seo";

type Props = { params: Promise<{ slug: string }> };
export const dynamicParams = false;
/** Privacy and terms keep their own short addresses. */
export const generateStaticParams = () => policies.filter((p) => p.href.startsWith("/legal/")).map(({ slug }) => ({ slug }));

export async function generateMetadata({ params }: Props): Promise<Metadata> {
  const p = policy((await params).slug);
  return pageMeta(p.title, `${p.note}. ${p.short.join(". ")}.`, p.href);
}

export default async function PolicyPage({ params }: Props) {
  return <LegalPage policy={policy((await params).slug)} />;
}
