# Third-Party Notices

MC-AstrBot Bridge 本身采用 MIT 许可证，见 [LICENSE](LICENSE)。本文件列出随项目分发或用于构建/测试的第三方组件。

## 随模组分发

| 组件 | 版本 | 许可证 | 说明 |
|---|---|---|---|
| [Gson](https://github.com/google/gson) | 2.11.0 | Apache License 2.0 | 作为 Jar-in-Jar 内嵌，用于 OneBot JSON 解析与序列化；Copyright (C) 2008 Google Inc. |

Gson 的 Apache License 2.0 全文见 [LICENSES/Apache-2.0.txt](LICENSES/Apache-2.0.txt)。

## 运行时依赖（不随本项目打包）

| 组件 | 许可证 | 说明 |
|---|---|---|
| [Fabric Loader](https://github.com/FabricMC/fabric-loader) | Apache License 2.0 | 由玩家自行安装 |
| [Fabric API](https://github.com/FabricMC/fabric) | Apache License 2.0 | 由玩家自行安装 |
| Minecraft | Mojang 最终用户许可协议 | 由玩家自行安装 |

## 仅开发/测试使用（不随发布 JAR 分发）

| 组件 | 许可证 | 用途 |
|---|---|---|
| [JUnit Jupiter](https://github.com/junit-team/junit-framework) | Eclipse Public License 2.0 | 单元/集成测试 |
| [Java-WebSocket](https://github.com/TooTallNate/Java-WebSocket) | MIT | 测试中的 mock AstrBot 服务端 |
| Gradle / Fabric Loom | Apache License 2.0 / MIT | 构建工具 |

> 本项目与 Mojang、FabricMC、Google、AstrBot 等项目的作者无隶属关系。
