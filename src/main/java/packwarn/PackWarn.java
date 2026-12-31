package packwarn;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import net.minecraft.server.level.ServerPlayer;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public class PackWarn implements ModInitializer {
    private final Map<UUID, Integer> waiting = new HashMap<>(); // player -> ticks left
    private final Properties config = new Properties();

    @Override
    public void onInitialize() {
        loadConfig();
        String url = config.getProperty("url", "").trim();
        if (url.isEmpty()) {
            System.out.println("[packwarn] Set url in config/packwarn.properties, then restart.");
            return;
        }
        String sha1 = config.getProperty("sha1", "").trim().toLowerCase(Locale.ROOT);
        int seconds = Integer.parseInt(config.getProperty("delay_seconds", "10").trim());
        UUID packId = UUID.nameUUIDFromBytes(url.getBytes(StandardCharsets.UTF_8));

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            waiting.put(handler.player.getUUID(), seconds * 20);
            handler.player.sendSystemMessage(Component.literal(
            "Can't load server? You have " + seconds + " seconds: Disconnect, click the server, "
            + "Edit, set Server Resource Packs to Disabled, then join again.")
            .withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                waiting.remove(handler.player.getUUID()));

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            Iterator<Map.Entry<UUID, Integer>> it = waiting.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<UUID, Integer> entry = it.next();
                int left = entry.getValue() - 1;
                if (left > 0) {
                    entry.setValue(left);
                    continue;
                }
                ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
                if (player != null) {
                    player.connection.send(new ClientboundResourcePackPushPacket(
                            packId, url, sha1, false, Optional.empty()));
                }
                it.remove();
            }
        });
    }

    private void loadConfig() {
        Path file = FabricLoader.getInstance().getConfigDir().resolve("packwarn.properties");
        try {
            if (Files.notExists(file)) {
                try (Writer out = Files.newBufferedWriter(file)) {
                    out.write("url=\nsha1=\ndelay_seconds=10\n");
                }
            }
            try (Reader in = Files.newBufferedReader(file)) {
                config.load(in);
            }
        } catch (IOException e) {
            throw new RuntimeException("Could not read packwarn.properties", e);
        }
    }
}
