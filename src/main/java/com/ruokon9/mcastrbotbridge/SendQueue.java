package com.ruokon9.mcastrbotbridge;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SendQueue {
   private static final Logger LOGGER = LoggerFactory.getLogger("mc_astrbot_bridge");
   private final BridgeConfig config;
   private final BlockingQueue<String> queue = new LinkedBlockingQueue<>();
   private long lastSendAt;
   private long sentCount;

   public SendQueue(BridgeConfig config) {
      this.config = config;
   }

   public void offer(String message) {
      if (!this.queue.offer(message)) {
         LOGGER.warn("[mc-astrbot-bridge] Send queue is full, dropping: {}", message);
      }
   }

   public long sentCount() {
      return this.sentCount;
   }

   public int pendingCount() {
      return this.queue.size();
   }

   public void tick(Minecraft client) {
      if (!this.queue.isEmpty()) {
         long now = System.currentTimeMillis();
         if (now - this.lastSendAt >= this.config.sendThrottleMs) {
            if (client.player != null) {
               String message = this.queue.poll();
               if (message != null) {
                  try {
                     ClientPacketListener connection = client.getConnection();
                     if (connection == null) {
                        return;
                     }

                     connection.sendChat(message);
                     this.lastSendAt = now;
                     this.sentCount++;
                     LOGGER.info("[mc-astrbot-bridge] Sent in-game: {}", message);
                  } catch (Exception e) {
                     LOGGER.warn("[mc-astrbot-bridge] Failed to send chat: {}", e.toString());
                  }
               }
            }
         }
      }
   }
}
