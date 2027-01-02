import { phraseKey, readColumn } from "@marunthagam/ui/i18n";
import { PHRASES } from "@marunthagam/ui/phrases";
import { MENU } from "@/access/menu";
import { THEMES } from "@/theme/choice";
import { APP_PHRASES } from "./phrases";

jest.mock("expo-secure-store", () => jest.requireActual("../../tests/support/phone").secureStoreMock());

const [head = "", ...lines] = APP_PHRASES.split("\n");

test("every line has all its languages, once, and not again in the shared book", () => {
  const columns = head.split("|").length;
  expect(lines.filter((l) => l.split("|").length !== columns || l.split("|").some((c) => !c.trim()))).toEqual([]);
  const words = lines.map((l) => phraseKey(l.split("|")[0]!));
  expect(words.filter((w, i) => words.indexOf(w) !== i)).toEqual([]);
  const shared = readColumn(PHRASES, "ta")!;
  expect(words.filter((w) => shared.has(w))).toEqual([]);
  expect(head).toBe(PHRASES.split("\n")[0]);
});

test.each(["ta", "hi"])("the whole menu and More are there in %s", (code) => {
  const has = (text: string) => !!(readColumn(APP_PHRASES, code)!.get(phraseKey(text)) ?? readColumn(PHRASES, code)!.get(phraseKey(text)));
  const shown = [...MENU.flatMap((e) => [e.label, e.group]), ...THEMES.map((t) => t.label), "Home", "More", "This phone", "Branch", "Language", "Light or dark", "Waiting to be sent", "Where you are signed in", "My account", "Sign out", "Sign out everywhere"];
  expect(shown.filter((t) => !has(t))).toEqual([]);
});
