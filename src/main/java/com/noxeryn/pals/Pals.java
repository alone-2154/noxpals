package com.noxeryn.pals;

import com.sun.net.httpserver.HttpServer;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicInteger;

public class Pals implements ModInitializer {
    public static final String[] NAMES = {"mango", "kitten", "cat", "buddy"};
    @SuppressWarnings("unchecked")
    public static final EntityType<PalEntity>[] TYPES = new EntityType[NAMES.length];
    private static final Item[] EGGS = new Item[NAMES.length];
    private final AtomicInteger pending = new AtomicInteger();

    static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("noxpals", path);
    }

    @Override
    public void onInitialize() {
        for (int i = 0; i < NAMES.length; i++) {
            ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, id(NAMES[i]));
            TYPES[i] = EntityType.Builder.<PalEntity>of(PalEntity::new, MobCategory.CREATURE)
                    .sized(0.8f, 1.4f).clientTrackingRange(10).build(key);
            Registry.register(BuiltInRegistries.ENTITY_TYPE, key, TYPES[i]);
            FabricDefaultAttributeRegistry.register(TYPES[i], PalEntity.attributes());

            ResourceKey<Item> egg = ResourceKey.create(Registries.ITEM, id(NAMES[i] + "_egg"));
            EGGS[i] = new SpawnEggItem(new Item.Properties().spawnEgg(TYPES[i]).setId(egg));
            Registry.register(BuiltInRegistries.ITEM, egg, EGGS[i]);
        }
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, id("pals"), FabricCreativeModeTab.builder()
                .title(Component.translatable("itemGroup.noxpals"))
                .icon(() -> new ItemStack(EGGS[0]))
                .displayItems((params, output) -> {
                    for (Item item : EGGS) output.accept(item);
                })
                .build());

        startHttp();
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }

    // http://127.0.0.1:8766/sub?name=Ahmed makes every companion dance
    private void startHttp() {
        try {
            HttpServer http = HttpServer.create(new InetSocketAddress("127.0.0.1", 8766), 0);
            http.createContext("/sub", ex -> {
                String site = ex.getRequestHeaders().getFirst("Sec-Fetch-Site");
                boolean ok = site == null || site.equals("none");
                if (ok) pending.set(1);
                ex.sendResponseHeaders(ok ? 200 : 400, -1);
                ex.close();
            });
            http.start();
        } catch (IOException e) {
            System.err.println("[NoxPals] Port 8766 unavailable: " + e.getMessage());
        }
    }

    // every 5 seconds, summon any companion that is not in the world next to the first player
    private void spawnMissing(MinecraftServer server) {
        if (server.getTickCount() % 100 != 0) return;
        var players = server.getPlayerList().getPlayers();
        if (players.isEmpty()) return;
        String player = players.get(0).getScoreboardName();
        for (int i = 0; i < NAMES.length; i++) {
            EntityType<PalEntity> type = TYPES[i];
            boolean present = PalEntity.LOADED.stream().anyMatch(
                    pal -> pal.getType() == type && !pal.isRemoved() && pal.level().getServer() == server);
            if (!present) {
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),
                        "execute at " + player + " run summon noxpals:" + NAMES[i] + " ~ ~ ~");
            }
        }
    }

    private void tick(MinecraftServer server) {
        spawnMissing(server);
        if (pending.getAndSet(0) == 0) return;
        for (PalEntity pal : PalEntity.LOADED) {
            if (!pal.isRemoved()) pal.startDance();
        }
        boolean own = Pals.class.getResource("/assets/noxpals/sounds/dance.ogg") != null;
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),
                "execute as @a at @s run playsound " + (own ? "noxpals:dance" : "minecraft:music_disc.cat") + " record @s");
    }
}
