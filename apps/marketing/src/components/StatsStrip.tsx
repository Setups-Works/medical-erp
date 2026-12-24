import { CountUp } from "./CountUp";

const stats = [
  { to: 489, label: "planned features, each with an ID, edition, phase and priority" },
  { to: 5, label: "competing products audited feature by feature" },
  { to: 2, label: "editions on one core: Retail and Wholesale" },
  { to: 8, label: "delivery phases, P0 to P7" },
  { to: 7, suffix: " mo", label: "estimated to pilot-ready" },
  { to: 3, label: "pilot pharmacies planned: two retail, one wholesale" },
  { to: 20, prefix: "< ", suffix: " s", label: "target to bill a five-line prescription" },
  { to: 0, label: "stock or GST discrepancies allowed in the pilot audit" },
];

/** Planning facts, not customer metrics: Marunthagam has no customers yet and says so. */
export function StatsStrip() {
  return (
    <div className="x-stats">
      {stats.map((s) => (
        <div className="x-stat reveal" key={s.label}>
          <div className="x-statn num"><CountUp to={s.to} prefix={s.prefix} suffix={s.suffix} /></div>
          <p>{s.label}</p>
        </div>
      ))}
    </div>
  );
}
