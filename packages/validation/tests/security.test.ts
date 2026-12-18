import { describe, expect, it } from "vitest";
import { certinReport, checkEdit, findingCreate, findingEditChecked, reviewCreate, ruleEdit, settingEdit } from "../src/security";

const finding = { source: "VAPT", severity: "HIGH", title: "Reflected XSS in search", detail: "", reference: "", foundOn: "2026-12-01" };

describe("security schemas", () => {
  it("needs a source, a severity, a title of 3 to 160 characters and a date", () => {
    expect(findingCreate.safeParse(finding).success).toBe(true);
    expect(findingCreate.safeParse({ ...finding, source: "" }).error?.issues[0]?.message).toBe("Choose where it came from.");
    expect(findingCreate.safeParse({ ...finding, severity: "" }).error?.issues[0]?.message).toBe("Choose a severity.");
    expect(findingCreate.safeParse({ ...finding, title: "ab" }).error?.issues[0]?.message).toBe("Use 3 to 160 characters.");
    expect(findingCreate.safeParse({ ...finding, title: "x".repeat(161) }).success).toBe(false);
    expect(findingCreate.safeParse({ ...finding, foundOn: "" }).error?.issues[0]?.message).toBe("Pick the date it was found.");
  });

  it("asks for a reason of 10 characters when a risk is accepted", () => {
    const edit = { severity: "HIGH", title: "Reflected XSS", detail: "", reference: "", status: "ACCEPTED_RISK" };
    expect(findingEditChecked.safeParse(edit).error?.issues[0]?.message).toBe("Say why the risk is accepted (at least 10 characters).");
    expect(findingEditChecked.safeParse({ ...edit, detail: "behind the VPN" }).success).toBe(true);
    expect(findingEditChecked.safeParse({ ...edit, status: "FIXED" }).success).toBe(true);
  });

  it("needs a CERT-In reference of 1 to 100 characters", () => {
    expect(certinReport.safeParse({ reportedOn: "", reportedTime: "", reference: " " }).error?.issues[0]?.message).toBe("Enter the CERT-In reference.");
    expect(certinReport.safeParse({ reportedOn: "", reportedTime: "14:30", reference: "CIVN-1" }).success).toBe(true);
    expect(certinReport.safeParse({ reportedOn: "", reportedTime: "", reference: "x".repeat(101) }).success).toBe(false);
  });

  it("takes a time as empty or HH:mm", () => {
    expect(certinReport.safeParse({ reportedOn: "", reportedTime: "25:00", reference: "A" }).error?.issues[0]?.message).toBe("Use a time like 14:30.");
    expect(certinReport.safeParse({ reportedOn: "", reportedTime: "09:05", reference: "A" }).success).toBe(true);
  });

  it("needs a note when a chapter fails", () => {
    expect(checkEdit.safeParse({ result: "FAIL", note: "" }).error?.issues[0]?.message).toBe("Say what failed.");
    expect(checkEdit.safeParse({ result: "FAIL", note: "No lockout" }).success).toBe(true);
    expect(checkEdit.safeParse({ result: "PASS", note: "" }).success).toBe(true);
  });

  it("limits a release label, a rule and a setting", () => {
    expect(reviewCreate.safeParse({ releaseLabel: "1.4.0" }).success).toBe(true);
    expect(reviewCreate.safeParse({ releaseLabel: "bad label!" }).success).toBe(false);
    expect(reviewCreate.safeParse({ releaseLabel: "" }).error?.issues[0]?.message).toBe("Enter the release.");
    expect(ruleEdit.safeParse({ enabled: true, threshold: "0", windowMinutes: "10" }).error?.issues[0]?.message).toBe("Use 1 to 100000.");
    expect(ruleEdit.safeParse({ enabled: true, threshold: "5", windowMinutes: "10081" }).success).toBe(false);
    expect(ruleEdit.parse({ enabled: false, threshold: "5", windowMinutes: "10" })).toEqual({ enabled: false, threshold: 5, windowMinutes: 10 });
    expect(settingEdit.safeParse({ value: "0" }).error?.issues[0]?.message).toBe("Use a number from 1 to 3650.");
    expect(settingEdit.safeParse({ value: "3651" }).success).toBe(false);
    expect(settingEdit.parse({ value: "180" })).toEqual({ value: 180 });
  });
});
