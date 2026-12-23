export const EVENT_LABEL: Record<string, string> = {
  NEW_DEVICE: "Sign-in from a new device",
  NEW_NETWORK: "Sign-in from a new network",
  STEP_UP_ASKED: "Passkey asked for",
  STEP_UP_PASSED: "Passkey check passed",
  STEP_UP_FAILED: "Passkey check failed",
  PASSKEY_ADDED: "Passkey added",
  PASSKEY_REMOVED: "Passkey removed",
  SESSION_ENDED: "Session signed out",
};
export const EVENT_TINT: Record<string, "amber" | "red" | "green" | "slate"> = { NEW_DEVICE: "amber", NEW_NETWORK: "amber", STEP_UP_ASKED: "slate", STEP_UP_PASSED: "green", STEP_UP_FAILED: "red", PASSKEY_ADDED: "green", PASSKEY_REMOVED: "amber", SESSION_ENDED: "slate" };
export const LEVEL_TEXT: Record<string, string> = { GOOD: "Good", FAIR: "Fair", POOR: "Needs attention" };
export const LEVEL_TINT: Record<string, "green" | "amber" | "red"> = { GOOD: "green", FAIR: "amber", POOR: "red" };
