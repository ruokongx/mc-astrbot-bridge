# Changelog

## 1.2.2 - 2026-12-27

First public release for Minecraft 26.3.

### Fixed

- Reassemble fragmented WebSocket text messages before parsing them. Previously every fragment was parsed as a complete JSON document, producing `Bad AstrBot message` errors and lost API replies. Messages larger than 1,048,576 characters are now dropped with a warning.
- Wake the reconnect loop explicitly in `restart()`. On JDK 25, `WebSocket.abort()` does not invoke `onClose`/`onError`, so `/mcastrbot reconnect`, `/mcastrbot reload` and `set url|token|selfId` could leave the loop blocked while connected.
- Serialize all outbound WebSocket text through one send chain and check the returned `Future`. The JDK WebSocket permits only one pending text/binary send; concurrent sends from the scheduler and API-response path could be silently lost.
- Send API responses on the WebSocket that delivered the request. This avoids losing the first response while the opening handshake has not yet published the `socket` field.
- Stop flushing from `onOpen`; pending events are sent by the scheduled pump after the socket field is published.

### Added

- JUnit 5 integration tests with a local mock AstrBot WebSocket server:
  - player chat event keeps the group event shape
  - fragmented API request is reassembled and answered
  - `restart()` reconnects and serves requests again
  - rapid API calls all receive responses
- GitHub Actions build and release workflows, release notes and third-party notices.

### Unchanged

- Group-mode OneBot v11 event format (`message_type=group`, fixed `group_id`)
- Decorated `message.getString()` chat text
- `send_private_msg` being ignored
- Config keys, defaults and `/mcastrbot` commands
- Existing API action set and reply delivery behavior

## 1.2.1

- Initial internal release for Minecraft 26.3.
