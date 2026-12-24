import { policy } from "@/content/legal";
import { LegalPage } from "@/features/LegalPage";
import { pageMeta } from "@/lib/seo";

export const metadata = pageMeta("Terms", "Terms for using this website.", "/terms/");

export default function TermsPage() {
  return <LegalPage policy={policy("terms")} />;
}
