import { describe, expect, it } from "vitest";
import { imageProblem, photoBatchProblem } from "@/features/catalog/imageUtils";

const png = { name: "front.png", type: "image/png", size: 1000 };
const MAX = 1_048_576;

describe("imageProblem (same limits as the API; it checks the bytes again)", () => {
  it("accepts JPEG and PNG within the size", () => {
    expect(imageProblem(png, MAX)).toBeNull();
    expect(imageProblem({ name: "a.jpg", type: "image/jpeg", size: MAX }, MAX)).toBeNull();
  });
  it("refuses other types, empty files and files over the size, naming the file", () => {
    expect(imageProblem({ name: "a.gif", type: "image/gif", size: 10 }, MAX)).toBe("a.gif isn't a JPEG or PNG photo.");
    expect(imageProblem({ name: "a.pdf", type: "application/pdf", size: 10 }, MAX)).toBe("a.pdf isn't a JPEG or PNG photo.");
    expect(imageProblem({ ...png, size: 0 }, MAX)).toBe("front.png is empty.");
    expect(imageProblem({ ...png, size: MAX + 1 }, MAX)).toBe("front.png is larger than 1 MB.");
  });
});

describe("photoBatchProblem", () => {
  it("counts the photos already there against the limit", () => {
    expect(photoBatchProblem([png, png], 3, 5, MAX)).toBeNull();
    expect(photoBatchProblem([png, png, png], 3, 5, MAX)).toBe("A medicine can have up to 5 photos.");
  });
  it("reports the first bad file", () => {
    expect(photoBatchProblem([png, { name: "x.bmp", type: "image/bmp", size: 5 }], 0, 5, MAX)).toBe("x.bmp isn't a JPEG or PNG photo.");
  });
  it("allows nothing when the limits are unknown (zero)", () => {
    expect(photoBatchProblem([png], 0, 0, 0)).toBe("A medicine can have up to 0 photos.");
  });
});
