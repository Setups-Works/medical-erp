import type { Metadata } from "next";
import { PosStyleOrderPrototype } from "@/features/purchase/components/PosStyleOrderPrototype";

export const metadata: Metadata = { title: "New purchase order" };

// PAGES.md route /purchase/orders/new: a sub-page of Purchase orders, reached from its "New purchase order" button.
export default function Page() {
  return <PosStyleOrderPrototype />;
}
