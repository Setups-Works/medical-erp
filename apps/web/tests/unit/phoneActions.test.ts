import { readdirSync, readFileSync, statSync } from "node:fs";
import { join } from "node:path";
import { describe, expect, it } from "vitest";

/** Below 768 px a DataList shows `stacked`, not its columns. A list whose buttons sit in an "act" column must repeat them there. */
const SRC = join(__dirname, "../../src/features");
const files = (dir: string): string[] =>
  readdirSync(dir).flatMap((name) => {
    const path = join(dir, name);
    return statSync(path).isDirectory() ? files(path) : name.endsWith(".tsx") ? [path] : [];
  });

/** What the phone row draws: the `stacked` prop, or the body of the function it names. */
function stackedOf(code: string): string {
  const from = code.indexOf("stacked={") + "stacked=".length;
  let depth = 0;
  let to = from;
  for (; to < code.length; to++) {
    if (code[to] === "{") depth++;
    if (code[to] === "}" && --depth === 0) break;
  }
  const prop = code.slice(from + 1, to);
  if (!/^\w+$/.test(prop.trim())) return prop;
  const at = code.search(new RegExp(`(const|function) ${prop.trim()}\\b`));
  return code.slice(at, at + 1800).split(/\n {2}(?:const|return|if) |\n}/)[0] ?? "";
}

describe("lists on a phone", () => {
  it("keep the row buttons", () => {
    const lost = files(SRC).filter((f) => {
      const code = readFileSync(f, "utf8");
      if (!/id: "act"/.test(code) || !/stacked=\{/.test(code)) return false;
      const row = stackedOf(code);
      const cell = /id: "act"[^\n]*cell: (\w+) \}/.exec(code)?.[1];
      return !/onClick|Button|<Link|<Checkbox|\.cell|[aA]ction|act\(/.test(row) && !(cell && row.includes(`${cell}(`));
    });
    expect(lost).toEqual([]);
  });
});
