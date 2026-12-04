# Code Review Rules

## Project

- Activity Tracker: Android library (`:core`), demo app (`:app`) and a Gradle plugin (`gradle-plugin`, included build).
- Toolchain is fixed: Gradle 9.9.3, AGP 9.5.3, Kotlin 2.4.21, Java 17. Do not change versions or dependencies unless the change is about that.

## Kotlin

- Follow the existing code style and package layout (`io.github.santimattius.app.lifecycle`).
- Gradle build scripts use the Kotlin DSL with property assignment (`enabled = true`), not `.set(...)`, where possible.
- No work on the main thread beyond snapshotting small immutable values; the engine runs on a background worker.
- Public API changes need matching docs (README) and tests.

## Tests

- Behavior changes ship with a test that fails without the change.
- Plugin changes run `./gradlew -p gradle-plugin test functionalTest`.

## Commits

- Conventional Commits. No AI attribution lines.
- One reviewable work unit per commit, with its tests and docs.
