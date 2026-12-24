import type { Metadata } from "next";
import { LegalPage } from "@/components/LegalPage";
import { contactEmail } from "@/content/site";

export const metadata: Metadata = { title: "Privacy policy", description: "How Setups Works handles personal data on the Marunthagam website and platform." };

export default function PrivacyPage() {
  return (
    <LegalPage
      eyebrow="Legal"
      title="Privacy policy"
      updated="30 November 2026"
      sections={[
        {
          h: "Who we are",
          p: [
            "Marunthagam is a pharmacy management platform built and operated by Setups Works, India. This policy explains what personal data we handle on this website and in the Marunthagam platform, and why.",
          ],
        },
        {
          h: "This website",
          p: [
            "This website does not use advertising trackers or set cookies for analytics. The demo and pilot forms don't store anything on our servers: they open your own email app with the details you typed, and you choose whether to send them.",
          ],
        },
        {
          h: "What we receive when you contact us",
          list: ["Your name, business name and phone number", "Your email address and city, if you give them", "Anything you write in the message"],
          p: ["We use this only to reply to you and arrange a demo or pilot. Please don't send patient or prescription details."],
        },
        {
          h: "Data inside the Marunthagam platform",
          p: [
            "Pharmacies using Marunthagam are responsible for the business, customer and prescription records they keep in it. We process that data on their behalf to run the service: each business's data is isolated from every other's, encrypted in transit and at rest, backed up daily and access to it is logged.",
          ],
        },
        {
          h: "Your rights",
          p: [
            "You can ask us what personal data we hold about you, ask us to correct it, or ask us to delete it, in line with India's Digital Personal Data Protection Act, 2023.",
          ],
        },
        {
          h: "Contact",
          p: [`Write to ${contactEmail} with any privacy question or request.`],
        },
      ]}
    />
  );
}
