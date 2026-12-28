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
    public static final String[] NAMES = {"mango", "kitten", "cat", "buddy", "pizza"};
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
        loadNames();
        registerNameCommand();
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }

    // names survive restarts in config/noxpals-names.properties
    private final java.util.Properties petNames = new java.util.Properties();
    private final java.nio.file.Path namesFile = net.fabricmc.loader.api.FabricLoader.getInstance()
            .getConfigDir().resolve("noxpals-names.properties");

    private void loadNames() {
        if (!java.nio.file.Files.exists(namesFile)) return;
        try (var in = java.nio.file.Files.newBufferedReader(namesFile)) {
            petNames.load(in);
        } catch (IOException e) {
            System.err.println("[NoxPals] Could not read names: " + e.getMessage());
        }
    }

    private void saveNames() {
        try (var out = java.nio.file.Files.newBufferedWriter(namesFile)) {
            petNames.store(out, "NoxPals names");
        } catch (IOException e) {
            System.err.println("[NoxPals] Could not save names: " + e.getMessage());
        }
    }

    // a name given with a name tag is remembered; a remembered name is put back on a new copy
    private void syncName(PalEntity pal, String type) {
        String saved = petNames.getProperty(type);
        if (pal.getCustomName() != null) {
            String current = pal.getCustomName().getString();
            if (!current.equals(saved)) {
                petNames.setProperty(type, current);
                saveNames();
            }
            pal.setCustomNameVisible(true);
        } else if (saved != null) {
            pal.setCustomName(Component.literal(saved));
            pal.setCustomNameVisible(true);
        }
    }

    // /pal name <type> <name>    and    /pal unname <type>
    private void registerNameCommand() {
        net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> {
            var name = net.minecraft.commands.Commands.literal("name");
            var unname = net.minecraft.commands.Commands.literal("unname");
            for (int i = 0; i < NAMES.length; i++) {
                String type = NAMES[i];
                EntityType<PalEntity> entityType = TYPES[i];
                name.then(net.minecraft.commands.Commands.literal(type).then(net.minecraft.commands.Commands
                        .argument("text", com.mojang.brigadier.arguments.StringArgumentType.greedyString())
                        .executes(ctx -> rename(ctx.getSource(), type, entityType,
                                com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "text")))));
                unname.then(net.minecraft.commands.Commands.literal(type)
                        .executes(ctx -> rename(ctx.getSource(), type, entityType, null)));
            }
            // no permission requirement, so every player can use it in survival
            var dance = net.minecraft.commands.Commands.literal("dance").executes(ctx -> dance(ctx.getSource()));
            dispatcher.register(net.minecraft.commands.Commands.literal("pal").then(name).then(unname).then(dance));
            dispatcher.register(net.minecraft.commands.Commands.literal("dance").executes(ctx -> dance(ctx.getSource())));
        });
    }

    private int lastDance = -400;

    // once per dance length (20 seconds), so the music cannot be stacked by spamming
    private int dance(net.minecraft.commands.CommandSourceStack source) {
        int now = source.getServer().getTickCount();
        if (now >= lastDance && now - lastDance < 400) {
            source.sendSystemMessage(Component.literal("The pals are already dancing!"));
            return 0;
        }
        lastDance = now;
        pending.set(1);
        return 1;
    }

    private int rename(net.minecraft.commands.CommandSourceStack source, String type,
                       EntityType<PalEntity> entityType, String text) {
        var players = source.getServer().getPlayerList().getPlayers();
        if (source.getPlayer() != null && !players.isEmpty() && players.get(0) != source.getPlayer()) {
            source.sendSystemMessage(Component.literal("Only the first player on the server can rename pals."));
            return 0;
        }
        if (text == null) petNames.remove(type);
        else petNames.setProperty(type, text);
        saveNames();
        for (PalEntity pal : PalEntity.LOADED) {
            if (pal.getType() != entityType || pal.isRemoved()) continue;
            pal.setCustomName(text == null ? null : Component.literal(text));
            pal.setCustomNameVisible(text != null);
        }
        source.sendSystemMessage(Component.literal(text == null ? "Name removed: " + type : type + " = " + text));
        return 1;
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

    // Once a second: every companion must be beside the player. One that is missing, left behind
    // (far chunks stop ticking, so it cannot teleport itself) or in another dimension is summoned again.
    private void spawnMissing(MinecraftServer server) {
        if (server.getTickCount() % 20 != 0) return;
        var players = server.getPlayerList().getPlayers();
        if (players.isEmpty()) return;
        var player = players.get(0);
        if (!player.isAlive()) return; // wait for the respawn
        for (int i = 0; i < NAMES.length; i++) {
            EntityType<PalEntity> type = TYPES[i];
            boolean beside = false;
            for (PalEntity pal : new java.util.ArrayList<>(PalEntity.LOADED)) {
                if (pal.getType() != type || pal.isRemoved() || pal.level().getServer() != server) continue;
                if (!beside && pal.level() == player.level() && pal.distanceToSqr(player) <= 24 * 24) {
                    beside = true;
                    syncName(pal, NAMES[i]);
                } else {
                    pal.discard(); // left behind, or a second copy
                }
            }
            if (!beside) {
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),
                        "execute at " + player.getScoreboardName() + " run summon noxpals:" + NAMES[i] + " ~ ~ ~");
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
