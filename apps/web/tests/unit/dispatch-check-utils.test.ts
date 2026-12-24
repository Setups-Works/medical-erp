import { describe, expect, it } from "vitest";
import { ApiError } from "@marunthagam/api-client";
import { checkErrorMessage, outcomeView } from "@/features/dispatch-check/utils";

describe("dispatch check utils", () => {
  it("labels every outcome and shows an unknown one as sent", () => {
    expect(outcomeView("MATCH")).toEqual({ label: "Matches", tint: "green" });
    expect(outcomeView("SHORT").label).toBe("Short");
    expect(outcomeView("OVER").tint).toBe("red");
    expect(outcomeView("UNEXPECTED").label).toBe("Not on challan");
    expect(outcomeView("UNEXPECTED", "note").label).toBe("Not on note");
    expect(outcomeView("ODD").label).toBe("ODD");
    expect(outcomeView(undefined).label).toBe("Unknown");
  });

  it("shows the API's own sentence, the fallback for anything else", () => {
    expect(checkErrorMessage(new ApiError(422, { code: "SALES_DISPATCH_CHECK_MISMATCH", detail: "Fix the shortages." }), "x")).toBe("Fix the shortages.");
    expect(checkErrorMessage(new Error("boom"), "Couldn't save this scan.")).toBe("Couldn't save this scan.");
  });
});
