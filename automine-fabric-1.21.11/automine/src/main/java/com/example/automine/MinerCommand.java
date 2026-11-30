package com.example.automine;

import com.mojang.brigadier.CommandDispatcher;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.block.Block;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.BlockItem;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;

public class MinerCommand {
	public static void register(CommandDispatcher<FabricClientCommandSource> d) {
		d.register(ClientCommandManager.literal("miner")
			.executes(c -> {
				MinecraftClient mc = MinecraftClient.getInstance();
				mc.send(() -> mc.setScreen(new MinerScreen())); // открываем после закрытия чата
				return 1;
			})
			.then(ClientCommandManager.literal("start").executes(c -> {
				Miner.start(MinecraftClient.getInstance());
				return 1;
			}))
			.then(ClientCommandManager.literal("stop").executes(c -> {
				if (Miner.active) Miner.stop("остановлено командой");
				else c.getSource().sendFeedback(Text.literal("[AutoMiner] Не запущено."));
				return 1;
			}))
			.then(ClientCommandManager.literal("add").executes(c -> {
				MinecraftClient mc = MinecraftClient.getInstance();
				Block b = null;
				if (mc.crosshairTarget instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK && mc.world != null) {
					b = mc.world.getBlockState(hit.getBlockPos()).getBlock();
				} else if (mc.player != null && mc.player.getMainHandStack().getItem() instanceof BlockItem bi) {
					b = bi.getBlock();
				}
				if (b == null) {
					c.getSource().sendFeedback(Text.literal("[AutoMiner] Посмотри на блок или возьми блок в руку."));
					return 0;
				}
				MinerConfig.custom.add(Registries.BLOCK.getId(b).toString());
				MinerConfig.save();
				c.getSource().sendFeedback(Text.literal("[AutoMiner] Добавлен: " + b.getName().getString()));
				return 1;
			}))
			.then(ClientCommandManager.literal("clear").executes(c -> {
				MinerConfig.custom.clear();
				MinerConfig.save();
				c.getSource().sendFeedback(Text.literal("[AutoMiner] Свои блоки очищены."));
				return 1;
			}))
			.then(ClientCommandManager.literal("status").executes(c -> {
				c.getSource().sendFeedback(Text.literal("[AutoMiner] " + (Miner.active
					? "Работает, добыто: " + Miner.mined() : "Остановлен")
					+ ". Группы: " + MinerConfig.groups + ", свои: " + MinerConfig.custom));
				return 1;
			}))
		);
	}
}
