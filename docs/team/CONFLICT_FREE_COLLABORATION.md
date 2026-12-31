# Working in parallel without conflicts

Seven people plus their AI agents in one repo. These rules keep merge conflicts, broken builds and "who changed my code?" moments rare. Nitheesh enforces them.

## 1. Ownership by path

Every path has an owner in `.github/CODEOWNERS` (summary in [members/README.md](members/README.md)); Nitheesh is second reviewer everywhere. You may change any file, but the owner reviews it. **Work inside your own paths by default**; for anything outside, open an issue or ask the owner first.

## 2. One issue → one branch → one small PR

- Branch: `feature/<issue#>-<short-name>` from latest `develop`.
- A PR should be reviewable in 20 minutes (< ~400 changed lines excluding generated files). Split big work into a stack of PRs.
- Rebase on `develop` **every morning** (`git pull --rebase origin develop`). Long-lived branches cause conflicts.
- Squash merge; delete the branch after merge.

## 3. Contract first between backend and frontend

```mermaid
sequenceDiagram
    participant N as Nitheesh (approves)
    participant P as Prakalya (BA)
    participant K as Kamesh (backend)
    participant F as Frontend (Meyyarivu, Nitheesh, Ashok or Gokul)
    participant A as Ashok (QA)
    P->>N: story + acceptance criteria
    N->>K: assigned in sprint
    N->>F: assigned in sprint
    N->>A: assigned in sprint
    K->>K: contract PR: controller signatures + DTOs + OpenAPI (returns 501)
    K-->>F: contract merged → regenerate api-client
    par in parallel
        K->>K: implement endpoint + tests
        F->>F: build screen against MSW mock
        A->>A: write test cases + API tests against contract
    end
    K-->>F: endpoint on staging → remove mock
    A->>A: run tests, report
```

Changing a merged contract = a new small PR approved by Kamesh and the frontend owner of that feature.

## 4. Frontend: four developers, no overlap

| Path | Owner |
|---|---|
| `packages/ui/**`, `apps/web/src/{components,lib,hooks,stores,config,styles}/**`, root layout | Meyyarivu |
| `features/{auth,purchase,inventory,pos,wholesale}` + their routes | Meyyarivu |
| `features/{company,branches,users,settings,admin,accounting,payments,platform}` + their routes | Nitheesh |
| `features/{catalog,parties,returns,compliance}` + their routes | Ashok |
| `features/{pricing,gst,dashboard,reports,crm,delivery,channels}` + their routes | Gokul |
| `apps/web/src/lib/query/keys.ts` | shared — **append only**, one line per key group, in your own section |
| Navigation menu config (`config/nav.ts`) | shared — append your entries in your section |

Need a shared component? Open a Hub task for Meyyarivu; she builds it in `packages/ui`. If it's urgent, build it locally in your feature folder and Meyyarivu moves it later. Owners per prefix: [OWNERSHIP_MATRIX.md](OWNERSHIP_MATRIX.md).

## 5. Hot files (everyone touches them) — special rules

| File | Rule |
|---|---|
| `db/migration/V*.sql` | Name with full timestamp `V202612081430__inventory_batch.sql` → no number clashes. Never edit merged migrations. If order collides, the later PR renames its file. `pnpm check:hygiene` (and CI) fails on two files with the same version: run it after you fetch `develop`, before you push. |
| `contracts/openapi/marunthagam-api.yaml` | **Generated** — never hand-edit. After rebasing, regenerate; conflicts are resolved by regenerating. |
| `packages/api-client/src/generated/**` | Generated — same rule. |
| `pom.xml`, root `package.json`, `pnpm-lock.yaml` | Dependency changes in a **separate tiny PR** approved by Nitheesh. Lockfile conflicts: take `develop`'s version and re-run install. |
| `application*.yml` | Add keys under your module's prefix (`meno.inventory.*`). |
| Design tokens (`packages/ui/src/tokens`) | Meyyarivu only; changes need Nitheesh. |
| `docs/planning/CURRENT_STATE.md`, `docs/database/DATA_MODEL.md`, folder `AGENTS.md` | **Add a NEW row / paragraph for your page; never extend another page's row** (two PRs editing one long line always conflict). Add at the end of a section. |
| `packages/*/src/index.ts`, `apps/web/src/lib/mocks/handlers.ts`, `seed.ts` | One shared list. Put your code in **your own file** (`mocks/<feature>.ts`, `features/<name>/…`) and add only the single `export` / `...handlers,` line to the shared one. Keep both sides on a conflict. `index.ts` files merge by `merge=union` locally (see `.gitattributes`). |
| `RoleAdminIntegrationTest` and other tests that list a role's permissions | Never assert the exact permission count or full list (every new permission breaks it). Assert `hasItems(...)` of the codes the test is about. |
| Line endings | Always LF (`.gitattributes` enforces it). A CRLF file looks 100% changed and conflicts everywhere; `pnpm check:hygiene` fails on it. |
| Permission seed | One new migration per module adding its permissions — never edit the shared seed. |
| `.github/workflows/*`, `infrastructure/**` | Jeeva only. |
| `docs/product/FEATURES.md` | Prakalya only; others suggest via issue. |

## 6. Module isolation in the backend

Each module has its own package, tables, migration prefix, permission prefix, config prefix and test package. Two engineers in two modules almost never conflict. If you need something from another module, add it to that module's `api/` in a small PR owned by its owner.

## 7. Feature flags for unfinished work

Merge unfinished features behind a flag (`meno.features.<name>=false` / `NEXT_PUBLIC_FLAG_<NAME>`) instead of keeping a branch alive for weeks. Remove flags within one phase after the feature is done.

## 8. AI agents and conflicts

- One agent per branch. Never two agents on the same branch at once.
- Tell the agent its scope: "only change files under `features/catalog/` and its tests". Changes outside scope get reverted in review.
- No drive-by formatting of files you didn't need to change.

## 9. Daily sync

15-minute stand-up run by Nitheesh: yesterday / today / blockers / **"I'll touch shared file X today"**. That last line prevents most conflicts.

## 10. If a conflict happens

1. Run `pnpm sync:develop` (fetch + `git merge origin/develop`). The team merges `develop` into the branch, not rebases, because the branch is shared with an open PR. It prints the rule for every conflicting file.
2. Generated files: regenerate. Lockfiles: take theirs, reinstall.
3. Code you don't own: ask its owner on the PR before resolving.
4. Run the full test suite after resolving.
5. After resolving, **open every file you touched** and search for `<<<<<<<` / `>>>>>>>`; `pnpm check:hygiene` does it for you. Never commit a file straight out of `git checkout -m` / `git merge-file` without reading it: both write markers that are easy to miss (PRs #235 and #236 went to `develop` that way and broke the mock handlers).

## 11. The routine for every developer and every AI agent

Conflicts come from branches that fall behind `develop` while other PRs merge. Do this every time:

1. **Start** from a fresh `develop`: `git switch develop && git pull && git switch -c feature/<n>-<name>`.
2. **Before the first push and again before you open the PR**: `pnpm sync:develop`. Conflicts are cheapest while your branch is small.
3. **Pick migration versions late**: create your `V<yyyyMMddHHmm>__…sql` after the sync, with a timestamp later than every file already in `db/migration/`.
4. **Regenerate, never hand-merge**, `contracts/openapi/marunthagam-api.yaml` and `packages/api-client/src/generated/**` (`pnpm gen:api`).
5. **Full checks**: `pnpm typecheck && pnpm test && pnpm check:design && pnpm check:hardcode && pnpm check:hygiene && pnpm check:api && pnpm check:nav` (+ `./mvnw verify`).
6. **After another PR merges while yours is open**, run `pnpm sync:develop` again and push. A GitHub "has conflicts" banner is only a late alert.
7. **Keep PRs small and short-lived** (days, not weeks). One page per branch; no drive-by edits to shared files.
8. **The reviewer merges one PR at a time**, oldest first, and the next author syncs immediately.

AI agents: do exactly this, and when you resolve a conflict, say in the PR which files you merged and how.
