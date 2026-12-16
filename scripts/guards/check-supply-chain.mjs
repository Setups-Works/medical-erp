#!/usr/bin/env node
// SEC-08: every GitHub Action is pinned to a full commit SHA and every shipped base image to a digest, so a tag that is
// moved or compromised cannot change a build. Dependabot bumps both (the version stays in a comment).
import { readFileSync, readdirSync } from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "../..");

/** Problems in one workflow file's text: `uses:` lines that are not local and not pinned to 40 hex characters. */
export function unpinnedActions(text) {
  return text
    .split("\n")
    .map((line, i) => ({ line: i + 1, ref: /^\s*(?:-\s*)?uses:\s*([^\s#]+)/.exec(line)?.[1] }))
    .filter(({ ref }) => ref && !ref.startsWith("./") && !/@[0-9a-f]{40}$/.test(ref));
}

/** `FROM` lines whose image has no digest (a later stage that reuses an earlier one by name is fine). */
export function unpinnedImages(text) {
  const stages = new Set();
  const out = [];
  text.split("\n").forEach((line, i) => {
    const m = /^\s*FROM\s+(?:--\S+\s+)?(\S+)(?:\s+AS\s+(\S+))?/i.exec(line);
    if (!m) return;
    const [, image, stage] = m;
    if (!stages.has(image) && image !== "scratch" && !/@sha256:[0-9a-f]{64}$/.test(image)) out.push({ line: i + 1, ref: image });
    if (stage) stages.add(stage);
  });
  return out;
}

function main() {
  const files = [
    ...readdirSync(path.join(root, ".github/workflows")).filter((f) => /\.ya?ml$/.test(f)).map((f) => [`.github/workflows/${f}`, unpinnedActions]),
    ...readdirSync(path.join(root, "infrastructure/docker")).filter((f) => f.endsWith("Dockerfile")).map((f) => [`infrastructure/docker/${f}`, unpinnedImages]),
  ];
  const problems = files.flatMap(([file, check]) => check(readFileSync(path.join(root, file), "utf8").replace(/\r/g, "")).map((p) => `${file}:${p.line}: ${p.ref} is not pinned`));
  if (problems.length) {
    console.error(problems.join("\n"));
    console.error(`✗ check:supply-chain: ${problems.length} problem(s). Pin actions to a commit SHA and images to a digest.`);
    process.exit(1);
  }
  console.log(`✓ check:supply-chain: ${files.length} files, every action and base image is pinned`);
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) main();
