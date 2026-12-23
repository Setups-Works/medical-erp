import { afterEach, describe, expect, it } from "vitest";
import { setDictionary, translate, translateProps } from "../src/i18n/translate";

const words = new Map([["save", "சேமி"], ["to", "வரை"], ["overdue", "தவணை கடந்தது"], ["you don't have it", "இல்லை"]]);
afterEach(() => setDictionary(null));

describe("translate", () => {
  it("leaves English alone without a dictionary", () => {
    const props = { children: "Save" };
    expect(translate("Save")).toBe("Save");
    expect(translateProps("button", props)).toBe(props);
  });
  it("matches whole phrases, whatever the case, spaces around and apostrophe", () => {
    setDictionary(words);
    expect(translate("Save")).toBe("சேமி");
    expect(translate(" save ")).toBe(" சேமி ");
    expect(translate("You don’t have it")).toBe("இல்லை");
    expect(translate("Save it")).toBe("Save it");
    expect(translate("To")).toBe("வரை");
    expect(translate("TO")).toBe("TO");
  });
  it("keeps the count after a label", () => {
    setDictionary(words);
    expect(translate("Overdue 12")).toBe("தவணை கடந்தது 12");
    expect(translate("Metformin 500")).toBe("Metformin 500");
  });
  it("changes text and labels but never a value, and obeys translate=no", () => {
    setDictionary(words);
    const given = { children: ["Save", 3], placeholder: "Save", value: "Save", defaultValue: "Save" };
    expect(translateProps("input", given)).toEqual({ children: ["சேமி", 3], placeholder: "சேமி", value: "Save", defaultValue: "Save" });
    expect(given.placeholder).toBe("Save");
    const kept = { children: "Save", translate: "no" };
    expect(translateProps("p", kept)).toBe(kept);
    expect(translateProps("textarea", { children: "Save" })).toEqual({ children: "Save" });
  });
});
