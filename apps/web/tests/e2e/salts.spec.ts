import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Generic / salt master happy path (CAT-15) on the MSW mocks: the owner adds two salts, meets "already in the list" for
 * the same name in another case, builds a composition and is told the same one can't be stored twice, then makes the
 * composition inactive. Synthetic names.
 */
test.describe("generic / salt master", () => {
  test("owner adds salts and a composition once", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/salts/");
    await expect(page.getByRole("heading", { name: "Generic / salt master" })).toBeVisible();

    const salts = page.getByTestId("salts");
    const addSalt = async (name: string) => {
      await page.getByTestId("add-menu").click();
      await page.getByTestId("add-salt").click();
      const form = page.getByTestId("salt-form");
      await form.getByLabel("Salt name").fill(name);
      await form.getByRole("button", { name: "Save" }).click();
    };
    for (const name of ["Paracetamol", "Caffeine"]) {
      await addSalt(name);
      await expect(salts.getByTestId("salt-list").getByText(name, { exact: true })).toBeVisible();
    }
    await addSalt("PARACETAMOL");
    await expect(page.getByText("This salt is already in the list.")).toBeVisible();
    await page.keyboard.press("Escape");

    const compositions = page.getByTestId("compositions");
    const add = async (first: [string, string], second?: [string, string]) => {
      await page.getByTestId("add-menu").click();
      await page.getByTestId("add-composition").click();
      const form = page.getByTestId("composition-form");
      await form.getByRole("combobox", { name: "Salt 1", exact: true }).fill(first[0]);
      await form.getByRole("option", { name: first[0], exact: true }).click();
      await form.getByLabel("Strength").first().fill(first[1]);
      await form.getByRole("combobox", { name: "Unit" }).first().click();
      await page.getByRole("option", { name: "mg", exact: true }).click();
      if (second) {
        await form.getByRole("button", { name: "Add another salt" }).click();
        await form.getByRole("combobox", { name: "Salt 2", exact: true }).fill(second[0]);
        await form.getByRole("option", { name: second[0], exact: true }).click();
        await form.getByLabel("Strength").nth(1).fill(second[1]);
        await form.getByRole("combobox", { name: "Unit" }).nth(1).click();
        await page.getByRole("option", { name: "mg", exact: true }).click();
      }
      await form.getByRole("button", { name: "Save" }).click();
    };

    await add(["Paracetamol", "650"], ["Caffeine", "50"]);
    await expect(compositions.getByTestId("composition-list").getByText("Caffeine 50 mg + Paracetamol 650 mg")).toBeVisible();

    // The same salts and strengths typed in the other order are refused.
    await add(["Caffeine", "50.0"], ["Paracetamol", "650"]);
    await expect(page.getByText("This composition is already in the list.")).toBeVisible();
    await page.keyboard.press("Escape");

    await compositions.getByRole("button", { name: "Make inactive" }).click();
    await expect(compositions.getByText("Caffeine 50 mg + Paracetamol 650 mg")).toBeHidden();
    await page.getByRole("radio", { name: "All" }).click();
    await expect(compositions.getByText("Inactive", { exact: true })).toBeVisible();
  });
});
