package com.example.automine;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class MinerConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path PATH = FabricLoader.getInstance().getConfigDir().resolve("automine.json");

	public static Set<String> groups = new LinkedHashSet<>(List.of("diamond"));
	public static Set<String> custom = new LinkedHashSet<>();
	public static int radius = 10;          // радиус поиска, блоков
	public static boolean tunnel = true;    // копать тоннель вперёд, если целей нет
	public static int tunnelLength = 64;    // максимальная длина тоннеля

	private static class Data {
		Set<String> groups = new LinkedHashSet<>();
		Set<String> custom = new LinkedHashSet<>();
		int radius = 10;
		boolean tunnel = true;
		int tunnelLength = 64;
	}

	public static void load() {
		try {
			if (Files.exists(PATH)) {
				Data d = GSON.fromJson(Files.readString(PATH), Data.class);
				if (d != null) {
					groups = d.groups; custom = d.custom;
					radius = Math.max(4, Math.min(16, d.radius));
					tunnel = d.tunnel;
					tunnelLength = Math.max(16, Math.min(256, d.tunnelLength));
				}
			}
		} catch (Exception e) { e.printStackTrace(); }
	}

	public static void save() {
		try {
			Data d = new Data();
			d.groups = groups; d.custom = custom; d.radius = radius; d.tunnel = tunnel; d.tunnelLength = tunnelLength;
			Files.writeString(PATH, GSON.toJson(d));
		} catch (Exception e) { e.printStackTrace(); }
	}
}
