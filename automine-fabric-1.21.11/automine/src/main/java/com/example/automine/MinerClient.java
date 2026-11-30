package com.example.automine;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

public class MinerClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		MinerConfig.load();
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> MinerCommand.register(dispatcher));
		ClientTickEvents.END_CLIENT_TICK.register(Miner::tick);
	}
}
