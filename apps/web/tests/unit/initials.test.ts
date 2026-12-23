import { describe, expect, it } from "vitest";
import { initials } from "@/components/layout/initials";

describe("initials", () => {
  it("takes the first letters of the first two words", () => {
    expect(initials("Aruna Medicals")).toBe("AM");
    expect(initials("sri balaji pharmacy")).toBe("SB");
  });
  it("copes with one word, an email and nothing", () => {
    expect(initials("Priya")).toBe("P");
    expect(initials("owner@e2e.test")).toBe("OE");
    expect(initials("  ")).toBe("");
  });
});
