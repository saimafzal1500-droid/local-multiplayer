package localmultiplayer;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import localmultiplayer.core.HostGate;
import localmultiplayer.core.HostGate.Decision;
import localmultiplayer.mixin.LoginListenerAccessor;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerLoginConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerLoginNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerLoginPacketListenerImpl;
import org.jspecify.annotations.Nullable;

/** Host side: holds every login to a shared world until {@link HostGate} lets it through. */
public final class LoginGate {
    public static final Identifier CHALLENGE = Identifier.fromNamespaceAndPath("localmultiplayer", "challenge");
    /** Sent while the host decides. It keeps the connection from timing out. */
    public static final Identifier WAITING = Identifier.fromNamespaceAndPath("localmultiplayer", "waiting");
    public static final int PROTOCOL = 1;

    private static final int KEEP_ALIVE_TICKS = 5 * 20;
    private static final int GIVE_UP_TICKS = 5 * 60 * 20;

    private static final Map<ServerLoginPacketListenerImpl, Knock> KNOCKS = new ConcurrentHashMap<>();

    private LoginGate() {}

    private static final class Knock {
        final HostGate gate;
        final String name;
        final byte[] nonce = HostGate.newNonce();
        /** Completes only when the player may enter, so a refused login can never slip through. */
        final CompletableFuture<Void> entry = new CompletableFuture<>();
        volatile @Nullable CompletableFuture<Decision> request;
        int ticksWaiting;

        Knock(HostGate gate, String name) {
            this.gate = gate;
            this.name = name;
        }
    }

    public static void register() {
        ServerLoginConnectionEvents.QUERY_START.register((login, server, sender, synchronizer) -> {
            LoginListenerAccessor access = (LoginListenerAccessor) login;
            HostSession session = HostSession.current();
            // The host's own game connects through memory. Names prove nothing in offline mode.
            if (access.localmultiplayer$connection().isMemoryConnection()) {
                return;
            }
            if (session == null) {
                // A plain "Open to LAN" works as usual. Otherwise hosting has just stopped.
                if (!server.isPublished()) {
                    synchronizer.waitFor(new CompletableFuture<>());
                    login.disconnect(refusal(Decision.WORLD_CLOSED));
                }
                return;
            }
            Knock knock = new Knock(session.gate, access.localmultiplayer$name());
            KNOCKS.put(login, knock);
            synchronizer.waitFor(knock.entry);
            FriendlyByteBuf buf = PacketByteBufs.create();
            buf.writeVarInt(PROTOCOL);
            buf.writeByteArray(knock.nonce);
            sender.sendPacket(CHALLENGE, buf);
        });

        ServerLoginNetworking.registerGlobalReceiver(CHALLENGE, (server, login, understood, buf, synchronizer, sender) -> {
            if (!understood) {
                login.disconnect(Component.literal(
                        "You need the \"Local Multiplayer\" mod to join this world."));
                return;
            }
            byte[] answer = buf.readByteArray(64);
            server.execute(() -> answered(server, login, answer));
        });
        ServerLoginNetworking.registerGlobalReceiver(WAITING, (server, login, understood, buf, synchronizer, sender) -> {});

        ServerLoginConnectionEvents.DISCONNECT.register((login, server) -> {
            Knock knock = KNOCKS.remove(login);
            if (knock != null && knock.request != null) {
                knock.gate.cancel(knock.name, knock.request);
            }
        });
    }

    private static void answered(MinecraftServer server, ServerLoginPacketListenerImpl login, byte[] answer) {
        Knock knock = KNOCKS.get(login);
        if (knock == null || knock.request != null) {
            return;
        }
        boolean nameOnline = server.getPlayerList().getPlayerByName(knock.name) != null;
        CompletableFuture<Decision> request = knock.gate.request(knock.name, knock.nonce, answer, nameOnline);
        knock.request = request;
        if (!request.isDone()) {
            sendWaiting(login);
            LocalMultiplayer.onRequest(knock.name);
        }
        request.thenAccept(decision -> {
            if (decision == Decision.ALLOWED) {
                KNOCKS.remove(login);
                knock.entry.complete(null);
            } else {
                login.disconnect(refusal(decision));
            }
        });
    }

    public static void tick() {
        KNOCKS.forEach((login, knock) -> {
            if (knock.request == null) {
                return;
            }
            ((LoginListenerAccessor) login).localmultiplayer$setTick(0);
            knock.ticksWaiting++;
            if (knock.ticksWaiting >= GIVE_UP_TICKS) {
                KNOCKS.remove(login);
                knock.gate.cancel(knock.name, knock.request);
                login.disconnect(Component.translatable("localmultiplayer.refused.no_answer"));
            } else if (knock.ticksWaiting % KEEP_ALIVE_TICKS == 0) {
                sendWaiting(login);
            }
        });
    }

    public static void clear() {
        KNOCKS.clear();
    }

    private static void sendWaiting(ServerLoginPacketListenerImpl login) {
        ServerLoginNetworking.getSender(login).sendPacket(WAITING, PacketByteBufs.create());
    }

    private static Component refusal(Decision decision) {
        return Component.translatable("localmultiplayer.refused." + decision.name().toLowerCase(Locale.ROOT));
    }
}
