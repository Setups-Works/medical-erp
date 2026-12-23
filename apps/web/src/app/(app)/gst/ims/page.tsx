import type { Metadata } from "next";
import { ImsScreen } from "@/features/gst/components/ImsScreen";

export const metadata: Metadata = { title: "Invoice Management System" };

export default function Page() {
  return <ImsScreen />;
}
