# Notes for coding agents

- Read `~/.blood/toolchains/v0.0.25/share/skill/SKILL.md` before you write Blood. Look up signatures with `blood map --sig NAME`.
- `docs/architecture.md` explains the event and command loop. `docs/contributing.md` lists the rules.
- Checks: `blood check`, `blood lint`, `blood test`, `node tools/native.mjs`, `node tests/native/run.mjs`.
- The app targets Android. A Linux version is paused. The web version was removed after 0.8.0.
- Tests must not contact real services.
- `??` binds looser than `==`, so put parentheses around it.
- In `native/ui`, the style `overlay: true` makes a layer modal. Use it for sheets and the full-screen preview only.
