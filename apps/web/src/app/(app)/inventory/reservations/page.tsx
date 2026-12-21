import type { Metadata } from "next";
import { ReservationsScreen } from "@/features/reservations/components/ReservationsScreen";

export const metadata: Metadata = { title: "Stock reservation" };

export default function Page() {
  return <ReservationsScreen />;
}
