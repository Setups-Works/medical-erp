import { AppShell } from "@/components/layout/AppShell";
import { BrandStrip } from "@/features/branding/components/BrandStrip";
import { SandboxBanner } from "@/features/sandbox/components/SandboxBanner";
import { RequireSession } from "@/features/auth/components/RequireSession";

/** Signed-in workspace: session first, then the sidebar and top bar around every page in this group. */
export default function AppLayout({ children }: { children: React.ReactNode }) {
  return (
    <RequireSession>
      <AppShell>
        <SandboxBanner />
        <BrandStrip />
        {children}
      </AppShell>
    </RequireSession>
  );
}
