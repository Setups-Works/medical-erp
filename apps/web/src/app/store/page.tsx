import type { Metadata } from "next";
import { Suspense } from "react";
import { StorePageScreen } from "@/features/branches/components/StorePageScreen";

export const metadata: Metadata = { title: "Pharmacy" };

// A branch's public page (OMN-01; PAGES.md /store/[branch]). The site is static, so the page's name is in ?s=.
export default function Page() {
  return (
    <Suspense>
      <StorePageScreen />
    </Suspense>
  );
}
