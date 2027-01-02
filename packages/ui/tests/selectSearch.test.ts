import { afterEach, describe, expect, it } from "vitest";
import { matchOptions, stepOption } from "../src/components/selectSearch";
import { phraseKey, setDictionary } from "../src/i18n/translate";

const states = [{ label: "Kerala" }, { label: "Tamil Nadu", description: "33" }, { label: "Telangana" }];

describe("dropdown search", () => {
  afterEach(() => setDictionary(null));

  it("finds an option by any part of its name or description", () => {
    expect(matchOptions(states, "")).toBe(states);
    expect(matchOptions(states, "  NADU ").map((o) => o.label)).toEqual(["Tamil Nadu"]);
    expect(matchOptions(states, "33").map((o) => o.label)).toEqual(["Tamil Nadu"]);
    expect(matchOptions(states, "xyz")).toEqual([]);
  });

  it("finds an option in the language on the screen and in English", () => {
    setDictionary(new Map([[phraseKey("Kerala"), "கேரளா"]]));
    expect(matchOptions(states, "கேர").map((o) => o.label)).toEqual(["Kerala"]);
    expect(matchOptions(states, "ker").map((o) => o.label)).toEqual(["Kerala"]);
  });

  it("steps over options that can't be chosen and goes round", () => {
    const o = [{ disabled: true }, {}, {}];
    expect(stepOption(o, -1, 1)).toBe(1);
    expect(stepOption(o, 2, 1)).toBe(1);
    expect(stepOption(o, 1, -1)).toBe(2);
    expect(stepOption(o, -1, -1)).toBe(2);
    expect(stepOption([{ disabled: true }], -1, 1)).toBe(-1);
    expect(stepOption([], -1, 1)).toBe(-1);
  });
});
