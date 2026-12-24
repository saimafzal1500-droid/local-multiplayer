package localmultiplayer;

import java.util.concurrent.CompletableFuture;
import localmultiplayer.core.Proof;
import localmultiplayer.core.SessionId;
import localmultiplayer.mixin.ConnectScreenAccessor;
import net.fabricmc.fabric.api.client.networking.v1.ClientLoginNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;

/** Friend side: joins a world with a session ID, and answers the host's challenge. */
public final class Guest {
    private static volatile String key = "";

    private Guest() {}

    public static void join(Minecraft client, Screen parent, SessionId id) {
        // Kept from the start: if the connection drops after the host accepts, "Rejoin" still works.
        String rejoinKey = Proof.rejoinKey(id.secret(), client.getUser().getName());
        SavedData.setLastWorld(new SavedData.LastWorld(id.address(), rejoinKey));
        connect(client, parent, id.address(), id.secret());
    }

    public static void rejoin(Minecraft client, Screen parent, SavedData.LastWorld world) {
        connect(client, parent, world.address(), world.key());
    }

    private static void connect(Minecraft client, Screen parent, String address, String joinKey) {
        key = joinKey;
        ServerData data = new ServerData("Local Multiplayer", address, ServerData.Type.OTHER);
        ConnectScreen.startConnecting(parent, client, ServerAddress.parseString(address), data, false, null);
    }

    public static void register() {
        ClientLoginNetworking.registerGlobalReceiver(LoginGate.CHALLENGE, (client, login, buf, callbacks) -> {
            if (buf.readVarInt() != LoginGate.PROTOCOL) {
                return CompletableFuture.completedFuture(null);
            }
            byte[] nonce = buf.readByteArray(64);
            FriendlyByteBuf reply = PacketByteBufs.create();
            reply.writeByteArray(Proof.answer(key, nonce, client.getUser().getName()));
            return CompletableFuture.completedFuture(reply);
        });
        ClientLoginNetworking.registerGlobalReceiver(LoginGate.WAITING, (client, login, buf, callbacks) -> {
            client.execute(() -> {
                if (client.screen instanceof ConnectScreen screen) {
                    ((ConnectScreenAccessor) screen).localmultiplayer$setStatus(
                            Component.translatable("localmultiplayer.join.waiting"));
                }
            });
            return CompletableFuture.completedFuture(PacketByteBufs.empty());
        });
    }
}
