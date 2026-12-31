package com.ruokon9.mcastrbotbridge;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.Map.Entry;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.network.chat.Component;

public final class BridgeCommands {
   private BridgeCommands() {
   }

   public static LiteralArgumentBuilder<FabricClientCommandSource> build() {
      return ClientCommands.literal("mcastrbot")
         .then(ClientCommands.literal("status").executes(ctx -> {
            ctx.getSource().sendFeedback(Component.literal(status()));
            return 1;
         }))
         .then(ClientCommands.literal("on").executes(ctx -> {
            BridgeConfig cfg = McAstrBotBridgeClient.CONFIG;
            cfg.enabled = true;
            save();
            ctx.getSource().sendFeedback(Component.literal("[bridge] 已启用转发"));
            return 1;
         }))
         .then(ClientCommands.literal("off").executes(ctx -> {
            BridgeConfig cfg = McAstrBotBridgeClient.CONFIG;
            cfg.enabled = false;
            save();
            ctx.getSource().sendFeedback(Component.literal("[bridge] 已暂停转发（连接保持）"));
            return 1;
         }))
         .then(ClientCommands.literal("reconnect").executes(ctx -> {
            McAstrBotBridgeClient.ONE_BOT.restart();
            ctx.getSource().sendFeedback(Component.literal("[bridge] 正在重连 AstrBot"));
            return 1;
         }))
         .then(ClientCommands.literal("reload").executes(ctx -> {
            BridgeConfig loaded = BridgeConfig.load(McAstrBotBridgeClient.CONFIG_PATH);
            McAstrBotBridgeClient.replaceConfig(loaded);
            ctx.getSource().sendFeedback(Component.literal("[bridge] 配置已重新加载"));
            return 1;
         }))
         .then(ClientCommands.literal("players").executes(ctx -> {
            StringBuilder sb = new StringBuilder("[bridge] 玩家映射：");
            if (McAstrBotBridgeClient.PLAYERS.size() == 0) {
               sb.append("（空）");
            } else {
               for (Entry<String, Long> entry : McAstrBotBridgeClient.PLAYERS.entries().entrySet()) {
                  sb.append('\n').append(entry.getKey()).append(" = ").append(entry.getValue());
               }
            }

            ctx.getSource().sendFeedback(Component.literal(sb.toString()));
            return 1;
         }))
         .then(ClientCommands.literal("help").executes(ctx -> {
            ctx.getSource().sendFeedback(Component.literal(help()));
            return 1;
         }))
         .then(
            ClientCommands.literal("set")
               .then(
                  ClientCommands.argument("key", StringArgumentType.word())
                     .then(
                        ClientCommands.argument("value", StringArgumentType.greedyString())
                           .executes(ctx -> {
                              String key = StringArgumentType.getString(ctx, "key");
                              String value = StringArgumentType.getString(ctx, "value");
                              String error = apply(key, value);
                              ctx.getSource()
                                 .sendFeedback(Component.literal(error == null ? "[bridge] 已设置 " + key + " = " + value : "[bridge] " + error));
                              return 1;
                           })
                     )
               )
         );
   }

   private static void save() {
      McAstrBotBridgeClient.CONFIG.save(McAstrBotBridgeClient.CONFIG_PATH);
   }

   private static String apply(String key, String value) {
      BridgeConfig cfg = McAstrBotBridgeClient.CONFIG;

      try {
         switch (key) {
            case "player":
            case "botPlayerName":
               cfg.botPlayerName = value;
               break;
            case "url":
            case "astrbotUrl":
               if (!value.startsWith("ws://") && !value.startsWith("wss://")) {
                  return "url 必须以 ws:// 或 wss:// 开头";
               }

               cfg.astrbotUrl = value;
               break;
            case "token":
               cfg.astrbotToken = value;
               break;
            case "selfId":
               cfg.selfId = Long.parseLong(value);
               break;
            case "nickname":
               cfg.botNickname = value;
               break;
            case "groupId":
               cfg.groupId = Long.parseLong(value);
               break;
            case "groupName":
               cfg.groupName = value;
               break;
            case "throttle":
               cfg.sendThrottleMs = Long.parseLong(value);
               break;
            case "chatThrottle":
               cfg.chatThrottleMs = Long.parseLong(value);
               break;
            case "reconnect":
               cfg.reconnectDelayMs = Long.parseLong(value);
               break;
            case "log":
               cfg.logChat = Boolean.parseBoolean(value);
               break;
            default:
               return "未知设置项 " + key + "，可用: player url token selfId nickname groupId groupName throttle chatThrottle reconnect log";
         }
      } catch (NumberFormatException e) {
         return "数值无效: " + value;
      }

      save();
      if ("url".equals(key) || "astrbotUrl".equals(key) || "token".equals(key) || "selfId".equals(key)) {
         McAstrBotBridgeClient.ONE_BOT.restart();
      }

      return null;
   }

   private static String status() {
      BridgeConfig cfg = McAstrBotBridgeClient.CONFIG;
      OneBotClient oneBot = McAstrBotBridgeClient.ONE_BOT;
      return "[bridge] "
         + (cfg.enabled ? "启用" : "暂停")
         + " | AstrBot "
         + (oneBot.isConnected() ? "已连接" : "未连接")
         + " | 收 "
         + oneBot.chatsIn()
         + " 转发 "
         + oneBot.eventsOut()
         + " 回复 "
         + oneBot.repliesOut()
         + " 队列 "
         + oneBot.pendingCount()
         + " | 发送 "
         + McAstrBotBridgeClient.SEND_QUEUE.sentCount()
         + "\nurl="
         + cfg.astrbotUrl
         + " selfId="
         + cfg.selfId
         + " group="
         + cfg.groupId
         + "("
         + cfg.groupName
         + ") 玩家 "
         + McAstrBotBridgeClient.PLAYERS.size()
         + " 个 发言节流="
         + cfg.sendThrottleMs
         + "ms";
   }

   private static String help() {
      return "[bridge] /mcastrbot status | on | off | reconnect | reload | players\nset <key> <value>  key: player url token selfId nickname groupId groupName throttle chatThrottle reconnect log\n示例: /mcastrbot set url ws://127.0.0.1:6200/ws";
   }
}
