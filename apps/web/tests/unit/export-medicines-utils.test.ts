import { describe, expect, it } from "vitest";
import { ApiError } from "@marunthagam/api-client";
import { EXPORT_COLUMNS, exportMessage, fileNameFromDisposition, filterChoices } from "@/features/catalog/utils";

const problem = (status: number, code: string, extra: Record<string, unknown> = {}) => new ApiError(status, { status, code, title: "Error", ...extra });

describe("fileNameFromDisposition", () => {
  it("reads the quoted name", () => {
    expect(fileNameFromDisposition('attachment; filename="medicines-20261203.csv"')).toBe("medicines-20261203.csv");
  });
  it("reads an unquoted name", () => {
    expect(fileNameFromDisposition("attachment; filename=medicines-20261203.csv")).toBe("medicines-20261203.csv");
  });
  it("prefers the encoded filename*", () => {
    expect(fileNameFromDisposition("attachment; filename=\"x.csv\"; filename*=UTF-8''medicines%20list.csv")).toBe("medicines list.csv");
  });
  it("drops any folder part", () => {
    expect(fileNameFromDisposition('attachment; filename="../../etc/medicines.csv"')).toBe("medicines.csv");
  });
  it("falls back when there is no header or no name", () => {
    expect(fileNameFromDisposition(null)).toBe("medicines.csv");
    expect(fileNameFromDisposition("attachment")).toBe("medicines.csv");
    expect(fileNameFromDisposition('attachment; filename=""')).toBe("medicines.csv");
  });
});

describe("exportMessage", () => {
  it("tells the user to narrow the filters when the file is too large", () => {
    expect(exportMessage(problem(422, "CATALOG_EXPORT_TOO_LARGE"))).toMatch(/narrow the filters/i);
  });
  it("says permission for a 403", () => {
    expect(exportMessage(problem(403, "COMMON_PERMISSION_DENIED"))).toMatch(/permission/);
  });
  it("shows the API's own words for a 400", () => {
    expect(exportMessage(problem(400, "CATALOG_SEARCH_TOO_SHORT", { detail: "Type at least 2 letters to search." }))).toBe("Type at least 2 letters to search.");
  });
  it("uses the friendly fallback for anything else", () => {
    expect(exportMessage(new Error("boom"))).toBe("Couldn’t download the medicine list.");
    expect(exportMessage(problem(500, "HTTP_500"))).toMatch(/Something went wrong/);
  });
});

describe("export columns and filter choices", () => {
  it("lists the import's 14 columns", () => {
    expect(EXPORT_COLUMNS).toHaveLength(14);
    expect(EXPORT_COLUMNS[0]).toBe("Medicine name");
  });
  it("starts with All and ends the schedules with Not set yet", () => {
    const c = filterChoices({ manufacturers: [{ id: "m1", name: "Acme" }], dosageForms: ["Tablet"], schedules: [{ code: "H", label: "Schedule H" }] });
    expect(c.manufacturers.map((o) => o.label)).toEqual(["All", "Acme"]);
    expect(c.forms.map((o) => o.value)).toEqual(["ANY", "Tablet"]);
    expect(c.schedules.at(-1)?.label).toBe("Not set yet");
    expect(filterChoices(undefined).forms).toHaveLength(1);
  });
});
