/** Up to two letters for an avatar or company tile: "Aruna Medicals" is AM, "Priya" is P. */
export const initials = (name: string): string =>
  name
    .split(/[\s@.]+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((w) => [...w][0]?.toUpperCase() ?? "")
    .join("");
