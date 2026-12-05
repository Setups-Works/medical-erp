import { describe, expect, it } from "vitest";
import { checkImportFile, MAX_IMPORT_UPLOAD_BYTES } from "../src/imports";

describe("import workbook file validation", () => {
  it("accepts a non-empty .xlsx file under 5 MB", () => {
    const file = new File([new Uint8Array([0x50, 0x4b, 0x03, 0x04])], "items.xlsx", {
      type: "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    });
    expect(checkImportFile(file)).toBeNull();
  });

  it("rejects missing, non-xlsx, empty, and oversized files", () => {
    expect(checkImportFile(null)).toContain("Choose an .xlsx");
    expect(checkImportFile(new File(["a,b"], "items.csv"))).toContain(".xlsx");
    expect(checkImportFile(new File([], "empty.xlsx"))).toContain("empty");
    const big = new File([new Uint8Array(MAX_IMPORT_UPLOAD_BYTES + 1)], "huge.xlsx");
    expect(checkImportFile(big)).toContain("5 MB");
  });
});
