import type { Metadata } from "next";
import { Suspense } from "react";
import { PublicFeedbackScreen } from "@/features/crm/components/PublicFeedbackScreen";

export const metadata: Metadata = { title: "Your feedback", robots: { index: false, follow: false } };

// The page behind the link on a bill (ENG-02). No sign-in; the token in the address is the key.
export default function Page() {
  return (
    <Suspense>
      <PublicFeedbackScreen />
    </Suspense>
  );
}
