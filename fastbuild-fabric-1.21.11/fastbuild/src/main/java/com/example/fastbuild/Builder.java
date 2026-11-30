package com.example.fastbuild;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.enums.SlabType;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.state.property.Properties;
import net.minecraft.state.property.Property;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.world.RaycastContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.*;

/**
 * Быстрая постройка обычными пакетами размещения (как будто ты кликаешь по блокам).
 * Ставит всё, что в зоне досягаемости, до N блоков за тик. Нужно ходить рядом с постройкой.
 */
public class Builder {
	private static final Random RNG = new Random();
	/** Тихий режим: меньше досягаемость, пауза между пачками, только видимые грани, случайная точка клика. */
	public static boolean quiet = true;
	private static int nextTick;

	private static double reach() { return quiet ? 3.8 : 4.4; }
	private static final Set<String> CORE = Set.of(
		"facing", "half", "type", "axis", "rotation", "face", "attachment", "orientation");

	private static class Task {
		BlockPos pos; BlockState target; int attempts; int placedTick;
	}

	private static final List<Task> pending = new ArrayList<>();
	private static final List<Task> verifying = new ArrayList<>();
	private static final Set<Item> warned = new HashSet<>();

	public static boolean active;
	public static int speed = 3; // блоков за тик (в тихом режиме максимум 4)
	private static int tick, done, failed, total, msgTimer;

	public static void start(Schematic s, BlockPos origin) {
		pending.clear(); verifying.clear(); warned.clear();
		done = 0; failed = 0; tick = 0; msgTimer = 0; nextTick = 0;
		for (Schematic.Entry e : s.blocks) {
			Task t = new Task();
			t.pos = origin.add(e.x, e.y, e.z);
			t.target = s.toState(e);
			pending.add(t);
		}
		pending.sort(Comparator.<Task>comparingInt(t -> t.pos.getY())
			.thenComparingInt(t -> t.pos.getX()).thenComparingInt(t -> t.pos.getZ()));
		total = pending.size();
		active = true;
	}

	public static void cancel() { active = false; pending.clear(); verifying.clear(); }

	public static String status() {
		return "Построено " + done + "/" + total + ", осталось " + (pending.size() + verifying.size()) + ", ошибок " + failed;
	}

	public static void tick(MinecraftClient mc) {
		if (!active) return;
		ClientPlayerEntity p = mc.player;
		ClientWorld w = mc.world;
		if (p == null || w == null || mc.interactionManager == null || mc.getNetworkHandler() == null) {
			active = false; return;
		}
		tick++;

		// Проверка уже поставленных блоков (сервер мог отклонить)
		Iterator<Task> vi = verifying.iterator();
		while (vi.hasNext()) {
			Task t = vi.next();
			if (tick - t.placedTick < 12) continue;
			vi.remove();
			if (matchesCore(w.getBlockState(t.pos), t.target)) done++;
			else if (++t.attempts < 4) pending.add(t);
			else failed++;
		}

		if (mc.currentScreen == null) placePass(mc, p, w);

		if (pending.isEmpty() && verifying.isEmpty()) {
			FastBuildClient.msg("Готово! " + status());
			active = false;
			return;
		}
		if (++msgTimer >= 100) {
			msgTimer = 0;
			FastBuildClient.msg(status() + ". Подойди ближе к недостроенным местам.");
		}
	}

	private static void placePass(MinecraftClient mc, ClientPlayerEntity p, ClientWorld w) {
		if (tick < nextTick) return;
		int cap = quiet ? Math.min(speed, 4) : speed;
		int placed = 0;
		Vec3d eye = p.getEyePos();
		Iterator<Task> it = pending.iterator();
		while (it.hasNext() && placed < cap) {
			Task t = it.next();
			BlockPos pos = t.pos;
			if (!w.getChunkManager().isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)) continue;

			BlockState cur = w.getBlockState(pos);
			if (matchesCore(cur, t.target)) { it.remove(); done++; continue; }
			if (eye.distanceTo(Vec3d.ofCenter(pos)) > reach()) continue;

			Block tb = t.target.getBlock();
			Item item = tb.asItem();
			if (item == Items.AIR) { it.remove(); failed++; continue; }

			boolean dbl = isDoubleSlab(t.target);
			boolean second = dbl && cur.isOf(tb) && cur.get(SlabBlock.TYPE) == SlabType.BOTTOM;
			if (!second && !cur.isReplaceable()) continue;

			if (!ensureHeld(mc, p, item)) {
				if (warned.add(item)) FastBuildClient.msg("Нет в инвентаре: " + item.getName().getString());
				continue;
			}

			boolean ok;
			if (second) ok = clickSlabTop(mc, p, pos);
			else ok = tryPlace(mc, p, w, pos, dbl ? t.target.with(SlabBlock.TYPE, SlabType.BOTTOM) : t.target);

			if (ok) {
				placed++;
				if (!(dbl && !second)) { // у двойной плиты после первой половины ставим вторую
					it.remove();
					t.placedTick = tick;
					verifying.add(t);
				}
			}
		}
		if (quiet && placed > 0) nextTick = tick + 1 + RNG.nextInt(3); // небольшие случайные паузы
	}

	private static boolean isDoubleSlab(BlockState s) {
		return s.getBlock() instanceof SlabBlock && s.get(SlabBlock.TYPE) == SlabType.DOUBLE;
	}

	private static boolean clickSlabTop(MinecraftClient mc, ClientPlayerEntity p, BlockPos pos) {
		BlockHitResult hit = new BlockHitResult(new Vec3d(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5),
			Direction.UP, pos, false);
		return mc.interactionManager.interactBlock(p, Hand.MAIN_HAND, hit).isAccepted();
	}

	/** Совпадение блока и "направленных" свойств (подключения заборов и т.п. считает игра сама). */
	static boolean matchesCore(BlockState a, BlockState b) {
		if (a.getBlock() != b.getBlock()) return false;
		for (Property<?> p : b.getProperties()) {
			if (!CORE.contains(p.getName())) continue;
			if (!a.contains(p)) return false;
			if (!a.get(p).equals(b.get(p))) return false;
		}
		return true;
	}

	private static boolean hasCore(BlockState s) {
		for (Property<?> p : s.getProperties()) if (CORE.contains(p.getName())) return true;
		return false;
	}

	private static boolean unsafeToClick(BlockState s) {
		return s.hasBlockEntity() || s.isIn(BlockTags.DOORS) || s.isIn(BlockTags.TRAPDOORS)
			|| s.isIn(BlockTags.BUTTONS) || s.isIn(BlockTags.FENCE_GATES) || s.isIn(BlockTags.BEDS)
			|| s.isIn(BlockTags.ANVIL) || s.isOf(Blocks.CRAFTING_TABLE) || s.isOf(Blocks.LEVER)
			|| s.isOf(Blocks.NOTE_BLOCK) || s.isOf(Blocks.CAKE);
	}

	/** Кладёт нужный блок в руку: хотбар → инвентарь → (в креативе) выдаёт сам. */
	private static boolean ensureHeld(MinecraftClient mc, ClientPlayerEntity p, Item item) {
		PlayerInventory inv = p.getInventory();
		if (p.getMainHandStack().isOf(item)) return true;
		for (int i = 0; i < 9; i++) {
			if (inv.getStack(i).isOf(item)) { inv.setSelectedSlot(i); return true; }
		}
		if (p.isCreative()) {
			mc.interactionManager.clickCreativeStack(new ItemStack(item), 36 + inv.getSelectedSlot());
			return true;
		}
		for (int i = 9; i < 36; i++) {
			if (inv.getStack(i).isOf(item)) {
				mc.interactionManager.clickSlot(p.playerScreenHandler.syncId, i, inv.getSelectedSlot(),
					SlotActionType.SWAP, p);
				return true;
			}
		}
		return false;
	}

	private static boolean tryPlace(MinecraftClient mc, ClientPlayerEntity p, ClientWorld w, BlockPos pos, BlockState want) {
		Block block = want.getBlock();
		Item item = block.asItem();

		// Настенные варианты (факел на стене, табличка): кликаем по стене напрямую
		if (item instanceof BlockItem bi && bi.getBlock() != block && want.contains(Properties.HORIZONTAL_FACING)) {
			Direction f = want.get(Properties.HORIZONTAL_FACING);
			BlockPos nb = pos.offset(f.getOpposite());
			Vec3d hp = Vec3d.ofCenter(nb).add(f.getOffsetX() * 0.5, 0, f.getOffsetZ() * 0.5);
			return mc.interactionManager.interactBlock(p, Hand.MAIN_HAND, new BlockHitResult(hp, f, nb, false)).isAccepted();
		}

		float oy = p.getYaw(), op = p.getPitch();
		boolean dir = hasCore(want);
		float[] yaws;
		if (want.contains(Properties.ROTATION)) {
			yaws = new float[16];
			for (int i = 0; i < 16; i++) yaws[i] = i * 22.5f;
		} else {
			yaws = dir ? new float[]{0, 90, 180, -90} : new float[]{oy};
		}
		float[] pitches = dir ? new float[]{0, 90, -90} : new float[]{op};

		ItemStack stack = p.getMainHandStack();
		Vec3d eye = p.getEyePos();

		for (Direction d : Direction.values()) {
			BlockPos nb = pos.offset(d);
			BlockState nbs = w.getBlockState(nb);
			if (nbs.isAir() || nbs.isReplaceable() || !nbs.getFluidState().isEmpty() || unsafeToClick(nbs)) continue;
			Direction face = d.getOpposite();
			boolean horiz = face.getAxis().isHorizontal();
			double[] ys = horiz ? new double[]{0.25, 0.75} : new double[]{0.5};

			for (double y : ys) {
				double jx = quiet && face.getOffsetX() == 0 ? (RNG.nextDouble() - 0.5) * 0.6 : 0;
				double jz = quiet && face.getOffsetZ() == 0 ? (RNG.nextDouble() - 0.5) * 0.6 : 0;
				double jy = quiet && horiz ? (RNG.nextDouble() - 0.5) * 0.2 : 0;
				Vec3d hp = Vec3d.ofCenter(nb).add(face.getOffsetX() * 0.5 + jx,
					(horiz ? (y - 0.5) : face.getOffsetY() * 0.5) + jy, face.getOffsetZ() * 0.5 + jz);
				if (eye.distanceTo(hp) > reach() + 0.5) continue;
				if (quiet) { // грань должна быть реально видна из глаз игрока
					var los = w.raycast(new RaycastContext(eye, hp, RaycastContext.ShapeType.OUTLINE,
						RaycastContext.FluidHandling.NONE, p));
					if (los.getType() == HitResult.Type.BLOCK && !los.getBlockPos().equals(nb)) continue;
				}
				BlockHitResult hit = new BlockHitResult(hp, face, nb, false);

				for (float yaw : yaws) {
					for (float pit : pitches) {
						p.setYaw(yaw); p.setPitch(pit);
						ItemPlacementContext ctx = new ItemPlacementContext(p, Hand.MAIN_HAND, stack, hit);
						if (!ctx.canPlace() || !ctx.getBlockPos().equals(pos)) continue;
						BlockState ps = block.getPlacementState(ctx);
						if (ps == null || !matchesCore(ps, want)) continue;

						// Нашли подходящий угол: сообщаем серверу взгляд и кликаем
						mc.getNetworkHandler().sendPacket(new PlayerMoveC2SPacket.LookAndOnGround(
							yaw, pit, p.isOnGround(), p.horizontalCollision));
						ActionResult r = mc.interactionManager.interactBlock(p, Hand.MAIN_HAND, hit);
						p.setYaw(oy); p.setPitch(op);
						return r.isAccepted();
					}
				}
			}
		}
		p.setYaw(oy); p.setPitch(op);
		return false;
	}
}
