import { describe, expect, it } from "vitest";
import { numberSeriesForm } from "@marunthagam/validation";
import { emptyNumberSeriesForm, formToNewSeriesRequest, formToSeriesUpdateRequest, fyShort, lengthText, seriesLength, seriesPreview, seriesToForm } from "@/features/admin/utils";

describe("number series preview", () => {
  it("prints the year as yy-yy", () => {
    expect(fyShort("2026-27")).toBe("26-27");
    expect(fyShort("2099-00")).toBe("99-00");
    expect(fyShort(undefined)).toBe("");
  });

  it("builds PREFIX/yy-yy/000001 from the parts", () => {
    expect(seriesPreview({ prefix: "am", fyLabel: "2026-27", padding: 6, nextValue: 1 })).toBe("AM/26-27/000001");
    expect(seriesPreview({ prefix: " INV/B ", fyLabel: "2026-27", padding: 4, nextValue: 123 })).toBe("INV/B/26-27/0123");
  });

  it("is empty until prefix, year, digits and number make a number", () => {
    expect(seriesPreview({ prefix: "", fyLabel: "2026-27", padding: 6, nextValue: 1 })).toBeNull();
    expect(seriesPreview({ prefix: "AM", fyLabel: undefined, padding: 6, nextValue: 1 })).toBeNull();
    expect(seriesPreview({ prefix: "AM", fyLabel: "2026-27", padding: Number.NaN, nextValue: 1 })).toBeNull();
    expect(seriesPreview({ prefix: "AM", fyLabel: "2026-27", padding: 6, nextValue: 0 })).toBeNull();
  });
});

describe("number series length counter", () => {
  it("counts prefix, the /yy-yy/ and the digits", () => {
    expect(seriesLength("AM", 6)).toBe(15);
    expect(seriesLength(" AM ", 6)).toBe(15);
    expect(seriesLength("", Number.NaN)).toBe(7);
  });

  it("agrees with the printed number", () => {
    const printed = seriesPreview({ prefix: "ABCD", fyLabel: "2026-27", padding: 5, nextValue: 1 });
    expect(printed?.length).toBe(seriesLength("ABCD", 5));
  });

  it("words the counter", () => {
    expect(lengthText(13)).toBe("13 of 16 characters");
    expect(lengthText(13, 20)).toBe("13 of 20 characters");
  });
});

describe("number series form mapping", () => {
  const series = { id: "s1", branchId: "b1", docType: "INV", fyId: "f1", prefix: "AM", padding: 6, nextValue: 5, active: false, version: 2 };

  it("maps a series to the form and back to the PUT body", () => {
    const form = seriesToForm(series);
    expect(form).toEqual({ branchId: "b1", docType: "INV", fyId: "f1", prefix: "AM", padding: 6, nextValue: 5, active: false });
    expect(formToSeriesUpdateRequest({ ...form, prefix: " am2 " })).toEqual({ prefix: "AM2", padding: 6, nextValue: 5, active: false });
  });

  it("sends the form's next number as the start number when adding", () => {
    expect(formToNewSeriesRequest({ branchId: "b1", docType: "INV", fyId: "f1", prefix: " am ", padding: 6, nextValue: 10 })).toEqual({ branchId: "b1", docType: "INV", fyId: "f1", prefix: "AM", padding: 6, startValue: 10 });
  });

  it("starts empty and invalid so nothing is chosen for the person", () => {
    expect(numberSeriesForm.safeParse(emptyNumberSeriesForm).success).toBe(false);
    expect(numberSeriesForm.safeParse({ ...emptyNumberSeriesForm, branchId: "b", docType: "INV", fyId: "f", prefix: "AM" }).success).toBe(true);
  });
});
