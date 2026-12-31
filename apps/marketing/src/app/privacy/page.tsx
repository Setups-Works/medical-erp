import { policy } from "@/content/legal";
import { LegalPage } from "@/features/LegalPage";
import { pageMeta } from "@/lib/seo";

export const metadata = pageMeta("Privacy", "What personal data this website and the product handle, and why.", "/privacy/");

export default function PrivacyPage() {
  return <LegalPage policy={policy("privacy")} />;
}
