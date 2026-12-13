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
