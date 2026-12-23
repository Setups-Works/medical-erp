import type { Metadata } from "next";
import { OffersScreen } from "@/features/offers/components/OffersScreen";

export const metadata: Metadata = { title: "Offers and coupons" };

export default function Page() {
  return <OffersScreen />;
}
