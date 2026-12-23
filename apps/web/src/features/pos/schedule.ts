/** The badge colour of a drug schedule (display only: what a schedule requires comes from the API). */
export function scheduleTint(schedule: string): "blue" | "violet" | "red" | "slate" {
  const code = schedule.trim().toUpperCase();
  if (code === "H") return "blue";
  if (code === "H1") return "violet";
  if (code === "X" || code === "NDPS") return "red";
  return "slate";
}
