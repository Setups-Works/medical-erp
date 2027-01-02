import type { Metadata } from "next";
import { Suspense } from "react";
import { NewReturnScreen } from "@/features/returns/components/NewReturnScreen";
import { TabPage } from "@/features/workTabs/components/TabPage";

export const metadata: Metadata = { title: "New purchase return" };

// ?type=expiry is read on the client (static export): the screen reads the query, so it sits in Suspense.
export default function Page() {
  return (
    <TabPage>
      <Suspense>
        <NewReturnScreen />
      </Suspense>
    </TabPage>
  );
}
