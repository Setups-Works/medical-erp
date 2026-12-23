import { describe, expect, it } from "vitest";
import { passphraseProblem } from "@/features/desktop/backup";
import { offlineLicenseState } from "@/lib/offlineLicense";

const at = (s: string) => Date.parse(s);
const claims = { tid: "t", plan: "p", edition: "RETAIL", validFrom: "2026-01-01", validUntil: "2026-12-01", graceUntil: "2026-12-15", exp: at("2026-12-10T00:00:00Z") / 1000 };

describe("offline licence (LIC-07)", () => {
  it("allows billing inside the certificate's lifetime and grace days", () => {
    expect(offlineLicenseState(claims, null, at("2026-12-09T10:00:00Z"))).toBe("OK");
  });
  it("restricts when stale, ended or the clock was set back", () => {
    expect(offlineLicenseState(claims, null, at("2026-12-11T10:00:00Z"))).toBe("STALE");
    expect(offlineLicenseState(claims, null, at("2026-12-16T10:00:00Z"))).toBe("ENDED");
    expect(offlineLicenseState(claims, at("2026-12-09T10:00:00Z"), at("2026-12-01T10:00:00Z"))).toBe("CLOCK");
  });
  it("leaves an unreadable certificate to the server", () => {
    expect(offlineLicenseState(null, null, at("2027-01-01T00:00:00Z"))).toBe("OK");
  });
});

describe("backup passphrase (DSK-06)", () => {
  it("needs length and a matching second entry", () => {
    expect(passphraseProblem("short", "short")).not.toBeNull();
    expect(passphraseProblem("long enough one", "different one!!")).toBe("The two don't match.");
    expect(passphraseProblem("long enough one", "long enough one")).toBeNull();
  });
});
