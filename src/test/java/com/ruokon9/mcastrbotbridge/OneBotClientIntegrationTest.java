package com.ruokon9.mcastrbotbridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.java_websocket.WebSocket;
import org.java_websocket.enums.Opcode;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.server.WebSocketServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Exercises the OneBot client against a local mock AstrBot endpoint. No Minecraft client,
 * AstrBot instance or network access is required.
 */
@Timeout(20)
class OneBotClientIntegrationTest {
   private Path tempDir;
   private BridgeConfig config;
   private CapturingSendQueue sendQueue;
   private OneBotClient client;
   private MockAstrBotServer server;

   @BeforeEach
   void setUp() throws Exception {
      this.tempDir = Files.createTempDirectory("mcastrbot-test-");
      this.server = new MockAstrBotServer(findFreePort());
      this.server.start();
      assertTrue(this.server.started.await(5, TimeUnit.SECONDS), "mock AstrBot did not start");

      this.config = new BridgeConfig();
      this.config.astrbotUrl = "ws://127.0.0.1:" + this.server.getPort() + "/ws";
      this.config.astrbotToken = "";
      this.config.selfId = 10000L;
      this.config.botNickname = "TestBot";
      this.config.groupId = 100000L;
      this.config.groupName = "Test Group";
      this.config.botPlayerName = "TestBot";
      this.config.sendThrottleMs = 0L;
      this.config.chatThrottleMs = 20L;
      this.config.reconnectDelayMs = 200L;
      this.config.maxQueue = 200;
      this.config.logChat = true;

      this.sendQueue = new CapturingSendQueue(this.config);
      this.client = new OneBotClient(
         this.config,
         new PlayerMap(this.tempDir.resolve("players.json")),
         this.sendQueue
      );
      this.client.start();
   }

   @AfterEach
   void tearDown() throws Exception {
      // Keep leftover client threads asleep instead of retrying against a stopped test server.
      this.config.reconnectDelayMs = 60_000L;
      if (this.server != null) {
         try {
            this.server.stop(1_000);
         } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
         }
      }
   }

   @Test
   void chatEventsKeepTheOriginalGroupEventShape() throws Exception {
      awaitNewConnection();

      this.client.onChat("TestPlayer", "hello from the bridge");

      String frame = this.server.messages.poll(5, TimeUnit.SECONDS);
      assertNotNull(frame, "chat event was not forwarded");
      JsonObject event = JsonParser.parseString(frame).getAsJsonObject();
      assertEquals("message", event.get("post_type").getAsString());
      assertEquals("group", event.get("message_type").getAsString());
      assertEquals("normal", event.get("sub_type").getAsString());
      assertEquals(10000L, event.get("self_id").getAsLong());
      assertEquals(100000L, event.get("group_id").getAsLong());
      assertEquals("Test Group", event.get("group_name").getAsString());
      assertEquals(10001L, event.get("user_id").getAsLong());
      assertEquals("hello from the bridge", event.get("raw_message").getAsString());
      assertEquals("TestPlayer", event.get("sender").getAsJsonObject().get("nickname").getAsString());
      assertEquals(
         "hello from the bridge",
         event.getAsJsonArray("message").get(0).getAsJsonObject().getAsJsonObject("data").get("text").getAsString()
      );
      assertTrue(awaitCondition(() -> this.client.eventsOut() == 1L, 5_000), "eventsOut was not incremented");
   }

   @Test
   void fragmentedApiRequestIsReassembledAndAnswered() throws Exception {
      WebSocket connection = awaitNewConnection();
      String replyText = "分片回复测试";
      String request = "{\"action\":\"send_msg\",\"params\":{\"message\":[{\"type\":\"text\",\"data\":{\"text\":\""
         + replyText
         + "\"}}]},\"echo\":\"fragment-1\"}";

      sendFragmented(connection, request, 3);

      assertEquals(replyText, this.sendQueue.offers.poll(5, TimeUnit.SECONDS), "fragmented reply was not queued");
      assertEquals(1L, this.client.repliesOut());

      JsonObject response = awaitResponse("fragment-1");
      assertEquals("ok", response.get("status").getAsString());
      assertEquals(0, response.get("retcode").getAsInt());
      assertNotNull(response.getAsJsonObject("data").get("message_id"));
   }

   @Test
   void restartWakesTheConnectionLoopAndReconnects() throws Exception {
      awaitNewConnection();

      this.client.restart();

      WebSocket secondConnection = this.server.connections.poll(5, TimeUnit.SECONDS);
      assertNotNull(secondConnection, "client did not reconnect after restart()");
      assertTrue(awaitCondition(this.client::isConnected, 5_000), "client did not report connected after restart");

      secondConnection.send("{\"action\":\"get_login_info\",\"echo\":\"after-restart\"}");
      JsonObject response = awaitResponse("after-restart");
      assertEquals(10000L, response.getAsJsonObject("data").get("user_id").getAsLong());
      assertEquals("TestBot", response.getAsJsonObject("data").get("nickname").getAsString());
   }

   @Test
   void rapidApiCallsAreAllAnswered() throws Exception {
      WebSocket connection = awaitNewConnection();
      int count = 40;
      for (int i = 0; i < count; i++) {
         connection.send("{\"action\":\"get_login_info\",\"echo\":\"rapid-" + i + "\"}");
      }

      Set<String> answered = new HashSet<>();
      long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
      while (answered.size() < count && System.nanoTime() < deadline) {
         String frame = this.server.messages.poll(500, TimeUnit.MILLISECONDS);
         if (frame == null) {
            continue;
         }

         JsonObject response = JsonParser.parseString(frame).getAsJsonObject();
         assertEquals("ok", response.get("status").getAsString());
         answered.add(response.get("echo").getAsString());
      }

      assertEquals(count, answered.size(), "some API responses were lost");
   }

   private WebSocket awaitNewConnection() throws InterruptedException {
      WebSocket connection = this.server.connections.poll(5, TimeUnit.SECONDS);
      assertNotNull(connection, "client did not connect to mock AstrBot");
      assertTrue(awaitCondition(this.client::isConnected, 5_000), "client did not report connected");
      return connection;
   }

   private JsonObject awaitResponse(String echo) throws InterruptedException {
      long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
      while (System.nanoTime() < deadline) {
         String frame = this.server.messages.poll(200, TimeUnit.MILLISECONDS);
         if (frame == null) {
            continue;
         }

         JsonObject response = JsonParser.parseString(frame).getAsJsonObject();
         if (response.has("echo") && echo.equals(response.get("echo").getAsString())) {
            return response;
         }
      }

      fail("no response for echo " + echo);
      return null;
   }

   private static void sendFragmented(WebSocket connection, String json, int fragmentCount)
      throws InterruptedException {
      int length = json.length();
      for (int i = 0; i < fragmentCount; i++) {
         int from = length * i / fragmentCount;
         int to = length * (i + 1) / fragmentCount;
         boolean last = i == fragmentCount - 1;
         // Java-WebSocket uses Opcode.TEXT for every fragment and emits continuation frames itself.
         connection.sendFragmentedFrame(
            Opcode.TEXT,
            ByteBuffer.wrap(json.substring(from, to).getBytes(StandardCharsets.UTF_8)),
            last
         );
      }
   }

   private static boolean awaitCondition(BooleanSupplier condition, long timeoutMs) throws InterruptedException {
      long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
      while (System.nanoTime() < deadline) {
         if (condition.getAsBoolean()) {
            return true;
         }

         Thread.sleep(10L);
      }

      return condition.getAsBoolean();
   }

   private static int findFreePort() throws IOException {
      try (ServerSocket socket = new ServerSocket(0)) {
         return socket.getLocalPort();
      }
   }

   private static final class CapturingSendQueue extends SendQueue {
      private final BlockingQueue<String> offers = new LinkedBlockingQueue<>();

      private CapturingSendQueue(BridgeConfig config) {
         super(config);
      }

      @Override
      public void offer(String message) {
         this.offers.add(message);
      }
   }

   private static final class MockAstrBotServer extends WebSocketServer {
      private final CountDownLatch started = new CountDownLatch(1);
      private final BlockingQueue<WebSocket> connections = new LinkedBlockingQueue<>();
      private final BlockingQueue<String> messages = new LinkedBlockingQueue<>();

      private MockAstrBotServer(int port) {
         super(new InetSocketAddress("127.0.0.1", port));
         this.setReuseAddr(true);
         this.setConnectionLostTimeout(0);
      }

      @Override
      public void onStart() {
         this.started.countDown();
      }

      @Override
      public void onOpen(WebSocket connection, ClientHandshake handshake) {
         this.connections.add(connection);
      }

      @Override
      public void onClose(WebSocket connection, int code, String reason, boolean remote) {
      }

      @Override
      public void onMessage(WebSocket connection, String message) {
         this.messages.add(message);
      }

      @Override
      public void onError(WebSocket connection, Exception exception) {
         // Connection resets during the restart test are expected; assertions cover the outcome.
      }
   }
}
