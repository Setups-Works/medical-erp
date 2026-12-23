import { RequireSession } from "@/features/auth/components/RequireSession";
import { PracticeBar } from "@/features/practice/components/PracticeBar";
import { OnboardingShell } from "@/features/onboarding/components/OnboardingShell";

export default function OnboardingLayout({ children }: { children: React.ReactNode }) {
  return (
    <RequireSession>
      <PracticeBar />
      <OnboardingShell>{children}</OnboardingShell>
    </RequireSession>
  );
}
