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

		float yaw = switch (dir) {
			case SOUTH -> 0f;
			case WEST -> 90f;
			case NORTH -> 180f;
			case EAST -> -90f;
			default -> p.getYaw();
		};
