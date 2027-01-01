# Contributing

## Setup

Install Blood and Node.js 22 as described in the [README](../README.md). No npm install is needed.

## Before a commit

```bash
blood check && blood lint && blood test
```

```bash
node tools/native.mjs && node tests/native/run.mjs
```

The last command is for changes in `native/` or to a command. [android](android.md) lists what it needs.

GitHub runs all of these on every push, see `.github/workflows/checks.yml`. Its APK is signed with a key that is thrown away, so it is not kept.
The signing key of the app belongs only in the environment `signing`, never in a file here.

## Rules

- Rules and decisions belong in `core/`. Java only executes commands.
- `core/` and `native/ui` keep `caps: []`.
- An event name used in `native/ui` needs a branch in `core/app`. `tests/native/run.mjs` checks this.
- Files copied from Blood stay unchanged: `org/bloodlang/ui`, `native/android/android`, `native/android/mac` and `ui_*.h`.
- A new command needs a branch in `Engine.java` and in `core/app/fake_host_tests.blood`.
- A changed stored document needs a step in `migrate` and a test with old data.
- Remote answers need tests with damaged input.
- Check Blood syntax with the compiler and `blood map --sig`. Do not guess APIs.

Contributions are accepted under GPL-3.0-or-later.
