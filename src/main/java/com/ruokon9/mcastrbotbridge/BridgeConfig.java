package com.ruokon9.mcastrbotbridge;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class BridgeConfig {
   private static final Logger LOGGER = LoggerFactory.getLogger("mc_astrbot_bridge");
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   public boolean enabled = true;
   public String astrbotUrl = "ws://127.0.0.1:31415/ws";
   public String astrbotToken = "";
   public long selfId = 10000L;
   public String botNickname = "Steve";
   public long groupId = 100000L;
   public String groupName = "Minecraft Server";
   public String botPlayerName = "Steve";
   public long sendThrottleMs = 1500L;
   public long chatThrottleMs = 300L;
   public long reconnectDelayMs = 3000L;
   public int maxQueue = 200;
   public boolean logChat = true;

   public static BridgeConfig load(Path path) {
      try {
         if (Files.exists(path)) {
            BridgeConfig loaded = GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8), BridgeConfig.class);
            if (loaded != null) {
               return loaded;
            }
         }
      } catch (Exception e) {
         LOGGER.warn("[mc-astrbot-bridge] Failed to read config {}, using defaults: {}", path, e.toString());
      }

      return new BridgeConfig();
   }

   public void save(Path path) {
      try {
         if (path.getParent() != null) {
            Files.createDirectories(path.getParent());
         }

         Files.writeString(path, GSON.toJson(this), StandardCharsets.UTF_8);
      } catch (IOException e) {
         LOGGER.warn("[mc-astrbot-bridge] Failed to write config {}: {}", path, e.toString());
      }
   }
}
