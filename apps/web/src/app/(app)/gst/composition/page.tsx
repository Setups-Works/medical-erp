import type { Metadata } from "next";
import { CompositionReturnsScreen } from "@/features/gst/components/CompositionReturnsScreen";

export const metadata: Metadata = { title: "Composition returns" };

export default function Page() {
  return <CompositionReturnsScreen />;
}
