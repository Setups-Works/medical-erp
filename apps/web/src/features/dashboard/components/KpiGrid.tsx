import { Children } from "react";

/** The tile row of a dashboard: one column on a phone, two from `sm`, four from `xl`. */
export function KpiGrid({ children }: { children: React.ReactNode }) {
  return (
    <ul className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
      {Children.map(children, (child) => (
        <li className="min-w-0">{child}</li>
      ))}
    </ul>
  );
}
