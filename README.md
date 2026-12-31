# MC-AstrBot Bridge

<p align="center"><img src="src/main/resources/assets/mc_astrbot_bridge/icon.png" width="112" height="112" alt="MC-AstrBot Bridge icon"></p>

Fabric 客户端模组：把游戏内玩家聊天通过 OneBot v11 反向 WebSocket 转发给 AstrBot，并让 AstrBot 的回复以指定玩家角色发送到游戏内。

- 支持 **Minecraft 26.4（1.3.0）** 与 **Minecraft 26.3（1.2.2）**
- **纯客户端模组**，服务端不需要安装
- AstrBot 侧不写插件：模组伪装成 OneBot v11 协议端，主动反向连接 AstrBot
- 玩家名映射为稳定的整数 `user_id`，支持群聊会话和基础群/成员 API
- 原版玩家聊天发送，不添加额外标记
- MIT 许可证

## 版本与下载

| Minecraft | 模组版本 | Fabric Loader | Fabric API | 构建工具 |
|---|---|---|---|---|
| 26.4 | [1.3.0](https://github.com/ruokongx/mc-astrbot-bridge/releases/tag/v1.3.0) | 0.20.1 | 0.169.4+26.4 | Loom 1.20.2 / Gradle 9.9.4 |
| 26.3 | [1.2.2](https://github.com/ruokongx/mc-astrbot-bridge/releases/tag/v1.2.2) | >= 0.19.3（测试 0.20.1） | 0.165.2+26.3 | Loom 1.19.4 / Gradle 9.8.2 |

从 [Releases](https://github.com/ruokongx/mc-astrbot-bridge/releases) 下载对应版本的 JAR：

- Minecraft 26.4：`mc_astrbot_bridge-1.3.0.jar`
- Minecraft 26.3：`mc_astrbot_bridge-1.2.2.jar`

两个版本都需要 **Java 25**。每个 Release 同时提供源码包、`LICENSE`、第三方声明和 `SHA256SUMS.txt`。

## 安装

1. 准备对应版本的 Fabric 客户端环境（Fabric Loader + Fabric API）。
2. 把 [Fabric API](https://modrinth.com/mod/fabric-api) 和对应版本的 `mc_astrbot_bridge-*.jar` 放进 `mods/`。
3. 在 AstrBot 中启用 OneBot v11（aiocqhttp）反向 WebSocket，并让监听地址与模组配置一致；AstrBot 侧不需要安装本模组的插件。
4. 启动客户端进入服务器，模组会自动连接 AstrBot。

## 功能

- 监听客户端玩家聊天事件，过滤系统/公告消息，跳过机器人自己发出的消息。
- 将玩家聊天上报为 OneBot v11 群消息事件，`user_id` 由玩家名映射并持久化。
- 接收 AstrBot 的 `send_msg` / `send_group_msg` 文本回复，在游戏内按配置的节流间隔用指定角色说出。
- 支持 `get_login_info`、`get_group_info`、`get_group_list`、`get_group_member_info`、`get_group_member_list`、`get_friend_list`、`get_stranger_info` 等查询 API。
- 自动重连、手动重连、上行/下行节流、发送队列和玩家映射持久化。
- 客户端命令 `/mcastrbot` 查看状态、启停转发、重连、重载配置和修改参数。

## 工作方式

```text
客户端玩家聊天
  → 模组过滤/格式化
  → 玩家名映射为 10001+ 的 user_id
  → OneBot v11 群消息事件
  → AstrBot 反向 WebSocket

AstrBot send_msg / send_group_msg
  → 模组提取文本
  → SendQueue（游戏内节流发送）
  → 以指定角色在游戏内发言
```

连接 AstrBot 时使用：

- `X-Client-Role: Universal`
- `X-Self-ID: <selfId>`
- 配置了 token 时使用 `Authorization: Bearer <token>`

### 当前协议行为

- 聊天上报为群聊模式：`message_type=group`，固定 `group_id`，所有玩家共用一个 AstrBot 群会话。
- 上报文本使用 `message.getString()`，会保留服务器/聊天插件渲染出的名字、头衔等装饰，不是纯正文。
- `send_private_msg` 当前被忽略；`send_group_msg` 和 `send_msg` 的文本段会发送到游戏内。
- 只拼接 `text` 消息段；图片、语音、@ 等非文本段不会进入游戏内发言。
- 成员列表只包含已经发言并写入玩家映射的玩家。

## 配置

- 配置文件：`config/mc_astrbot_bridge.json`
- 玩家映射：`config/mc_astrbot_bridge_players.json`

| 字段 | 默认值 | 说明 |
|---|---|---|
| `enabled` | `true` | 是否转发玩家聊天；`/mcastrbot on/off` 修改 |
| `astrbotUrl` | `ws://127.0.0.1:31415/ws` | AstrBot 反向 WebSocket 地址 |
| `astrbotToken` | `""` | Bearer token，可选 |
| `selfId` | `10000` | 协议的机器人 QQ 号 |
| `botNickname` | `Steve` | `get_login_info` 返回的昵称 |
| `groupId` | `100000` | 群聊事件和群 API 使用的群号 |
| `groupName` | `Minecraft Server` | 群名 |
| `botPlayerName` | `Steve` | 游戏内机器人玩家名，用于排除自身消息 |
| `sendThrottleMs` | `1500` | 游戏内回复的最短发送间隔 |
| `chatThrottleMs` | `300` | 上行事件的最短发送间隔 |
| `reconnectDelayMs` | `3000` | 重连等待时间（最低按 200ms 执行） |
| `maxQueue` | `200` | 上行待发队列上限 |
| `logChat` | `true` | 是否在日志中记录聊天内容 |

`astrbotUrl` 需要和 AstrBot 侧反向 WebSocket 的地址、端口一致。默认的 `31415` 只是代码缺省值；例如 AstrBot 监听在 6200 时，可在游戏内执行：

```text
/mcastrbot set url ws://127.0.0.1:6200/ws
```

也可以直接编辑配置文件后执行 `/mcastrbot reload`。

## 客户端命令

命令只在本地客户端生效：

```text
/mcastrbot status
/mcastrbot on
/mcastrbot off
/mcastrbot reconnect
/mcastrbot reload
/mcastrbot players
/mcastrbot help
/mcastrbot set <key> <value>
```

`set` 支持的 key：`player`、`url`、`token`、`selfId`、`nickname`、`groupId`、`groupName`、`throttle`、`chatThrottle`、`reconnect`、`log`。

## 从源码构建

需要 **JDK 25**。Gradle 使用仓库内的 Wrapper。

```powershell
# main：Minecraft 26.4（1.3.0）
.\gradlew.bat build
.\gradlew.bat test

# Minecraft 26.3（1.2.2）
git checkout v1.2.2
.\gradlew.bat build
.\gradlew.bat test
```

测试使用本地 mock WebSocket 服务，不启动 Minecraft、不需要 AstrBot：

- 1.3.0：5 项测试（4 项协议/重连测试 + 1 项 26.4 命令树测试）
- 1.2.2：4 项协议/重连测试

Gson 2.11.0 以 Jar-in-Jar 方式打包；Fabric API 和 Fabric Loader 由运行环境提供，不打包进模组。

## 已知限制

- 只支持单群聊模式，`send_private_msg` 会被忽略；所有玩家共用一个 `group_id` 会话。
- 上报文本保留服务器聊天装饰，不是纯聊天正文。
- 游戏内回复没有长度切分、去重和过期时间，出站队列无上限。
- 没有心跳检测；TCP 半开连接要等读写失败后才会重连。
- AstrBot 的会话隔离、唤醒限制等需要在其自身配置中处理，本模组只负责 OneBot v11 转换。
- 1.3.0 只面向 Minecraft 26.4；Minecraft 26.3 请使用 1.2.2。

## 变更记录

见 [CHANGELOG.md](CHANGELOG.md)。

## 许可证与第三方声明

- 本项目采用 MIT 许可证，见 [LICENSE](LICENSE)。
- 内嵌 Gson 2.11.0（Apache License 2.0）；完整第三方声明见 [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)，Apache 2.0 全文见 [LICENSES/Apache-2.0.txt](LICENSES/Apache-2.0.txt)。
