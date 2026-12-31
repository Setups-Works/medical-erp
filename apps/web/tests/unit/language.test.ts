import { describe, expect, it } from "vitest";
import { NAV_ITEMS } from "@/config/nav.generated";
import { readColumn } from "@/features/language/dictionary";
import { PHRASES } from "@/locales/phrases";
import { phraseKey } from "@marunthagam/ui";

describe("the phrase book", () => {
  const [head = "", ...lines] = PHRASES.trim().split("\n");
  it("has every column filled and each phrase once", () => {
    const columns = head.split("|").length;
    expect(lines.filter((l) => l.split("|").length !== columns || l.split("|").some((c) => !c.trim()))).toEqual([]);
    const seen = lines.map((l) => phraseKey(l.split("|")[0] ?? ""));
    expect(seen.filter((k, i) => seen.indexOf(k) !== i)).toEqual([]);
  });
  it("has the whole menu of the pharmacy app in Tamil and Hindi", () => {
    for (const code of ["TA", "HI"]) {
      const words = readColumn(PHRASES, code);
      expect(NAV_ITEMS.flatMap((i) => [i.group, i.label]).filter((t) => /[a-z]{3}/.test(t) && !/^(WhatsApp)$/.test(t) && !words?.has(phraseKey(t)))).toEqual([]);
    }
  });
  it("answers nothing for English or a language it doesn't have", () => {
    expect(readColumn(PHRASES, "EN")).toBeNull();
    expect(readColumn(PHRASES, "FR")).toBeNull();
  });
});
