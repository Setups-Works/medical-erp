import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Integrations (INT-01, INT-07, INT-08, INT-09, INT-13, INT-14) on the MSW mocks. Fake data only. */
test.describe("integrations: hospital, prescriptions, GST provider", () => {
  test("connects a GST provider with checks and shows a failed test", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/integrations/");
    await page.getByTestId("gsp-save").click();
    await expect(page.getByTestId("integration-gsp")).toContainText("Give a public https address.");
    await page.getByTestId("gsp-einvoiceUrl").fill("https://gsp.example.test/einvoice");
    await page.getByTestId("gsp-authHeader").fill("X-Api-Key");
    await page.getByTestId("gsp-key").fill("test-key");
    await page.getByTestId("gsp-save").click();
    await expect(page.getByTestId("integration-gsp")).toContainText("Connected");
    await page.getByTestId("gsp-test").click();
    await expect(page.getByTestId("integration-gsp")).toContainText("refused the key");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });

  test("admits, raises an indent, discharges and claims", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/integrations/hospital/");
    await page.getByRole("tab", { name: "Payers" }).click();
    await page.getByTestId("payer-new").click();
    await page.getByTestId("payer-name").fill("Test TPA");
    await page.getByRole("combobox", { name: "Kind" }).click();
    await page.getByRole("option", { name: /Third party/ }).click();
    await page.getByTestId("payer-copay").fill("10");
    await page.getByTestId("payer-save").click();
    await expect(page.getByText("Test TPA")).toBeVisible();
    await page.getByRole("tab", { name: "Admissions" }).click();
    await page.getByTestId("admit-open").click();
    await page.getByTestId("admit-save").click();
    await expect(page.getByTestId("admit-form")).toContainText("Enter the ward.");
    const branch = page.getByRole("combobox", { name: "Branch" });
    if ((await branch.textContent())?.includes("Choose")) {
      await branch.click();
      await page.getByRole("option").first().click();
    }
    await page.getByTestId("admit-ipNo").fill("IP-7");
    await page.getByTestId("admit-name").fill("Test Patient");
    await page.getByTestId("admit-ward").fill("W2");
    await page.getByRole("combobox", { name: "Payer" }).click();
    await page.getByRole("option", { name: /Test TPA/ }).click();
    await page.getByTestId("admit-save").click();
    await expect(page.getByTestId("admission")).toContainText("IP-7");
    await page.getByTestId("indent-ref").fill("IND-1");
    await page.getByTestId("indent-item-0").fill("Paracetamol 500");
    await page.getByTestId("indent-qty-0").fill("0");
    await page.getByTestId("indent-raise").click();
    await expect(page.getByTestId("admission")).toContainText("Enter a quantity above 0.");
    await page.getByTestId("indent-qty-0").fill("5");
    await page.getByTestId("indent-raise").click();
    await expect(page.getByTestId("indent-IND-1")).toContainText("Paracetamol 500");
    await page.getByTestId("discharge").click();
    await page.getByTestId("confirm-action").click();
    await page.getByTestId("claim-start").click();
    await page.getByRole("tab", { name: "Claims" }).click();
    await page.getByRole("button", { name: "Mark submitted" }).click();
    await expect(page.getByTestId("claim-IP-7")).toContainText("SUBMITTED");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });

  test("turns a received prescription down with a reason", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/integrations/prescriptions/");
    await expect(page.getByTestId("rx-RX-1")).toContainText("Paracetamol 500");
    await page.getByTestId("rx-reason").fill("Doctor could not be confirmed");
    await page.getByRole("button", { name: "Turn down" }).click();
    await expect(page.getByTestId("rx-RX-1")).toHaveCount(0);
  });
});
