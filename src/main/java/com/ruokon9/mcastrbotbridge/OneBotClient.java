package com.ruokon9.mcastrbotbridge;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.net.http.WebSocket.Builder;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Queue;
import java.util.Map.Entry;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class OneBotClient {
   private static final Logger LOGGER = LoggerFactory.getLogger("mc_astrbot_bridge");
   private static final Gson GSON = new Gson();
   // An AstrBot API request is normally a few hundred bytes; this only guards against runaway input.
   private static final int MAX_TEXT_MESSAGE_CHARS = 1_048_576;
   private final BridgeConfig config;
   private final PlayerMap players;
   private final SendQueue sendQueue;
   private final HttpClient http;
   private final Queue<JsonObject> pending = new ArrayDeque<>();
   private final ScheduledExecutorService pump;
   private final Object lock = new Object();
   private final Object sendLock = new Object();
   private CompletableFuture<Void> sendTail = CompletableFuture.completedFuture(null);
   private volatile WebSocket socket;
   private volatile CountDownLatch closedSignal;
   private volatile boolean connected;
   private volatile boolean running = true;
   private volatile long lastSendAt;
   private volatile long messageId;
   private volatile long chatsIn;
   private volatile long eventsOut;
   private volatile long repliesOut;
   private volatile long apiCalls;

   public OneBotClient(BridgeConfig config, PlayerMap players, SendQueue sendQueue) {
      this.config = config;
      this.players = players;
      this.sendQueue = sendQueue;
      this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10L)).build();
      this.pump = Executors.newSingleThreadScheduledExecutor(r -> {
         Thread t = new Thread(r, "mc-astrbot-pump");
         t.setDaemon(true);
         return t;
      });
   }

   public void start() {
      Thread thread = new Thread(this::runLoop, "mc-astrbot-onebot-ws");
      thread.setDaemon(true);
      thread.start();
      this.pump.scheduleAtFixedRate(this::flush, 0L, 100L, TimeUnit.MILLISECONDS);
   }

   public void restart() {
      // Stop the pump from forwarding new events to the socket that is about to be aborted.
      this.connected = false;
      WebSocket ws = this.socket;
      if (ws != null) {
         try {
            ws.abort();
         } catch (Exception ignored) {
         }
      }

      // WebSocket.abort() on JDK 25 does not invoke onClose/onError, so wake the loop explicitly.
      CountDownLatch closed = this.closedSignal;
      if (closed != null) {
         closed.countDown();
      }
   }

   public boolean isConnected() {
      return this.connected;
   }

   public long chatsIn() {
      return this.chatsIn;
   }

   public long eventsOut() {
      return this.eventsOut;
   }

   public long repliesOut() {
      return this.repliesOut;
   }

   public long apiCalls() {
      return this.apiCalls;
   }

   public int pendingCount() {
      synchronized (this.lock) {
         return this.pending.size();
      }
   }

   private void runLoop() {
      while (this.running) {
         CountDownLatch closed = new CountDownLatch(1);
         this.closedSignal = closed;

         try {
            LOGGER.info("[mc-astrbot-bridge] Connecting AstrBot {}", this.config.astrbotUrl);
            Builder builder = this.http
               .newWebSocketBuilder()
               .connectTimeout(Duration.ofSeconds(10L))
               .header("X-Client-Role", "Universal")
               .header("X-Self-ID", String.valueOf(this.config.selfId));
            if (this.config.astrbotToken != null && !this.config.astrbotToken.isBlank()) {
               builder.header("Authorization", "Bearer " + this.config.astrbotToken);
            }

            WebSocket ws = builder.buildAsync(URI.create(this.config.astrbotUrl), new OneBotClient.Listener(closed)).join();
            this.socket = ws;
            if (closed.getCount() == 0L) {
               // restart() arrived while the opening handshake was in flight.
               try {
                  ws.abort();
               } catch (Exception ignored) {
               }
            }

            closed.await();
         } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            return;
         } catch (Exception e) {
            LOGGER.warn("[mc-astrbot-bridge] AstrBot connection failed: {}", e.toString());
         } finally {
            this.closedSignal = null;
            this.connected = false;
         }

         if (!this.running) {
            return;
         }

         try {
            Thread.sleep(Math.max(200L, this.config.reconnectDelayMs));
         } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            return;
         }
      }
   }

   public void onChat(String player, String text) {
      if (this.config.enabled) {
         long userId = this.players.idFor(player, this.config.selfId);
         JsonObject event = new JsonObject();
         event.addProperty("post_type", "message");
         event.addProperty("message_type", "group");
         event.addProperty("sub_type", "normal");
         event.addProperty("time", System.currentTimeMillis() / 1000L);
         event.addProperty("self_id", this.config.selfId);
         event.addProperty("group_id", this.config.groupId);
         event.addProperty("group_name", this.config.groupName);
         event.addProperty("user_id", userId);
         event.addProperty("message_id", ++this.messageId);
         JsonArray message = new JsonArray();
         JsonObject segment = new JsonObject();
         segment.addProperty("type", "text");
         JsonObject data = new JsonObject();
         data.addProperty("text", text);
         segment.add("data", data);
         message.add(segment);
         event.add("message", message);
         event.addProperty("raw_message", text);
         event.addProperty("font", 0);
         JsonObject sender = new JsonObject();
         sender.addProperty("user_id", userId);
         sender.addProperty("nickname", player);
         sender.addProperty("card", player);
         sender.addProperty("role", "member");
         event.add("sender", sender);
         this.chatsIn++;
         synchronized (this.lock) {
            while (this.pending.size() >= Math.max(1, this.config.maxQueue)) {
               this.pending.poll();
            }

            this.pending.add(event);
         }
      }
   }

   private void flush() {
      if (this.connected) {
         WebSocket ws = this.socket;
         if (ws != null) {
            long now = System.currentTimeMillis();
            if (now - this.lastSendAt >= Math.max(0L, this.config.chatThrottleMs)) {
               JsonObject event;
               synchronized (this.lock) {
                  event = this.pending.poll();
               }

               if (event != null) {
                  final JsonObject queuedEvent = event;
                  this.lastSendAt = now;
                  this.sendText(ws, GSON.toJson(queuedEvent), "forwarded chat", () -> {
                     this.eventsOut++;
                     LOGGER.info("[mc-astrbot-bridge] -> AstrBot {}: {}", queuedEvent.get("user_id"), queuedEvent.get("raw_message"));
                  });
               }
            }
         }
      }
   }

   /**
    * The JDK WebSocket allows only one pending text/binary send at a time. All sends are chained
    * here so chat events, API responses and reconnect traffic never race or fail with "Send pending".
    */
   private void sendText(WebSocket ws, String text, String description, Runnable onSuccess) {
      synchronized (this.sendLock) {
         this.sendTail = this.sendTail
            .handle((ignored, error) -> (Void) null)
            .thenCompose(ignored -> {
               try {
                  return ws.sendText(text, true);
               } catch (Exception e) {
                  return CompletableFuture.<WebSocket>failedFuture(e);
               }
            })
            .thenApply(ignored -> {
               if (onSuccess != null) {
                  onSuccess.run();
               }

               return (Void) null;
            })
            .exceptionally(error -> {
               LOGGER.warn("[mc-astrbot-bridge] Failed to send {}: {}", description, error.toString());
               return null;
            });
      }
   }

   private void handleMessage(WebSocket requestSocket, String text) {
      JsonElement parsed = JsonParser.parseString(text);
      if (parsed.isJsonObject()) {
         JsonObject request = parsed.getAsJsonObject();
         if (request.has("action") && request.get("action").isJsonPrimitive()) {
            this.apiCalls++;
            String action = request.get("action").getAsString();
            JsonObject params = request.has("params") && request.get("params").isJsonObject() ? request.getAsJsonObject("params") : new JsonObject();
            JsonElement echo = request.get("echo");
            JsonObject response = new JsonObject();
            response.addProperty("status", "ok");
            response.addProperty("retcode", 0);
            response.add("data", this.actionData(action, params));
            if (echo != null) {
               response.add("echo", echo);
            }

            if (requestSocket != null) {
               // Reply on the socket that delivered the request. During the opening handshake,
               // the loop may not have published it to the socket field yet.
               this.sendText(requestSocket, GSON.toJson(response), "API response", null);
            }
         }
      }
   }

   private JsonElement actionData(String action, JsonObject params) {
      switch (action) {
         case "send_msg":
         case "send_group_msg": {
            String text = extractText(params.has("message") ? params.get("message") : null);
            if (text != null && !text.isBlank()) {
               this.sendQueue.offer(text);
               this.repliesOut++;
            }

            JsonObject data = new JsonObject();
            data.addProperty("message_id", ++this.messageId);
            return data;
         }
         case "send_private_msg": {
            LOGGER.info("[mc-astrbot-bridge] send_private_msg ignored (no private channel)");
            JsonObject data = new JsonObject();
            data.addProperty("message_id", ++this.messageId);
            return data;
         }
         case "get_login_info": {
            JsonObject data = new JsonObject();
            data.addProperty("user_id", this.config.selfId);
            data.addProperty("nickname", this.config.botNickname);
            return data;
         }
         case "get_group_info": {
            JsonObject data = new JsonObject();
            data.addProperty("group_id", this.config.groupId);
            data.addProperty("group_name", this.config.groupName);
            data.addProperty("member_count", this.players.size());
            data.addProperty("max_member_count", 200);
            return data;
         }
         case "get_group_list": {
            JsonArray list = new JsonArray();
            JsonObject group = new JsonObject();
            group.addProperty("group_id", this.config.groupId);
            group.addProperty("group_name", this.config.groupName);
            list.add(group);
            return list;
         }
         case "get_group_member_info": {
            long uid = params.has("user_id") ? params.get("user_id").getAsLong() : 0L;
            JsonObject data = new JsonObject();
            data.addProperty("group_id", this.config.groupId);
            data.addProperty("user_id", uid);
            data.addProperty("nickname", this.players.nameFor(uid));
            data.addProperty("card", this.players.nameFor(uid));
            data.addProperty("role", "member");
            return data;
         }
         case "get_group_member_list": {
            JsonArray list = new JsonArray();

            for (Entry<String, Long> entry : this.players.entries().entrySet()) {
               JsonObject member = new JsonObject();
               member.addProperty("group_id", this.config.groupId);
               member.addProperty("user_id", entry.getValue());
               member.addProperty("nickname", entry.getKey());
               member.addProperty("card", entry.getKey());
               member.addProperty("role", "member");
               list.add(member);
            }

            return list;
         }
         case "get_friend_list":
            return new JsonArray();
         case "get_stranger_info": {
            long uid = params.has("user_id") ? params.get("user_id").getAsLong() : 0L;
            JsonObject data = new JsonObject();
            data.addProperty("user_id", uid);
            data.addProperty("nickname", this.players.nameFor(uid));
            return data;
         }
         case "can_send_image":
         case "can_send_record": {
            JsonObject data = new JsonObject();
            data.addProperty("yes", false);
            return data;
         }
         default:
            LOGGER.info("[mc-astrbot-bridge] unhandled action {}", action);
            return JsonNull.INSTANCE;
      }
   }

   private static String extractText(JsonElement message) {
      if (message == null) {
         return "";
      }

      if (message.isJsonPrimitive()) {
         return message.getAsString();
      }

      if (!message.isJsonArray()) {
         return "";
      }

      StringBuilder sb = new StringBuilder();

      for (JsonElement element : message.getAsJsonArray()) {
         if (element.isJsonObject()) {
            JsonObject segment = element.getAsJsonObject();
            String type = segment.has("type") ? segment.get("type").getAsString() : "";
            if ("text".equals(type) && segment.has("data") && segment.get("data").isJsonObject()) {
               JsonObject data = segment.getAsJsonObject("data");
               if (data.has("text")) {
                  sb.append(data.get("text").getAsString());
               }
            }
         }
      }

      return sb.toString();
   }

   private final class Listener implements WebSocket.Listener {
      private final CountDownLatch closed;
      private final StringBuilder textBuffer = new StringBuilder();
      private boolean droppingText;

      private Listener(CountDownLatch closed) {
         this.closed = closed;
      }

      @Override
      public void onOpen(WebSocket ws) {
         OneBotClient.this.connected = true;
         OneBotClient.LOGGER.info("[mc-astrbot-bridge] AstrBot connected: {}", OneBotClient.this.config.astrbotUrl);
         ws.request(1L);
         // Pending events are sent by the scheduled pump. Do not flush from onOpen: the socket
         // field is assigned by the connection loop after the opening handshake completes.
      }

      @Override
      public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
         try {
            if (this.droppingText || data.length() > MAX_TEXT_MESSAGE_CHARS - this.textBuffer.length()) {
               if (!this.droppingText) {
                  OneBotClient.LOGGER.warn("[mc-astrbot-bridge] AstrBot message too large, dropping it");
               }

               this.droppingText = true;
               this.textBuffer.setLength(0);
               if (last) {
                  this.droppingText = false;
               }
            } else {
               this.textBuffer.append(data);
               if (last) {
                  String text = this.textBuffer.toString();
                  this.textBuffer.setLength(0);
                  OneBotClient.this.handleMessage(ws, text);
               }
            }
         } catch (Exception e) {
            this.clearTextBuffer();
            OneBotClient.LOGGER.warn("[mc-astrbot-bridge] Bad AstrBot message: {}", e.toString());
         }

         ws.request(1L);
         return null;
      }

      @Override
      public CompletionStage<?> onClose(WebSocket ws, int statusCode, String reason) {
         this.clearTextBuffer();
         OneBotClient.this.connected = false;
         OneBotClient.LOGGER.info("[mc-astrbot-bridge] AstrBot closed ({} {}), reconnecting", statusCode, reason);
         this.closed.countDown();
         return null;
      }

      @Override
      public void onError(WebSocket ws, Throwable error) {
         this.clearTextBuffer();
         OneBotClient.this.connected = false;
         OneBotClient.LOGGER.warn("[mc-astrbot-bridge] AstrBot error: {}", error.toString());
         this.closed.countDown();
      }

      private void clearTextBuffer() {
         this.textBuffer.setLength(0);
         this.droppingText = false;
      }
   }
}
