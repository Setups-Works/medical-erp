import { AppShell } from "@/components/layout/AppShell";
import { BrandStrip } from "@/features/branding/components/BrandStrip";
import { LicenseBanner } from "@/features/subscription/components/LicenseBanner";
import { SandboxBanner } from "@/features/sandbox/components/SandboxBanner";
import { LanguageGate } from "@/features/language/components/LanguageGate";
import { RequireSession } from "@/features/auth/components/RequireSession";

/** Signed-in workspace: session first, then the sidebar and top bar around every page in this group. */
export default function AppLayout({ children }: { children: React.ReactNode }) {
  return (
    <RequireSession offline={children}>
      <LanguageGate>
      <AppShell>
        <SandboxBanner />
        <LicenseBanner />
        <BrandStrip />
        {children}
      </AppShell>
      </LanguageGate>
    </RequireSession>
  );
}
