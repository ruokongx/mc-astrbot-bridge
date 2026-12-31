package com.ruokon9.mcastrbotbridge;

import java.nio.file.Path;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class McAstrBotBridgeClient implements ClientModInitializer {
   public static final String MOD_ID = "mc_astrbot_bridge";
   public static final Logger LOGGER = LoggerFactory.getLogger("mc_astrbot_bridge");
   public static BridgeConfig CONFIG;
   public static Path CONFIG_PATH;
   public static PlayerMap PLAYERS;
   public static SendQueue SEND_QUEUE;
   public static OneBotClient ONE_BOT;

   @Override
   public void onInitializeClient() {
      CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("mc_astrbot_bridge.json");
      CONFIG = BridgeConfig.load(CONFIG_PATH);
      CONFIG.save(CONFIG_PATH);
      PLAYERS = new PlayerMap(FabricLoader.getInstance().getConfigDir().resolve("mc_astrbot_bridge_players.json"));
      SEND_QUEUE = new SendQueue(CONFIG);
      ONE_BOT = new OneBotClient(CONFIG, PLAYERS, SEND_QUEUE);
      ONE_BOT.start();

      ClientReceiveMessageEvents.CHAT.register((message, playerChatMessage, sender, boundChatType, timeStamp) -> {
         if (sender != null) {
            String name = sender.name();
            BridgeConfig config = CONFIG;
            if (config.botPlayerName == null || !config.botPlayerName.equalsIgnoreCase(name)) {
               String text = message.getString();
               if (text != null && !text.isBlank()) {
                  if (config.logChat) {
                     LOGGER.info("[mc-astrbot-bridge] <{}> {}", name, text);
                  }

                  ONE_BOT.onChat(name, text);
               }
            }
         }
      });

      ClientTickEvents.START_CLIENT_TICK.register(SEND_QUEUE::tick);
      ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(BridgeCommands.build()));
      LOGGER.info(
         "[mc-astrbot-bridge] Initialized (in-process gateway). astrbot={} bot={} group={} throttle={}ms",
         CONFIG.astrbotUrl,
         CONFIG.botPlayerName,
         CONFIG.groupId,
         CONFIG.sendThrottleMs
      );
   }

   public static void replaceConfig(BridgeConfig loaded) {
      CONFIG.enabled = loaded.enabled;
      CONFIG.astrbotUrl = loaded.astrbotUrl;
      CONFIG.astrbotToken = loaded.astrbotToken;
      CONFIG.selfId = loaded.selfId;
      CONFIG.botNickname = loaded.botNickname;
      CONFIG.groupId = loaded.groupId;
      CONFIG.groupName = loaded.groupName;
      CONFIG.botPlayerName = loaded.botPlayerName;
      CONFIG.sendThrottleMs = loaded.sendThrottleMs;
      CONFIG.chatThrottleMs = loaded.chatThrottleMs;
      CONFIG.reconnectDelayMs = loaded.reconnectDelayMs;
      CONFIG.maxQueue = loaded.maxQueue;
      CONFIG.logChat = loaded.logChat;
      ONE_BOT.restart();
   }
}
