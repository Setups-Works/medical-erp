import type { Metadata } from "next";
import { CashForecastScreen } from "@/features/financeRegisters/CashForecastScreen";

export const metadata: Metadata = { title: "Cash-flow forecast" };

export default function Page() {
  return <CashForecastScreen />;
}
