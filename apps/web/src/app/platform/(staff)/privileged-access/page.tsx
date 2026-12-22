import type { Metadata } from "next";
import { PrivilegedAccessScreen } from "@/features/platform/components/PrivilegedAccessScreen";

export const metadata: Metadata = { title: "Privileged access" };

export default function Page() {
  return <PrivilegedAccessScreen />;
}
