package com.example.automine;

import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.fluid.FluidState;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.HashSet;
import java.util.Set;

/**
 * Логика автокопания:
 * 1) ищет ближайший выбранный блок в радиусе;
 * 2) если он в досягаемости, поворачивается к нему и копает (мешающие блоки на пути тоже);
 * 3) если далеко, прокладывает тоннель 1x2 в его сторону;
 * 4) если целей нет, копает тоннель вперёд (если включено в меню).
 * Безопасность: стоп при лаве/воде впереди, обрыве, уроне, низком здоровье, полном инвентаре.
 */
public class Miner {
	public static boolean active;

	private static final double REACH = 4.3;
	private static final float MIN_HEALTH = 8f;
	private static final float MAX_TURN = 30f;

	private static final Set<Block> targets = new HashSet<>();
	private static final Set<BlockPos> blacklist = new HashSet<>();
	private static BlockPos target, breaking, lastFeet = BlockPos.ORIGIN;
	private static Direction tunnelDir = Direction.NORTH;
	private static int targetTicks, scanCooldown, tunneled, mined;
	private static float lastHealth;

	public static int mined() { return mined; }

	public static void msg(String s) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player != null) mc.player.sendMessage(net.minecraft.text.Text.literal("[AutoMiner] " + s), false);
	}

	public static void toggle(MinecraftClient mc) {
		if (active) stop("остановлено вручную"); else start(mc);
	}

	public static void start(MinecraftClient mc) {
		ClientPlayerEntity p = mc.player;
		if (p == null) return;
		targets.clear();
		for (Groups.Group g : Groups.ALL) {
			if (!MinerConfig.groups.contains(g.key())) continue;
			for (Block b : Registries.BLOCK) if (g.test().test(b.getDefaultState())) targets.add(b);
		}
		for (String id : MinerConfig.custom) {
			Block b = Registries.BLOCK.get(Identifier.of(id));
			if (b != Blocks.AIR) targets.add(b);
		}
		if (targets.isEmpty()) { msg("Выбери хотя бы один блок в меню (/miner)."); return; }
		blacklist.clear();
		target = null; breaking = null;
		tunnelDir = p.getHorizontalFacing();
		lastFeet = p.getBlockPos();
		tunneled = 0; mined = 0; scanCooldown = 0; targetTicks = 0;
		lastHealth = p.getHealth();
		active = true;
		msg("Запущено (видов блоков: " + targets.size() + "). Остановить: /miner stop");
	}

	public static void stop(String reason) {
		if (!active) return;
		active = false;
		release(MinecraftClient.getInstance());
		msg("Остановлено: " + reason + ". Добыто целей: " + mined);
	}

	private static void release(MinecraftClient mc) {
		mc.options.forwardKey.setPressed(false);
		if (mc.interactionManager != null) mc.interactionManager.cancelBlockBreaking();
		breaking = null;
	}

	public static void tick(MinecraftClient mc) {
