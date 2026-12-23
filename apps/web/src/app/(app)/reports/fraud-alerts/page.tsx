import type { Metadata } from "next";
import { FraudAlertsScreen } from "@/features/fraudAlerts/components/FraudAlertsScreen";

export const metadata: Metadata = { title: "Fraud alerts" };

// PAGES.md /reports/fraud-alerts (SEC-05): alerts from the rules, cases with notes, and the rules' thresholds.
export default function Page() {
  return <FraudAlertsScreen />;
}
