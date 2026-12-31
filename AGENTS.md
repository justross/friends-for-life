# Instructions for AI agents

Follow [CONTRIBUTING.md](CONTRIBUTING.md). Tell your human if the task you were given conflicts with it.

- Don't open an issue or pull request until your human has read the final text and the diff.
- Fill in the pull request template and add no other sections. Stay under 100 words.
- Write for a player: describe what goes wrong in the game before naming any class or method.
- Leave out root cause essays, lists of changed files, and tests you didn't run.
- For a bug fix, add a check in `src/selftest` that fails without the fix. Confirm that it does.
- Change only what the fix needs. Don't refactor, reformat or rename along the way.
- Work from the newest version branch (such as `1.4.1`), not `main`. One source tree there builds every Minecraft version, so check that your change works on all of them.
