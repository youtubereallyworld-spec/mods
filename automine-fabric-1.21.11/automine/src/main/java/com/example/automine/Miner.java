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
		if (!active) return;
		ClientPlayerEntity p = mc.player;
		ClientWorld w = mc.world;
		if (p == null || w == null || mc.interactionManager == null) { active = false; return; }
		if (mc.currentScreen != null) { mc.options.forwardKey.setPressed(false); return; } // пауза, пока открыто меню/чат

		if (p.getHealth() < MIN_HEALTH) { stop("мало здоровья"); return; }
		if (p.getHealth() < lastHealth - 1.5f) { stop("получен урон"); return; }
		lastHealth = p.getHealth();
		if (inventoryFull(p)) { stop("инвентарь полон"); return; }

		BlockPos feet = p.getBlockPos();
		if (!feet.equals(lastFeet)) { if (target == null) tunneled++; lastFeet = feet; }

		// цель всё ещё на месте?
		if (target != null && !targets.contains(w.getBlockState(target).getBlock())) {
			if (w.getBlockState(target).isAir()) mined++;
			target = null; breaking = null;
		}

		if (target == null && --scanCooldown <= 0) {
			scanCooldown = 10;
			target = findTarget(p, w);
			targetTicks = 0;
		}

		if (target != null) {
			if (++targetTicks > 600) { // слишком долго возимся — пропускаем
				blacklist.add(target); target = null; release(mc); return;
			}
			Vec3d eye = p.getEyePos();
			Vec3d c = Vec3d.ofCenter(target);
			if (eye.distanceTo(c) <= REACH) {
				mineToward(mc, p, w, target, true);
			} else {
				double dx = c.x - p.getX(), dz = c.z - p.getZ();
				if (Math.abs(dx) < 1.0 && Math.abs(dz) < 1.0) { // выше или ниже досягаемости
					blacklist.add(target); target = null; release(mc); return;
				}
				tunnelDir = Math.abs(dx) >= Math.abs(dz)
					? (dx > 0 ? Direction.EAST : Direction.WEST)
					: (dz > 0 ? Direction.SOUTH : Direction.NORTH);
				advance(mc, p, w, tunnelDir);
			}
			return;
		}

		// целей нет
		if (!MinerConfig.tunnel) { stop("целей не найдено"); return; }
		if (tunneled >= MinerConfig.tunnelLength) { stop("тоннель закончен"); return; }
		advance(mc, p, w, tunnelDir);
	}

	private static BlockPos findTarget(ClientPlayerEntity p, ClientWorld w) {
		BlockPos c = p.getBlockPos();
		int r = MinerConfig.radius;
		Vec3d eye = p.getEyePos();
		double best = Double.MAX_VALUE;
		BlockPos bestPos = null;
		BlockPos.Mutable m = new BlockPos.Mutable();
		for (int dx = -r; dx <= r; dx++) {
			for (int dy = -r; dy <= r; dy++) {
				for (int dz = -r; dz <= r; dz++) {
					m.set(c.getX() + dx, c.getY() + dy, c.getZ() + dz);
					if (!targets.contains(w.getBlockState(m).getBlock())) continue;
					if (blacklist.contains(m)) continue;
					double d = eye.squaredDistanceTo(Vec3d.ofCenter(m));
					if (d < best) { best = d; bestPos = m.toImmutable(); }
				}
			}
		}
		return bestPos;
	}

	/** Прокладывает тоннель 1x2 на один шаг вперёд и идёт по нему. */
	private static void advance(MinecraftClient mc, ClientPlayerEntity p, ClientWorld w, Direction dir) {
		BlockPos feet = p.getBlockPos();
		BlockPos f = feet.offset(dir), h = f.up();

		if (fluidNear(w, f, false) || fluidNear(w, h, false) || fluidNear(w, f.down(), false)) {
			stop("впереди вода или лава"); return;
		}
		for (BlockPos c : new BlockPos[]{f, h}) {
			if (solid(w, c)) { mineToward(mc, p, w, c, false); return; }
		}
		boolean floor = false;
		for (int k = 1; k <= 2; k++) if (solid(w, f.down(k))) { floor = true; break; }
		if (!floor) { stop("впереди обрыв"); return; }

		boolean aimed = rotate(p, dir.asRotation(), 10f);
		mc.options.forwardKey.setPressed(aimed);
	}

	private static void mineToward(MinecraftClient mc, ClientPlayerEntity p, ClientWorld w, BlockPos pos, boolean forTarget) {
		mc.options.forwardKey.setPressed(false);
		Vec3d eye = p.getEyePos();
		Vec3d c = Vec3d.ofCenter(pos);
		BlockHitResult hit = w.raycast(new RaycastContext(eye, c,
			RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, p));
		boolean hitBlock = hit.getType() == HitResult.Type.BLOCK;
		BlockPos bp = hitBlock ? hit.getBlockPos() : pos;
		Direction side = hitBlock ? hit.getSide() : Direction.UP;
		Vec3d aim = hitBlock ? hit.getPos() : c;

		BlockState st = w.getBlockState(bp);
		if (!canBreak(w, bp, targets.contains(st.getBlock()))) {
			if (forTarget && target != null) { blacklist.add(target); target = null; release(mc); }
			else stop("нельзя копать дальше (" + st.getBlock().getName().getString() + ")");
			return;
		}
		if (!aimAt(p, eye, aim)) return;       // ещё поворачиваемся
		if (!selectTool(p, st)) return;        // сам остановит, если нет инструмента

		if (breaking != null && !breaking.equals(bp)) mc.interactionManager.cancelBlockBreaking();
		breaking = bp;
		mc.interactionManager.updateBlockBreakingProgress(bp, side);
		p.swingHand(Hand.MAIN_HAND);
	}

	private static boolean canBreak(ClientWorld w, BlockPos bp, boolean isTargetBlock) {
		BlockState s = w.getBlockState(bp);
		if (s.getHardness(w, bp) < 0) return false;                 // бедрок и т.п.
		if (s.hasBlockEntity() && !isTargetBlock) return false;     // сундуки, спаунеры и т.п. не ломаем
		return !fluidNear(w, bp, isTargetBlock);                    // у цели опасна только лава, у остальных любая жидкость
	}

	private static boolean solid(ClientWorld w, BlockPos c) {
		return !w.getBlockState(c).getCollisionShape(w, c).isEmpty();
	}

	private static boolean fluidNear(ClientWorld w, BlockPos pos, boolean lavaOnly) {
		if (badFluid(w.getFluidState(pos), lavaOnly)) return true;
		for (Direction d : Direction.values()) {
			if (badFluid(w.getFluidState(pos.offset(d)), lavaOnly)) return true;
		}
		return false;
	}

	private static boolean badFluid(FluidState fs, boolean lavaOnly) {
		return !fs.isEmpty() && (!lavaOnly || fs.isIn(FluidTags.LAVA));
	}

	private static boolean inventoryFull(ClientPlayerEntity p) {
		PlayerInventory inv = p.getInventory();
		for (int i = 0; i < 36; i++) if (inv.getStack(i).isEmpty()) return false;
		return true;
	}

	/** Выбирает в хотбаре самый быстрый инструмент для блока (почти сломанные не берём). */
	private static boolean selectTool(ClientPlayerEntity p, BlockState st) {
		PlayerInventory inv = p.getInventory();
		int best = -1;
		float bestSpeed = 1.0f;
		for (int i = 0; i < 9; i++) {
			ItemStack s = inv.getStack(i);
			if (s.isEmpty()) continue;
			if (s.isDamageable() && s.getMaxDamage() - s.getDamage() <= 3) continue;
			float sp = s.getMiningSpeedMultiplier(st);
			if (sp > bestSpeed) { bestSpeed = sp; best = i; }
		}
		if (best >= 0) {
			if (inv.getSelectedSlot() != best) inv.setSelectedSlot(best);
			return true;
		}
		if (st.isToolRequired()) { stop("нет подходящего инструмента в хотбаре (или он почти сломан)"); return false; }
		return true;
	}

	private static boolean aimAt(ClientPlayerEntity p, Vec3d eye, Vec3d point) {
		double dx = point.x - eye.x, dy = point.y - eye.y, dz = point.z - eye.z;
		float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
		float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
		return rotate(p, yaw, pitch);
	}

	/** Плавный поворот камеры. Возвращает true, если уже смотрим куда надо. */
	private static boolean rotate(ClientPlayerEntity p, float yaw, float pitch) {
		float dy = MathHelper.wrapDegrees(yaw - p.getYaw());
		float dp = pitch - p.getPitch();
		p.setYaw(p.getYaw() + MathHelper.clamp(dy, -MAX_TURN, MAX_TURN));
		p.setPitch(MathHelper.clamp(p.getPitch() + MathHelper.clamp(dp, -MAX_TURN, MAX_TURN), -90f, 90f));
		return Math.abs(dy) < 4f && Math.abs(dp) < 4f;
	}
}
