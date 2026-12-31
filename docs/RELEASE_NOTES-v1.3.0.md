# MC-AstrBot Bridge 1.3.0

Minecraft 26.4 支持版本。

## 适用环境

| 项目 | 版本 |
|---|---|
| Minecraft | 26.4 |
| Fabric Loader | >= 0.20.1 |
| Fabric API | 0.169.4+26.4 |
| Java | 25 |

## 下载

- `mc_astrbot_bridge-1.3.0.jar`：放入客户端 `mods/`
- `mc_astrbot_bridge-1.3.0-sources.jar`：源码包
- `SHA256SUMS.txt`：发布文件校验和
- `LICENSE`、`THIRD-PARTY-NOTICES.md`、`Apache-2.0.txt`：许可证与第三方声明

## 本版本内容

### 26.4 适配

- 目标升级到 Minecraft 26.4、Fabric API 0.169.4+26.4、Fabric Loader 0.20.1。
- 构建工具升级到 Fabric Loom 1.20.2 / Gradle 9.9.4；旧 Loom 1.19.4 无法解析 26.4 的版本元数据。
- 按 26.4 的命令序列化要求，把 `/mcastrbot set` 的参数从 Brigadier `StringArgumentType` 迁移到 Minecraft 的 `StringArgument`（`word()`、`greedyString()`、`getString()`），避免进入世界后命令崩溃。
- 新增命令树测试，确认两个参数都使用 26.4 的可序列化参数类型。

### 同时包含 1.2.2 的可靠性修复

- 拼接被 WebSocket 拆分的文本帧，避免 `Bad AstrBot message` 和丢失 API 应答。
- 修复已连接时 `/mcastrbot reconnect`、`/mcastrbot reload`、`set url|token|selfId` 可能卡住的问题。
- 串行化所有 WebSocket 发送，避免并发发送时静默丢消息。
- API 应答改用收到请求的同一连接，避免首个应答竞态。

### 测试

5 项自动化测试通过：聊天事件字段、分片重拼、重连、连续 40 个 API 应答、26.4 命令树与参数类型。

## 说明

- 协议行为、群聊模式、聊天文本内容、配置项和命令文案与 1.2.2 保持一致；详见 README 的「当前协议行为」和「已知限制」。
- 本版本只针对 Minecraft 26.4；Minecraft 26.3 请使用 1.2.2。
