package com.noxeryn.pals;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;

public class PalsClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        for (int i = 0; i < Pals.NAMES.length; i++) {
            String name = Pals.NAMES[i];
            EntityRendererRegistry.register(Pals.TYPES[i], context -> new PalRenderer(context, name));
        }
    }
}
