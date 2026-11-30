package com.example.fastbuild;

import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.*;

/** Запись: запоминает позиции, куда ты ставишь блоки, а в конце читает их финальное состояние из мира. */
public class Recorder {
	public static boolean active;
	public static String name = "schem";
	public static BlockPos origin = BlockPos.ORIGIN;

	private record Pending(BlockPos pos, Item item, int tick) {}

	private static final Set<BlockPos> touched = new LinkedHashSet<>();
	private static final List<Pending> pending = new ArrayList<>();
	private static int tick;

	public static void start(String n, BlockPos o) {
		name = n; origin = o; active = true;
		touched.clear(); pending.clear(); tick = 0;
	}

	public static int count() { return touched.size(); }

	public static ActionResult onUse(PlayerEntity player, World world, Hand hand, BlockHitResult hit) {
		if (!active || !world.isClient()) return ActionResult.PASS;
		ItemStack stack = player.getStackInHand(hand);
		if (!(stack.getItem() instanceof BlockItem)) return ActionResult.PASS;
		ItemPlacementContext ctx = new ItemPlacementContext(player, hand, stack, hit);
		pending.add(new Pending(ctx.getBlockPos().toImmutable(), stack.getItem(), tick));
		return ActionResult.PASS;
	}

	public static void tick(MinecraftClient mc) {
		if (!active || mc.world == null) return;
		tick++;
		Iterator<Pending> it = pending.iterator();
		while (it.hasNext()) {
			Pending p = it.next();
			if (tick - p.tick() < 3) continue; // ждём ответ сервера
			it.remove();
			BlockState st = mc.world.getBlockState(p.pos());
			if (!st.isAir() && st.getBlock().asItem() == p.item()) touched.add(p.pos());
		}
	}

	public static Schematic finish(ClientWorld world) {
		active = false;
		Schematic s = new Schematic();
		for (BlockPos pos : touched) {
			BlockState st = world.getBlockState(pos);
			if (st.isAir()) continue; // сломал позже — не берём
			s.blocks.add(Schematic.entry(pos.subtract(origin), st));
		}
		pending.clear();
		return s;
	}
}
