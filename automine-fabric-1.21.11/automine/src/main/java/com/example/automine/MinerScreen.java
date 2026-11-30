package com.example.automine;

import net.minecraft.block.Block;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.ArrayList;
import java.util.List;

/** Меню мода: выбор блоков, радиус, тоннель, запуск. */
public class MinerScreen extends Screen {
	private record Icon(int x, int y, Item item) {}

	private final List<Icon> icons = new ArrayList<>();

	public MinerScreen() { super(Text.literal("AutoMiner")); }

	@Override
	protected void init() {
		icons.clear();
		int cols = 4, bw = 100, bh = 20, gap = 4;
		int totalW = cols * bw + (cols - 1) * gap;
		int x0 = (width - totalW) / 2;
		int y = 30;

		List<Groups.Group> gs = Groups.ALL;
		for (int i = 0; i < gs.size(); i++) {
			Groups.Group g = gs.get(i);
			int cx = x0 + (i % cols) * (bw + gap), cy = y + (i / cols) * (bh + gap);
			boolean sel = MinerConfig.groups.contains(g.key());
			Text label = Text.literal("     " + g.name()).formatted(sel ? Formatting.GREEN : Formatting.GRAY);
			addDrawableChild(ButtonWidget.builder(label, b -> {
				if (!MinerConfig.groups.remove(g.key())) MinerConfig.groups.add(g.key());
				MinerConfig.save();
				clearAndInit();
			}).dimensions(cx, cy, bw, bh).build());
			icons.add(new Icon(cx + 4, cy + 2, g.icon()));
		}
		int rows = (gs.size() + cols - 1) / cols;
		y += rows * (bh + gap) + 6;

		// Радиус поиска
		stepper(x0, y, totalW, "Радиус поиска: " + MinerConfig.radius + " бл.",
			() -> MinerConfig.radius = Math.max(4, MinerConfig.radius - 2),
			() -> MinerConfig.radius = Math.min(16, MinerConfig.radius + 2));
		y += 24;

		// Тоннель
		addDrawableChild(ButtonWidget.builder(
			Text.literal("Копать тоннель, если целей нет: " + (MinerConfig.tunnel ? "ВКЛ" : "ВЫКЛ")), b -> {
				MinerConfig.tunnel = !MinerConfig.tunnel;
				MinerConfig.save();
				clearAndInit();
			}).dimensions(x0, y, totalW, bh).build());
		y += 24;

		// Длина тоннеля
		stepper(x0, y, totalW, "Длина тоннеля: " + MinerConfig.tunnelLength + " бл.",
			() -> MinerConfig.tunnelLength = Math.max(16, MinerConfig.tunnelLength - 16),
			() -> MinerConfig.tunnelLength = Math.min(256, MinerConfig.tunnelLength + 16));
		y += 24;

		// Свои блоки
		int half = (totalW - gap) / 2;
		addDrawableChild(ButtonWidget.builder(Text.literal("+ Блок из руки"), b -> {
			MinecraftClient mc = MinecraftClient.getInstance();
			if (mc.player != null && mc.player.getMainHandStack().getItem() instanceof BlockItem bi) {
				MinerConfig.custom.add(Registries.BLOCK.getId(bi.getBlock()).toString());
				MinerConfig.save();
				Miner.msg("Добавлен блок: " + bi.getBlock().getName().getString());
			} else {
				Miner.msg("Возьми блок в руку.");
			}
			clearAndInit();
		}).dimensions(x0, y, half, bh).build());
		addDrawableChild(ButtonWidget.builder(Text.literal("Очистить свои (" + MinerConfig.custom.size() + ")"), b -> {
			MinerConfig.custom.clear();
			MinerConfig.save();
			clearAndInit();
		}).dimensions(x0 + half + gap, y, half, bh).build());
		y += 28;

		// Старт / закрыть
		addDrawableChild(ButtonWidget.builder(
			Text.literal(Miner.active ? "Остановить" : "Старт").formatted(Miner.active ? Formatting.RED : Formatting.GREEN), b -> {
				Miner.toggle(MinecraftClient.getInstance());
				if (Miner.active) close(); else clearAndInit();
			}).dimensions(x0, y, half, 22).build());
		addDrawableChild(ButtonWidget.builder(Text.literal("Закрыть"), b -> close())
			.dimensions(x0 + half + gap, y, half, 22).build());
	}

	private void stepper(int x, int y, int w, String label, Runnable minus, Runnable plus) {
		addDrawableChild(ButtonWidget.builder(Text.literal("-"), b -> { minus.run(); MinerConfig.save(); clearAndInit(); })
			.dimensions(x, y, 20, 20).build());
		ButtonWidget mid = ButtonWidget.builder(Text.literal(label), b -> {})
			.dimensions(x + 22, y, w - 44, 20).build();
		mid.active = false;
		addDrawableChild(mid);
		addDrawableChild(ButtonWidget.builder(Text.literal("+"), b -> { plus.run(); MinerConfig.save(); clearAndInit(); })
			.dimensions(x + w - 20, y, 20, 20).build());
	}

	@Override
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		super.render(ctx, mouseX, mouseY, delta);
		ctx.drawCenteredTextWithShadow(textRenderer, title, width / 2, 12, 0xFFFFFFFF);
		for (Icon ic : icons) ctx.drawItem(new ItemStack(ic.item()), ic.x(), ic.y());
		String st = Miner.active ? "Работает. Добыто: " + Miner.mined() : "Остановлен";
		ctx.drawCenteredTextWithShadow(textRenderer, Text.literal(st), width / 2, height - 14, 0xFFAAAAAA);
	}

	@Override
	public boolean shouldPause() { return false; }
}
