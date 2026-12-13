# Rules every agent must follow

1. Read HANDOFF.md and PROGRESS.md before making changes.
2. Understand the existing architecture before editing.
3. Do not recreate existing functionality unnecessarily.
4. Do not introduce mock data or placeholder implementations.
5. Preserve persistence and database behaviour.
6. Preserve account isolation.
7. Preserve navigation and existing functionality.
8. Do not silently remove features.
9. Do not overwrite another agent's work.
10. Do not introduce unnecessary dependencies.
11. Do not change the technology stack.
12. Keep code maintainable and modular.
13. Test changes before declaring completion.
14. Document every completed task.
15. Report incomplete work and known issues honestly.
16. Do not claim a build passed without actually running it.

## Team division of responsibilities

- **ChatGPT (Architect & Project Coordinator)**: architecture and planning, development prompts, task coordination, reviewing agent reports, verifying completed work, managing phase progression.
- **OpenHands (UI/UX Engineer)**: Flutter UI implementation, Google Stitch design implementation, screens and widgets, themes and visual consistency, responsive layouts, UI animations.
- **Gem (Backend & Engineering Lead)**: Flutter foundation, Rust integration, Android configuration, application architecture, dependencies, backend logic, database infrastructure, automated testing, CI/CD, debug and release builds, signing configuration, build troubleshooting.
- **Google AI Studio**: research and design reviews only; must not push repository changes.

## Git workflow rules

- Always work on a dedicated feature branch.
- Never push directly to `main`.
- Keep changes focused and scoped to the active phase.
- Open a pull request with a clear summary of changes, test results, and build results.
- Never merge your own pull request without approval.

## Release security rules

- Never expose signing passwords.
- Never commit release keystores.
- Keep signing credentials in protected environment secrets.
- Preserve Firebase configuration.
- Never bypass release verification.
- Keep release signing separate from debug signing.

## CI

### Debug build (published as a pre-release)

- Built automatically for development and testing.
- Uses debug configuration.
- Doesn't require the private release keystore.
- Can be installed for testing.
- Used to catch crashes and implementation problems.

### Release build (published as a release)

- Built separately using release configuration.
- Signed using our private release keystore.
- Uses protected signing credentials.
- Intended for distribution.
- Must not expose signing passwords or keystore files.

### How CI handles them

| Stage        | Debug         | Release         |
| ------------ | ------------- | --------------- |
| Compilation  | Yes           | Yes             |
| Testing      | Yes           | Yes             |
| Lint         | Yes           | Yes             |
| Signing      | Debug signing | Private signing |
| Distribution | Testing APK   | Release APK     |

The key principle: debug builds validate development changes; release builds produce the signed application.
