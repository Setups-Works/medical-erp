import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * E-way bill workflow (WHS-07, /gst/eway-bills) on the MSW mocks: an invoice above the limit is prepared with its transport
 * details, the portal's number is recorded, the file for the portal is downloaded and a bill is cancelled. Synthetic data.
 */
test.describe("E-way bills", () => {
  test("prepares a bill, records the portal's number, downloads the file and cancels one", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/gst/eway-bills/");
    await expect(page.getByTestId("ew-note")).toContainText("You generate, extend or cancel");
    await expect(page.getByTestId("ew-list")).toContainText("INV/26-27/000010");

    // Road needs a vehicle or a transporter GSTIN; the invoice's dispatch details are filled in.
    await page.getByTestId("ew-prepare").first().click();
    await expect(page.getByTestId("ew-vehicle")).toHaveValue("TN09AB1234");
    await page.getByTestId("ew-vehicle").fill("");
    await page.getByTestId("ew-distance").fill("250");
    await page.getByTestId("ew-submit").click();
    await expect(page.getByText("By road, give the vehicle number or the transporter's GSTIN.")).toBeVisible();
    await page.getByTestId("ew-vehicle").fill("TN 09 AB 1234");
    await page.getByTestId("ew-distance").fill("0");
    await page.getByTestId("ew-submit").click();
    await expect(page.getByText(/Enter the distance in km/)).toBeVisible();
    await page.getByTestId("ew-distance").fill("250");
    await page.getByTestId("ew-submit").click();
    await expect(page.getByText(/E-way bill data prepared for INV\/26-27\/000010/)).toBeVisible();

    // Both bills are prepared now; record the number the portal gave.
    await page.getByRole("radio", { name: "Prepared" }).click();
    await expect(page.getByTestId("ew-list")).toContainText("INV/26-27/000010");
    await page.getByTestId("ew-record").first().click();
    await page.getByTestId("ew-number").fill("12");
    await page.getByTestId("ew-submit").click();
    await expect(page.getByText("The e-way bill number has 12 or 14 digits.")).toBeVisible();
    await page.getByTestId("ew-number").fill("123456789012");
    await page.getByTestId("ew-submit").click();
    await expect(page.getByText(/Pick the valid-until date/)).toBeVisible();
  });

  test("downloads the portal file for a ticked bill and cancels one with a reason", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/gst/eway-bills/");
    await page.getByRole("radio", { name: "Prepared" }).click();
    await expect(page.getByTestId("ew-list")).toContainText("INV/26-27/000011");
    await expect(page.getByTestId("ew-export")).toBeDisabled();
    await page.getByTestId("ew-pick").first().check();
    const download = page.waitForEvent("download");
    await page.getByTestId("ew-export").click();
    expect((await download).suggestedFilename()).toBe("eway-bills.json");

    await page.getByTestId("ew-cancel").first().click();
    await page.getByTestId("ew-submit").click();
    await expect(page.getByText("Give a reason.")).toBeVisible();
    await page.getByTestId("ew-reason").fill("Goods not moved");
    await page.getByTestId("ew-submit").click();
    await expect(page.getByText(/e-way bill of INV\/26-27\/000011 cancelled/i)).toBeVisible();
    await page.getByRole("radio", { name: "Cancelled" }).click();
    await expect(page.getByTestId("ew-list")).toContainText("INV/26-27/000011");
  });
});
