package com.ruokon9.mcastrbotbridge;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import java.util.List;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.commands.arguments.SerializableArgument;
import net.minecraft.commands.arguments.StringArgument;
import org.junit.jupiter.api.Test;

/**
 * Builds the client command tree without starting a client. This catches the Minecraft 26.4
 * requirement that command arguments come from Minecraft's serializable argument types instead
 * of raw Brigadier argument types (which can compile but crash once a world is loaded).
 */
class BridgeCommandsTest {
   @Test
   void commandTreeUsesMinecraft264StringArguments() {
      CommandDispatcher<FabricClientCommandSource> dispatcher = new CommandDispatcher<>();
      dispatcher.register(BridgeCommands.build());

      CommandNode<FabricClientCommandSource> mcastrbot = dispatcher.getRoot().getChild("mcastrbot");
      assertNotNull(mcastrbot, "missing /mcastrbot root");
      assertInstanceOf(LiteralCommandNode.class, mcastrbot);
      for (String subcommand : List.of("status", "on", "off", "reconnect", "reload", "players", "help", "set")) {
         assertNotNull(mcastrbot.getChild(subcommand), "missing /mcastrbot subcommand: " + subcommand);
      }

      CommandNode<FabricClientCommandSource> set = mcastrbot.getChild("set");
      CommandNode<FabricClientCommandSource> key = set.getChild("key");
      assertNotNull(key, "missing key argument");
      assertInstanceOf(ArgumentCommandNode.class, key);
      ArgumentType<?> keyType = ((ArgumentCommandNode<?, ?>) key).getType();
      assertInstanceOf(StringArgument.Word.class, unwrap(keyType));

      CommandNode<FabricClientCommandSource> value = key.getChild("value");
      assertNotNull(value, "missing value argument");
      assertInstanceOf(ArgumentCommandNode.class, value);
      ArgumentType<?> valueType = ((ArgumentCommandNode<?, ?>) value).getType();
      assertInstanceOf(StringArgument.Greedy.class, unwrap(valueType));

      assertTrue(
         keyType.getClass().getName().startsWith("net.minecraft.commands.arguments."),
         "key argument is not a Minecraft 26.4 serializable argument: " + keyType.getClass().getName()
      );
      assertTrue(
         valueType.getClass().getName().startsWith("net.minecraft.commands.arguments."),
         "value argument is not a Minecraft 26.4 serializable argument: " + valueType.getClass().getName()
      );
   }

   @SuppressWarnings({"rawtypes", "unchecked"})
   private static SerializableArgument<?> unwrap(ArgumentType<?> type) {
      return SerializableArgument.unwrapOrThrow((ArgumentType) type);
   }
}
