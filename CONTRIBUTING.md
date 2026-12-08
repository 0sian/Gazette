# Contributing to Gazette

Thanks for your interest! Bug reports, feed compatibility fixes and design ideas are all welcome.

## Before you start

- For anything bigger than a small fix, open an issue first so we can agree on the approach.
- Gazette is deliberately local-only. Changes that add accounts, analytics, ads, trackers
  or a server component won't be accepted.

## Development

```sh
./gradlew test            # must pass
./gradlew assembleDebug   # must build
```

Builds need JDK 21 and Android SDK platform 37.

### Ground rules

- **Keep the engine pure.** `engine/` must not depend on Android or I/O. Its input is ranked
  feeds and articles, and its output is a page/slot model. Every layout rule should have a
  unit test there.
- **Test feed handling with fixtures.** If a real feed parses badly, add a trimmed copy under
  `app/src/test/resources/feeds/` along with a test that reproduces the problem.
- **Be a polite client.** Keep conditional GETs, the size cap and the parallel-fetch limit.
- **Accessibility matters.** UI changes should work with TalkBack, large font sizes and
  reduced motion.
- Follow the existing Kotlin style (`kotlin.code.style=official`).

## Commits and pull requests

- Write commit messages in the imperative ("Add OPML export", not "Added…") and explain why
  in the body when it isn't obvious.
- Keep each pull request focused on one change.

## Licence

By contributing, you agree that your contributions will be licensed under the
[GPL-3.0](LICENSE), the same licence as the project.
