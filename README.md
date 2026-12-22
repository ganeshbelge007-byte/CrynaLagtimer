# CrynaClearLag

Premium-style timer and entity-cleanup plugin for Paper. The implementation is original; it uses the uploaded ClearLagTimer JAR's exposed configuration and feature behavior as a compatibility reference, not its proprietary compiled code.

## Build
Requires JDK 25 and Maven 3.9+:
```bash
mvn clean package
```
Output: `target/CrynaClearLag-1.0.0.jar`

## Commands
- `/ccl` or `/clt` - help
- `/ccl interval` - time until next cleanup
- `/ccl clear` - immediate cleanup
- `/ccl reload` - reload config/messages/sounds
- `/ccl version` - version

## Configuration
`config.yml`, `messages.yml`, and `sounds.yml` are generated on first run. Supports countdown chat/actionbar/title messages, countdown sounds, custom timer intervals, external console commands, custom post-cleanup commands, world filters, and entity-type toggles.

Permission nodes: `crynaclear.admin`, `crynaclear.reload`, `crynaclear.interval`, `crynaclear.clear`.

## Compatibility note
Compiled against Paper API 1.21.5 and Java 25. The code intentionally uses stable Bukkit/Paper APIs, but Minecraft 26.4 runtime compatibility must be verified on an actual 26.4 Paper server before production deployment. PlaceholderAPI is declared as a soft dependency for compatibility; PAPI placeholder expansion is not included in this initial build.
