import { describe, expect, it } from "vitest";
import { answerAddress, readQuestion } from "@/features/auth/desktopPasskey";

const q = { kind: "get" as const, port: 50123, state: "s".repeat(32), options: { challenge: "x" } };
const hash = (v: unknown) => `#${Buffer.from(JSON.stringify(v)).toString("base64url")}`;

describe("a passkey question from the desktop app", () => {
  it("is read from the link and answered to this computer only", () => {
    expect(readQuestion(hash(q))).toEqual(q);
    const url = new URL(answerAddress(q, { signature: "abc" }));
    expect(url.origin).toBe("http://127.0.0.1:50123");
    expect(JSON.parse(Buffer.from(url.searchParams.get("answer")!, "base64url").toString())).toEqual({ signature: "abc" });
    expect(new URL(answerAddress(q, null)).searchParams.get("cancelled")).toBe("1");
  });
  it("is refused when anything is off", () => {
    for (const bad of [{ ...q, port: 80 }, { ...q, port: "50123@evil.test" }, { ...q, state: "short" }, { ...q, kind: "x" }, { ...q, options: null }, null]) expect(readQuestion(hash(bad))).toBeNull();
    for (const text of ["", "#", "#%%%"]) expect(readQuestion(text)).toBeNull();
  });
});
