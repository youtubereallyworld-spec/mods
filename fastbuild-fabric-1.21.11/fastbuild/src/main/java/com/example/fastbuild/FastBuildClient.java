package com.example.fastbuild;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;

public class FastBuildClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> FastBuildCommand.register(dispatcher));
		UseBlockCallback.EVENT.register(Recorder::onUse);
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			Recorder.tick(mc);
			Builder.tick(mc);
		});
	}

	public static void msg(String s) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player != null) mc.player.sendMessage(Text.literal("[FastBuild] " + s), false);
	}
}
