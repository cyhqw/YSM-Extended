# Contributing to YSM-Extended

The active Minecraft 26.2 branch is `26.2`. Open issues and pull requests at
https://github.com/cyhqw/YSM-Extended.

## Development

1. Install JDK 25 or newer and set `JAVA_HOME`.
2. Clone the repository and check out `26.2`.
3. Run `./gradlew :common:test :fabric:test :neoforge:test stageRelease`
   (`.\gradlew.bat` on Windows).
4. Run `python scripts/check-repository.py` before submitting license/resource
   changes. Tests belong in the corresponding module's `src/test` directory
   and remain local. Do not commit or push test sources, fixtures, or benchmark
   scripts to GitHub; these files are intentionally ignored by Git.

Do not commit caches, game instances, logs, credentials, compiled JARs or local
model collections. Keep the technical `yes_steve_model` ID and existing resource,
configuration and network namespaces stable unless an explicit migration is
part of the change.

## Code and assets

Project-code contributions are under MIT. Contributions to third-party files
must retain their original license and notices. New dependencies need a
compatible, explicit license and a matching entry in `THIRD_PARTY_NOTICES.md`.

For every model, supply the original author credits, source, permission/license,
and a local license file. Preserve `ysm.json` metadata. Do not upload models
marked `All Rights Reserved`, decrypted/private collections, or recordings
without redistribution permission. Code and model licenses are separate.

## Bug reports

Include the Minecraft version, loader/version, YSM-Extended build, reproduction
steps and relevant sanitized logs. Redact access tokens, server addresses and
personal filesystem paths. Share a model only if its license permits doing so.
State whether the issue occurs with an included model and without optional mods.
