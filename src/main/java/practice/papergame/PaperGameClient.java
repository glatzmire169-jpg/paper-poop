package practice.papergame;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public class PaperGameClient implements ClientModInitializer {
    // Read by both the client and integrated-server threads.
    static volatile boolean biased = false;
    static volatile int winRate = 95;
    private static boolean openSettings = false;

    static String modeText() {
        return biased
            ? "BIASED: diamond " + winRate + "% win, " + (100 - winRate) + "% tie, 0% loss"
            : "FAIR: both sides roll independently";
    }

    /** Only a private single-player world: no servers, no open-to-LAN. */
    static boolean allowed() {
        var server = Minecraft.getInstance().getSingleplayerServer();
        return server != null && !server.isPublished();
    }

    static void requestSettings() { openSettings = true; }

    @Override
    public void onInitializeClient() {
        UseBlockCallback.EVENT.register(Machine::onUse);
        ServerTickEvents.END_SERVER_TICK.register(Machine::tick);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> Machine.reset());

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) ->
            dispatcher.register(ClientCommandManager.literal("papergame")
                .then(ClientCommandManager.literal("build").executes(ctx -> {
                    if (!allowed()) {
                        ctx.getSource().sendError(Component.literal("Private single-player worlds only."));
                        return 0;
                    }
                    Machine.build(ctx.getSource().getPlayer().getUUID());
                    return 1;
                }))
                .then(ClientCommandManager.literal("settings").executes(ctx -> {
                    requestSettings();
                    return 1;
                }))));

        // Opened a tick later so that closing the chat does not close this screen.
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (openSettings) {
                openSettings = false;
                if (allowed()) mc.setScreen(new SettingsScreen());
            }
        });

        // Permanent label. There is deliberately no option to turn it off.
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("papergame_practice", "label"),
            (graphics, delta) -> {
                if (!allowed()) return;
                var font = Minecraft.getInstance().font;
                String title = "PRACTICE SIMULATION - not real odds";
                String mode = modeText();
                int width = Math.max(font.width(title), font.width(mode)) + 8;
                graphics.fill(4, 4, 4 + width, 30, 0xB0000000);
                graphics.drawString(font, title, 8, 8, 0xFFFFD54A, true);
                graphics.drawString(font, mode, 8, 19, 0xFFFFFFFF, true);
            });
    }
}
