package com.example.automine;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.BlockTags;

import java.util.List;
import java.util.function.Predicate;

/** Готовые группы блоков для меню. */
public class Groups {
	public record Group(String key, String name, Item icon, Predicate<BlockState> test) {}

	public static final List<Group> ALL = List.of(
		new Group("coal", "Уголь", Items.COAL, s -> s.isIn(BlockTags.COAL_ORES)),
		new Group("iron", "Железо", Items.RAW_IRON, s -> s.isIn(BlockTags.IRON_ORES)),
		new Group("copper", "Медь", Items.RAW_COPPER, s -> s.isIn(BlockTags.COPPER_ORES)),
		new Group("gold", "Золото", Items.RAW_GOLD, s -> s.isIn(BlockTags.GOLD_ORES)),
		new Group("redstone", "Редстоун", Items.REDSTONE, s -> s.isIn(BlockTags.REDSTONE_ORES)),
		new Group("lapis", "Лазурит", Items.LAPIS_LAZULI, s -> s.isIn(BlockTags.LAPIS_ORES)),
		new Group("diamond", "Алмазы", Items.DIAMOND, s -> s.isIn(BlockTags.DIAMOND_ORES)),
		new Group("emerald", "Изумруды", Items.EMERALD, s -> s.isIn(BlockTags.EMERALD_ORES)),
		new Group("quartz", "Кварц/золото", Items.QUARTZ,
			s -> s.isOf(Blocks.NETHER_QUARTZ_ORE) || s.isOf(Blocks.NETHER_GOLD_ORE)),
		new Group("debris", "Обломки", Items.NETHERITE_SCRAP, s -> s.isOf(Blocks.ANCIENT_DEBRIS)),
		new Group("logs", "Брёвна", Items.OAK_LOG, s -> s.isIn(BlockTags.LOGS)),
		new Group("obsidian", "Обсидиан", Items.OBSIDIAN, s -> s.isOf(Blocks.OBSIDIAN))
	);
}
