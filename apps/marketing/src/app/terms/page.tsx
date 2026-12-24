import type { Metadata } from "next";
import { LegalPage } from "@/components/LegalPage";
import { contactEmail } from "@/content/site";

export const metadata: Metadata = { title: "Terms of use", description: "Terms for using the Marunthagam website and platform." };

export default function TermsPage() {
  return (
    <LegalPage
      eyebrow="Legal"
      title="Terms of use"
      updated="30 November 2026"
      sections={[
        {
          h: "About these terms",
          p: [
            "These terms cover your use of the Marunthagam website. Use of the Marunthagam platform itself is governed by the agreement your business signs with Setups Works.",
          ],
        },
        {
          h: "Information on this site",
          p: [
            "We describe Marunthagam as accurately as we can. Some features are marked as planned for a later phase; availability can change, and the details agreed in your demo or contract take precedence.",
            "Sample bills, medicines and names shown on this site are invented for illustration.",
          ],
        },
        {
          h: "Compliance",
          p: [
            "Marunthagam helps you prepare, validate and export GST data and keep registers such as the Schedule H1 register. It does not file returns on your behalf and does not replace the legal responsibilities of the pharmacist or the business.",
          ],
        },
        {
          h: "Acceptable use",
          list: [
            "Don't try to access data or systems that aren't yours.",
            "Don't interfere with the site's security or availability.",
            "Don't submit other people's personal data through our forms.",
          ],
        },
        {
          h: "Contact",
          p: [`Questions about these terms: ${contactEmail}.`],
        },
      ]}
    />
  );
}
