package localmultiplayer;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class LocalMultiplayer implements ClientModInitializer {
    public static final Logger LOGGER = LoggerFactory.getLogger("Local Multiplayer");
    private static final SystemToast.SystemToastId REQUEST_TOAST = new SystemToast.SystemToastId(10_000L);

    /** Set when the host picks a world to host from the title screen. */
    private static boolean hostNextWorld;

    @Override
    public void onInitializeClient() {
        LoginGate.register();
        Guest.register();

        // Mod Menu moves every button on the title screen down, so add ours after it.
        Identifier late = Identifier.fromNamespaceAndPath("localmultiplayer", "late");
        ScreenEvents.AFTER_INIT.addPhaseOrdering(Event.DEFAULT_PHASE, late);
        ScreenEvents.AFTER_INIT.register(late, (client, screen, width, height) -> {
            if (screen instanceof TitleScreen || screen instanceof PauseScreen pause && pause.showsPauseMenu()) {
                Screens.getButtons(screen).add(Button.builder(
                                Component.translatable("localmultiplayer.title"),
                                button -> client.setScreen(new LocalMultiplayerScreen(screen)))
                        .bounds(6, 6, 110, 20).build());
            }
            if (screen instanceof TitleScreen || screen instanceof LocalMultiplayerScreen) {
                hostNextWorld = false;
            }
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> LoginGate.tick());
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            HostSession.stop();
            LoginGate.clear();
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            if (HostSession.current() != null && !server.isSingleplayerOwner(handler.player.nameAndId())) {
                SavedData.addFriend(handler.player.getGameProfile().name());
            }
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            HostSession session = HostSession.current();
            if (session != null) {
                session.tick();
            }
            if (hostNextWorld && client.hasSingleplayerServer() && client.player != null && client.screen == null) {
                hostNextWorld = false;
                HostSession.start(client);
                client.setScreen(LocalMultiplayerScreen.sessionId());
            }
        });

        // Used by the buttons in the chat message; a player can also type them.
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> dispatcher.register(
                literal("localmultiplayer")
                        .then(literal("accept").then(argument("name", StringArgumentType.word()).executes(c -> {
                            answer(StringArgumentType.getString(c, "name"), true);
                            return 1;
                        })))
                        .then(literal("deny").then(argument("name", StringArgumentType.word()).executes(c -> {
                            answer(StringArgumentType.getString(c, "name"), false);
                            return 1;
                        })))));
    }

    static void hostNextWorld() {
        hostNextWorld = true;
    }

    static void answer(String name, boolean accept) {
        HostSession session = HostSession.current();
        if (session == null) {
            return;
        }
        if (accept) {
            session.gate.accept(name);
        } else {
            session.gate.deny(name);
        }
    }

    /** Tells the host that a friend is waiting. Called from the server thread. */
    static void onRequest(String name) {
        Minecraft client = Minecraft.getInstance();
        client.execute(() -> {
            Component text = Component.translatable("localmultiplayer.request.chat", name);
            MutableComponent message = Component.empty().append(text)
                    .append(" ").append(chatButton("accept", name, ChatFormatting.GREEN))
                    .append(" ").append(chatButton("deny", name, ChatFormatting.RED));
            client.gui.getChat().addMessage(message);
            SystemToast.addOrUpdate(client.getToastManager(), REQUEST_TOAST, text,
                    Component.translatable("localmultiplayer.request.toast"));
            client.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING, 1.0F));
        });
    }

    private static Component chatButton(String action, String name, ChatFormatting color) {
        return Component.literal("[").append(Component.translatable("localmultiplayer." + action)).append("]")
                .withStyle(style -> style.withColor(color).withBold(true)
                        .withClickEvent(new ClickEvent.RunCommand("/localmultiplayer " + action + " " + name)));
    }
}
