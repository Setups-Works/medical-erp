/** "Billing operator, Pharmacist" from the codes of a person's roles. Only to read: what somebody may do comes from permissions. */
export const roleWords = (roles: readonly string[] | undefined) =>
  (roles ?? [])
    .map((r) => r.replaceAll("_", " ").trim().toLowerCase())
    .filter(Boolean)
    .map((r) => r[0]!.toUpperCase() + r.slice(1))
    .join(", ");
