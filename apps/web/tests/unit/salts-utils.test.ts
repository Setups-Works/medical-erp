import { describe, expect, it } from "vitest";
import { compositionForm, saltForm } from "@marunthagam/validation";
import { emptyLine, formToCompositionRequest } from "@/features/catalog/utils";

const line = (saltId: string, strength: string, unit = "MG") => ({ saltId, saltName: saltId, strength, unit });

describe("salt and composition forms (same rules as the API)", () => {
  it("needs a salt name of 1–150 characters", () => {
    expect(saltForm.safeParse({ name: "  " }).success).toBe(false);
    expect(saltForm.safeParse({ name: "x".repeat(151) }).success).toBe(false);
    expect(saltForm.safeParse({ name: "Paracetamol" }).success).toBe(true);
  });

  it("needs a picked salt, a strength above zero (up to 3 decimals) and a unit on every line", () => {
    expect(compositionForm.safeParse({ lines: [line("a", "650")] }).success).toBe(true);
    expect(compositionForm.safeParse({ lines: [line("a", "2.5")] }).success).toBe(true);
    expect(compositionForm.safeParse({ lines: [] }).success).toBe(false);
    expect(compositionForm.safeParse({ lines: [{ ...emptyLine }] }).success).toBe(false);
    expect(compositionForm.safeParse({ lines: [line("", "5")] }).error?.issues[0]?.message).toBe("Pick a salt from the list.");
    expect(compositionForm.safeParse({ lines: [line("a", "0")] }).error?.issues[0]?.message).toBe("Strength must be more than zero.");
    expect(compositionForm.safeParse({ lines: [line("a", "1.2345")] }).success).toBe(false);
    expect(compositionForm.safeParse({ lines: [line("a", "5", "")] }).success).toBe(false);
  });

  it("allows up to 10 salts and each salt once", () => {
    const ten = Array.from({ length: 10 }, (_, i) => line(`s${i}`, "1"));
    expect(compositionForm.safeParse({ lines: ten }).success).toBe(true);
    expect(compositionForm.safeParse({ lines: [...ten, line("s10", "1")] }).success).toBe(false);
    expect(compositionForm.safeParse({ lines: [line("a", "1"), line("a", "2")] }).error?.issues[0]?.message).toBe("Each salt can appear once.");
  });

  it("sends strengths as numbers and the unit code", () => {
    expect(formToCompositionRequest({ lines: [line("a", "650"), line("b", "2.5", "G")] })).toEqual({
      lines: [
        { saltId: "a", strength: 650, unit: "MG" },
        { saltId: "b", strength: 2.5, unit: "G" },
      ],
    });
  });
});
