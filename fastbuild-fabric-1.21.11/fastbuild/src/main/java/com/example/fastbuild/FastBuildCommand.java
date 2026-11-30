package com.example.fastbuild;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

public class FastBuildCommand {
	public static void register(CommandDispatcher<FabricClientCommandSource> d) {
		d.register(ClientCommandManager.literal("fb")
			.then(ClientCommandManager.literal("record")
				.then(ClientCommandManager.literal("start")
					.executes(c -> start(c.getSource(), "schem"))
					.then(ClientCommandManager.argument("name", StringArgumentType.word())
						.executes(c -> start(c.getSource(), StringArgumentType.getString(c, "name")))))
				.then(ClientCommandManager.literal("stop").executes(c -> stop(c.getSource()))))
			.then(ClientCommandManager.literal("build")
				.then(ClientCommandManager.argument("name", StringArgumentType.word())
					.executes(c -> build(c.getSource(), StringArgumentType.getString(c, "name"), null))
					.then(ClientCommandManager.argument("x", IntegerArgumentType.integer())
						.then(ClientCommandManager.argument("y", IntegerArgumentType.integer())
							.then(ClientCommandManager.argument("z", IntegerArgumentType.integer())
								.executes(c -> build(c.getSource(), StringArgumentType.getString(c, "name"),
									new BlockPos(IntegerArgumentType.getInteger(c, "x"),
										IntegerArgumentType.getInteger(c, "y"),
										IntegerArgumentType.getInteger(c, "z")))))))))
			.then(ClientCommandManager.literal("cancel").executes(c -> {
				Builder.cancel();
				c.getSource().sendFeedback(Text.literal("[FastBuild] Постройка остановлена."));
				return 1;
			}))
			.then(ClientCommandManager.literal("speed")
				.then(ClientCommandManager.argument("n", IntegerArgumentType.integer(1, 100)).executes(c -> {
					Builder.speed = IntegerArgumentType.getInteger(c, "n");
					c.getSource().sendFeedback(Text.literal("[FastBuild] Скорость: " + Builder.speed + " блоков/тик" + (Builder.quiet ? " (в тихом режиме максимум 4)" : "")));
					return 1;
				})))
			.then(ClientCommandManager.literal("quiet")
				.then(ClientCommandManager.argument("on", BoolArgumentType.bool()).executes(c -> {
					Builder.quiet = BoolArgumentType.getBool(c, "on");
					c.getSource().sendFeedback(Text.literal("[FastBuild] Тихий режим: " + (Builder.quiet ? "ВКЛ" : "ВЫКЛ")));
					return 1;
				})))
			.then(ClientCommandManager.literal("list").executes(c -> {
				c.getSource().sendFeedback(Text.literal("[FastBuild] Схемы: " + Schematic.list()));
				return 1;
			}))
			.then(ClientCommandManager.literal("status").executes(c -> {
				c.getSource().sendFeedback(Text.literal("[FastBuild] " + (Recorder.active
					? "Запись '" + Recorder.name + "': " + Recorder.count() + " блоков"
					: Builder.active ? Builder.status() : "Ничего не происходит.")));
				return 1;
			}))
		);
	}

	private static int start(FabricClientCommandSource src, String name) {
		Recorder.start(name, src.getPlayer().getBlockPos());
		src.sendFeedback(Text.literal("[FastBuild] Запись '" + name + "' началась. Точка старта = где ты стоишь. Строй, потом /fb record stop"));
		return 1;
	}

	private static int stop(FabricClientCommandSource src) {
		if (!Recorder.active) {
			src.sendFeedback(Text.literal("[FastBuild] Запись не идёт."));
			return 0;
		}
		try {
			Schematic s = Recorder.finish(MinecraftClient.getInstance().world);
			s.save(Recorder.name);
			src.sendFeedback(Text.literal("[FastBuild] Сохранено '" + Recorder.name + "': " + s.blocks.size() + " блоков."));
			return 1;
		} catch (Exception e) {
			src.sendFeedback(Text.literal("[FastBuild] Ошибка сохранения: " + e.getMessage()));
			return 0;
		}
	}

	private static int build(FabricClientCommandSource src, String name, BlockPos origin) {
		try {
			Schematic s = Schematic.load(name);
			BlockPos o = origin != null ? origin : src.getPlayer().getBlockPos();
			Builder.start(s, o);
			src.sendFeedback(Text.literal("[FastBuild] Строю '" + name + "' (" + s.blocks.size()
				+ " блоков) от " + o.toShortString() + ". Ходи рядом с постройкой."));
			return 1;
		} catch (Exception e) {
			src.sendFeedback(Text.literal("[FastBuild] " + e.getMessage()));
			return 0;
		}
	}
}
