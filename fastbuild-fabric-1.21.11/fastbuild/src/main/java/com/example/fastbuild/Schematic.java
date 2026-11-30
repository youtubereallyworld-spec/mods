package com.example.fastbuild;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.registry.Registries;
import net.minecraft.state.property.Property;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

/** Схема: список блоков с координатами относительно точки старта. */
public class Schematic {
	public static class Entry {
		public int x, y, z;
		public String id;
		public Map<String, String> props = new LinkedHashMap<>();
	}

	public List<Entry> blocks = new ArrayList<>();

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public static Path dir() {
		Path d = FabricLoader.getInstance().getConfigDir().resolve("fastbuild");
		try { Files.createDirectories(d); } catch (Exception ignored) {}
		return d;
	}

	private static String safe(String name) {
		return name.replaceAll("[^a-zA-Z0-9_\\-]", "_");
	}

	public static Entry entry(BlockPos rel, BlockState state) {
		Entry e = new Entry();
		e.x = rel.getX(); e.y = rel.getY(); e.z = rel.getZ();
		e.id = Registries.BLOCK.getId(state.getBlock()).toString();
		for (Property<?> p : state.getProperties()) {
			e.props.put(p.getName(), nameOf(state, p));
		}
		return e;
	}

	public BlockState toState(Entry e) {
		Block b = Registries.BLOCK.get(Identifier.of(e.id));
		BlockState s = b.getDefaultState();
		for (Property<?> p : s.getProperties()) {
			String v = e.props.get(p.getName());
			if (v != null) s = apply(s, p, v);
		}
		return s;
	}

	private static <T extends Comparable<T>> String nameOf(BlockState s, Property<T> p) {
		return p.name(s.get(p));
	}

	private static <T extends Comparable<T>> BlockState apply(BlockState s, Property<T> p, String v) {
		Optional<T> o = p.parse(v);
		return o.isPresent() ? s.with(p, o.get()) : s;
	}

	public void save(String name) throws Exception {
		Files.writeString(dir().resolve(safe(name) + ".json"), GSON.toJson(this));
	}

	public static Schematic load(String name) throws Exception {
		Path f = dir().resolve(safe(name) + ".json");
		if (!Files.exists(f)) throw new IllegalArgumentException("Схема не найдена: " + name);
		return GSON.fromJson(Files.readString(f), Schematic.class);
	}

	public static List<String> list() {
		List<String> out = new ArrayList<>();
		try (Stream<Path> s = Files.list(dir())) {
			s.forEach(p -> {
				String n = p.getFileName().toString();
				if (n.endsWith(".json")) out.add(n.substring(0, n.length() - 5));
			});
		} catch (Exception ignored) {}
		return out;
	}
}
