import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** The card machine on a counter bill (ADM-02) on the MSW mocks: chosen beside the bill and in the split payment. Fake data only. */
test("a card payment names the machine that took it", async ({ page }) => {
  await signUpThroughForm(page);
  await page.evaluate(() => sessionStorage.setItem("meno.mock.machines", "sample"));
  await page.goto("/sales/pos/");
  const bill = async () => {
    await page.getByTestId("pos-search").fill("acme");
    await page.getByTestId("pos-result").first().click();
    await expect(page.getByTestId("pos-line")).toHaveCount(1);
  };
  await bill();
  await expect(page.getByTestId("card-machine")).toHaveCount(0);
  await page.getByTestId("pos-mode-CARD").click();
  await page.getByTestId("card-machine").click();
  await page.getByRole("option", { name: "Back counter" }).click();
  let sent = page.waitForRequest((r) => r.url().endsWith("/pos/bills") && r.method() === "POST");
  await page.getByTestId("pos-pay").click();
  expect((await sent).postDataJSON().payments).toEqual([expect.objectContaining({ tender: "CARD", terminalId: "terminal-2" })]);
  await expect(page.getByRole("dialog")).toContainText("INV/26-27/");
  await page.keyboard.press("Escape");

  await bill();
  await page.getByTestId("pos-split").click();
  const split = page.getByRole("dialog");
  await split.getByTestId("pos-pay-CARD").fill("12");
  await split.getByTestId("card-machine").click();
  await page.getByRole("option", { name: "Front desk" }).click();
  await split.getByTestId("pos-pay-CASH").fill("100");
  sent = page.waitForRequest((r) => r.url().endsWith("/pos/bills") && r.method() === "POST");
  await split.getByTestId("pos-save-bill").click();
  const payments = (await sent).postDataJSON().payments as { tender: string; terminalId?: string }[];
  expect(payments.find((p) => p.tender === "CARD")?.terminalId).toBe("terminal-1");
  expect(payments.find((p) => p.tender === "CASH")?.terminalId).toBeUndefined();
});
