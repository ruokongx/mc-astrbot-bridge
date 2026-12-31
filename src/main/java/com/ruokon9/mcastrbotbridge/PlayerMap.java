package com.ruokon9.mcastrbotbridge;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Map.Entry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class PlayerMap {
   private static final Logger LOGGER = LoggerFactory.getLogger("mc_astrbot_bridge");
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   private final Path path;
   private final Map<String, Long> map = new LinkedHashMap<>();

   public PlayerMap(Path path) {
      this.path = path;

      try {
         if (Files.exists(path)) {
            Map<String, Long> loaded = GSON.fromJson(
               Files.readString(path, StandardCharsets.UTF_8), (new TypeToken<LinkedHashMap<String, Long>>() {}).getType()
            );
            if (loaded != null) {
               this.map.putAll(loaded);
            }
         }
      } catch (Exception e) {
         LOGGER.warn("[mc-astrbot-bridge] Failed to read player map {}: {}", path, e.toString());
      }
   }

   public synchronized long idFor(String name, long selfId) {
      Long existing = this.map.get(name);
      if (existing != null) {
         return existing;
      }

      long id = 10001L;

      while (this.map.containsValue(id) || id == selfId) {
         id++;
      }

      this.map.put(name, id);
      this.save();
      LOGGER.info("[mc-astrbot-bridge] mapped player {} -> {}", name, id);
      return id;
   }

   public synchronized String nameFor(long id) {
      for (Entry<String, Long> entry : this.map.entrySet()) {
         if (entry.getValue() == id) {
            return entry.getKey();
         }
      }

      return String.valueOf(id);
   }

   public synchronized Map<String, Long> entries() {
      return Collections.unmodifiableMap(new LinkedHashMap<>(this.map));
   }

   public synchronized boolean remove(String name) {
      if (this.map.remove(name) != null) {
         this.save();
         LOGGER.info("[mc-astrbot-bridge] removed player mapping {}", name);
         return true;
      } else {
         return false;
      }
   }

   public synchronized int size() {
      return this.map.size();
   }

   private void save() {
      try {
         if (this.path.getParent() != null) {
            Files.createDirectories(this.path.getParent());
         }

         Files.writeString(this.path, GSON.toJson(this.map), StandardCharsets.UTF_8);
      } catch (IOException e) {
         LOGGER.warn("[mc-astrbot-bridge] Failed to write player map {}: {}", this.path, e.toString());
      }
   }
}
