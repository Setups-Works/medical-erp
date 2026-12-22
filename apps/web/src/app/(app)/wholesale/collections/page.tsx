import type { Metadata } from "next";
import { CollectionsScreen } from "@/features/collections/components/CollectionsScreen";

export const metadata: Metadata = { title: "Collection tagging" };

// PAGES.md /wholesale/collections (WHS-21): tag bills to a salesman or collector, note collections, assigned vs collected.
export default function Page() {
  return <CollectionsScreen />;
}
