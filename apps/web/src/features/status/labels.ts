/** Words for the status codes the API sends. The codes are the contract; this is only how they read on screen. */
export const OVERALL: Record<string, { label: string; tone: "green" | "amber" | "red" | "slate" }> = {
  OPERATIONAL: { label: "All systems working", tone: "green" },
  MAINTENANCE: { label: "Maintenance in progress", tone: "slate" },
  DEGRADED: { label: "Some things are slow or failing", tone: "amber" },
  OUTAGE: { label: "Service is down", tone: "red" },
};

export const PHASE: Record<string, string> = {
  INVESTIGATING: "Investigating",
  IDENTIFIED: "Cause found",
  MONITORING: "Monitoring the fix",
  RESOLVED: "Resolved",
  UPCOMING: "Scheduled",
  IN_PROGRESS: "In progress",
  COMPLETED: "Completed",
  CANCELLED: "Cancelled",
  SCHEDULED: "Scheduled",
};

export const IMPACT: Record<string, string> = { NONE: "No impact", MINOR: "Minor impact", MAJOR: "Major impact" };
export const KIND: Record<string, string> = { INCIDENT: "Incident", MAINTENANCE: "Planned maintenance" };
