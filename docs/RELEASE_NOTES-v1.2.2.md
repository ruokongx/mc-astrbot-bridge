# MC-AstrBot Bridge 1.2.2

Minecraft 26.3 的桥接版本，也是本项目的首个公开版本。

## 适用环境

| 项目 | 版本 |
|---|---|
| Minecraft | 26.3 |
| Fabric Loader | >= 0.19.3（测试使用 0.20.1） |
| Fabric API | 0.165.2+26.3 |
| Java | 25 |

## 下载

- `mc_astrbot_bridge-1.2.2.jar`：放入客户端 `mods/`
- `mc_astrbot_bridge-1.2.2-sources.jar`：源码包
- `SHA256SUMS.txt`：发布文件校验和
- `LICENSE`、`THIRD-PARTY-NOTICES.md`、`Apache-2.0.txt`：许可证与第三方声明

## 本版本内容

- 玩家聊天 → AstrBot 反向 WebSocket（OneBot v11 群聊事件）
- AstrBot `send_msg` / `send_group_msg` 文本回复 → 指定玩家角色在游戏内发言
- 玩家名 ↔ `user_id` 映射持久化、上下行节流、自动/手动重连
- `/mcastrbot` 客户端命令

### 修复

- 拼接被 WebSocket 拆分的 AstrBot 文本帧，避免 `Bad AstrBot message` 和丢失 API 应答。
- 修复已连接时 `/mcastrbot reconnect`、`/mcastrbot reload`、`set url|token|selfId` 可能卡住的问题。
- 串行化所有 WebSocket 发送，避免 JDK 的 `Send pending` 导致消息静默丢失。
- API 应答改为使用收到请求的同一连接，避免首个应答竞态。
- 发送失败现在会记录 WARN；转发计数只在发送成功后增加。

### 测试

4 项 mock WebSocket 集成测试通过：聊天事件字段、分片重拼、重连、连续 40 个 API 应答。

## 说明

- 本版本只针对 Minecraft 26.3；Minecraft 26.4 使用 1.3.0。
- 当前只支持单群聊模式；`send_private_msg` 会被忽略。完整限制见 README。
