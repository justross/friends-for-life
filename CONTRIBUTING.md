# Contributing

Thanks for helping out! One person maintains this mod, so the easier a change is to check, the sooner it gets in.

## Pull requests

Keep the description under 100 words and answer three questions, in this order:

1. **What's broken?** Say what a player sees, e.g. "My wolf disappears if it's hurt while I'm offline", not "NPE in `setDowned`".
2. **How do you know it's fixed?** Name the test that fails without your change and passes with it. If a test can't show it, add a short clip or screenshots from before and after.
3. **How did you fix it?** One or two sentences. The code shows the rest.

Also:

- One fix per pull request, with as few changed lines as you can.
- Base it on the newest version branch (such as `1.4.1`), not `main`.
- For a new feature, open an issue first so we can agree on it before you build it.
- Run `./gradlew chiseledSmokeTest` and say which versions you tested. Gameplay checks live in `src/selftest`.

## Using AI

That's fine. Say which model you used, and read, test and understand the change before you submit it. If you can't answer questions about it yourself, it isn't ready.

Cut the write-up down yourself too. Long generated descriptions will be sent back.

## Bug reports

Tell us what happened, what you expected, and the steps to make it happen. Include your Minecraft version, loader, mod version and the crash report or log if there is one.

By contributing you agree to the terms in [LICENSE](LICENSE).
