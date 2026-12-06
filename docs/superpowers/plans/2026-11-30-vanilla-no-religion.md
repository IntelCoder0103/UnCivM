# Vanilla Only, No Religion: Implementation Plan

**Goal:** Offline mode and settings offer only Vanilla rules, with religious content replaced as approved.
**Spec:** docs/superpowers/specs/2026-11-30-vanilla-no-religion-design.md (names and copy are there)
**Execution:** native, one step at a time; the owner sees each step before the next. Tests with `--rerun-tasks`.

## Constraints
- Never change the field defaults of `GameParameters.baseRuleset` / `MapParameters.baseRuleset`: saves omit default values,
  so a Gods & Kings save has no ruleset name and would silently load as Vanilla.
- `PinnedRuleset.active` is true in the game and false in the existing tests, which use Gods & Kings.

### Step 1: Pin Vanilla
`object PinnedRuleset { var active; val name; fun isAllowed(base, mods); fun enforce(GameParameters); fun enforce(MapParameters); fun defaultRuleset() }`,
`class RulesetNotAvailableException : UncivShowableException`.
Tests: enforce resets ruleset, mods, unknown nations and victory types; fromSettings and GameStarter give Vanilla; a Gods & Kings
save is refused and a Vanilla one loads; with `active = false` nothing changes.
Screens: main menu Mods button, New Game ruleset and mods, scenario maps, editor Mods tab, mod-error tab, Civilopedia and
editor defaults, map categories, multiplayer join.
### Step 2: Top bar and settings. ### Step 3: Names and icons. ### Step 4: Text, with the before/after table.
### Step 5: A test that fails if a listed name or word returns, and a play check on desktop.
