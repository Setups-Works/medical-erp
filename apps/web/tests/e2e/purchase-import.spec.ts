import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Purchase import mapping wizard (/purchase/import, PUR-04, Hub #512) on the MSW mocks. Runs on counter-pc and phone. */
const BILL = ["Item Code,Product,Batch No,Exp Date,Qty,PTR,MRP", 'ANA-1,"Para, 650",B1,12/27,10,20.50,30', "ANA-2,Unknown Item,B2,2027,0,x,40"].join("\n");

async function chooseSupplierAndFile(page: Page, content = BILL, name = "bill.csv") {
  await page.getByTestId("import-supplier-picker-results").getByRole("button").first().click();
  await page.getByTestId("import-file").setInputFiles({ name, mimeType: name.endsWith(".pdf") ? "application/pdf" : "text/csv", buffer: Buffer.from(content) });
}

test.describe("purchase import mapping wizard", () => {
  test("maps columns and item codes, flags bad lines, and remembers them for the supplier", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/import/");
    await expect(page.getByRole("heading", { level: 1, name: "Purchase import" })).toBeVisible();
    await expect(page.getByTestId("import-next")).toBeDisabled();

    await chooseSupplierAndFile(page);
    await page.getByTestId("import-next").click();
    // Distributor headers are guessed; nothing required is missing.
    await expect(page.getByTestId("import-columns-step")).toContainText("Batch No");
    await expect(page.getByTestId("import-missing")).toHaveCount(0);
    await page.getByTestId("import-next").click();

    await expect(page.getByTestId("import-unmatched")).toContainText("2 of 2");
    await page.getByTestId("import-code-0-search").fill("para");
    await page.getByTestId("import-code-0-results").getByRole("button").first().click();
    await expect(page.getByTestId("import-unmatched")).toContainText("1 of 2");
    await page.getByTestId("import-next").click();

    const lines = page.getByTestId("import-line");
    await expect(lines).toHaveCount(2);
    await expect(lines.nth(0)).not.toContainText("No medicine matched");
    await expect(lines.nth(1)).toContainText("Expiry isn't MM/YY or MM/YYYY");
    await expect(lines.nth(1)).toContainText("No medicine matched");

    // The next bill from the same supplier matches on its own.
    await page.getByRole("button", { name: "Read another file" }).click();
    await page.getByTestId("import-file").setInputFiles({ name: "next.csv", mimeType: "text/csv", buffer: Buffer.from(BILL) });
    await page.getByTestId("import-next").click();
    await page.getByTestId("import-next").click();
    await expect(page.getByTestId("import-unmatched")).toContainText("1 of 2");
  });

  test("a file that isn't CSV is refused, and masters imports are one link away", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/import/");
    await chooseSupplierAndFile(page, "x", "bill.xlsx");
    await expect(page.getByTestId("import-file-error")).toContainText("Choose a CSV, a PDF or a photo");
    await page.getByTestId("purchase-import-centre-link").click();
    await expect(page).toHaveURL(/\/admin\/imports\/$/);
  });

  test("reads the table out of a PDF bill that has real text", async ({ page }) => {
    // A one-page PDF drawn by hand: three columns per line, made-up values.
    const lines: [number, number, string][] = [[40, 700, "Product"], [200, 700, "Batch"], [300, 700, "Qty"], [400, 700, "Rate"], [480, 700, "MRP"], [40, 680, "Para 650"], [200, 680, "B1"], [300, 680, "10"], [400, 680, "20.50"], [480, 680, "30"]];
    const stream = lines.map(([x, y, t]) => `BT /F1 10 Tf ${x} ${y} Td (${t}) Tj ET`).join("\n");
    const pdf = `%PDF-1.4\n1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj\n2 0 obj<</Type/Pages/Kids[3 0 R]/Count 1>>endobj\n3 0 obj<</Type/Page/Parent 2 0 R/MediaBox[0 0 612 792]/Contents 4 0 R/Resources<</Font<</F1 5 0 R>>>>>>endobj\n4 0 obj<</Length ${stream.length}>>stream\n${stream}\nendstream endobj\n5 0 obj<</Type/Font/Subtype/Type1/BaseFont/Helvetica>>endobj\ntrailer<</Root 1 0 R/Size 6>>\n%%EOF`;
    await signUpThroughForm(page);
    await page.goto("/purchase/import/");
    await chooseSupplierAndFile(page, pdf, "bill.pdf");
    await expect(page.getByText("bill.pdf: 1 lines")).toBeVisible();
    await page.getByTestId("import-next").click();
    await expect(page.getByTestId("import-columns-step")).toContainText("Batch");
  });

  test("reads a photo of a bill with the text recognition engine", async ({ page }) => {
    test.setTimeout(120_000);
    await signUpThroughForm(page);
    await page.goto("/purchase/import/");
    await page.getByTestId("import-supplier-picker-results").getByRole("button").first().click();
    // Draw a bill with big plain text on a canvas in the page, then hand it over as a PNG file.
    const png = await page.evaluate(() => {
      const c = document.createElement("canvas");
      c.width = 1400;
      c.height = 360;
      const g = c.getContext("2d")!;
      g.fillStyle = "#fff";
      g.fillRect(0, 0, c.width, c.height);
      g.fillStyle = "#000";
      g.font = "40px Arial";
      const rows = [["Product", "Batch", "Qty", "Rate", "MRP"], ["Paracetamol", "B101", "10", "20.50", "30.00"], ["Cetirizine", "B202", "5", "8.00", "14.00"]];
      rows.forEach((r, y) => r.forEach((t, x) => g.fillText(t, 40 + x * 270, 80 + y * 90)));
      return c.toDataURL("image/png").split(",")[1];
    });
    await page.getByTestId("import-file").setInputFiles({ name: "bill.png", mimeType: "image/png", buffer: Buffer.from(png!, "base64") });
    await expect(page.getByText("bill.png: 2 lines")).toBeVisible({ timeout: 100_000 });
    await page.getByTestId("import-next").click();
    await expect(page.getByTestId("import-columns-step")).toContainText("Batch");
  });
});
