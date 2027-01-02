@AGENTS.md

# Claude Code specifics

- "Build the <X> mobile screen", "do MF-03" or a prompt from Hub → Mobile app: use the `build-mobile-screen` skill.
- Use the frontend-engineer agent for `apps/mobile` and the backend-engineer agent for a missing endpoint, when sub-agents are wanted.
- Root `CLAUDE.md` applies: no AI attribution, no commit or push unless asked or the prompt says so.
