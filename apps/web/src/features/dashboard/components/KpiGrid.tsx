import { Children } from "react";
import { cn } from "./cn";

/**
 * The KPI strip of a dashboard (design/mockups/dashboard-demo.html): one card with hairline dividers. Two across on a
 * phone, then as many as fit (six on a counter PC). `className` replaces the columns from a tablet up.
 */
export function KpiGrid({ children, className }: { children: React.ReactNode; className?: string }) {
  return (
    <ul className={cn("grid grid-cols-[repeat(auto-fit,minmax(150px,1fr))] overflow-hidden rounded-card bg-raised shadow-[0_0_0_1px_var(--line)] ", className ?? "sm:grid-cols-[repeat(auto-fit,minmax(156px,1fr))]")}>
      {Children.map(children, (child) => (
        <li className="min-w-0 shadow-[1px_0_0_var(--line),0_1px_0_var(--line)]">{child}</li>
      ))}
    </ul>
  );
}
