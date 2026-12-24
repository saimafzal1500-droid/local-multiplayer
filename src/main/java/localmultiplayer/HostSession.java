package localmultiplayer;

import io.netty.channel.ChannelFuture;
import io.netty.channel.local.LocalServerChannel;
import java.io.UncheckedIOException;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.Collections;
import java.util.List;
import link.e4mc.E4mcClient;
import link.e4mc.QuiclimeSession;
import localmultiplayer.core.HostGate;
import localmultiplayer.core.SessionId;
import localmultiplayer.mixin.ConnectionListenerAccessor;
import localmultiplayer.mixin.IntegratedServerAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.HttpUtil;
import org.jspecify.annotations.Nullable;

/** The host's world while it is shared. */
public final class HostSession {
    public enum Link { CONNECTING, ONLINE, OFFLINE }

    private static final int RELAY_START_TICKS = 30 * 20;
    private static final int RELAY_RETRY_TICKS = 20 * 20;

    private static volatile @Nullable HostSession current;

    public final HostGate gate;
    private final IntegratedServer server;
    private volatile @Nullable String relayAddress;
    private Link link = Link.CONNECTING;
    private int ticksInState;

    private HostSession(IntegratedServer server) {
        this.server = server;
        this.gate = new HostGate(server.getSingleplayerProfile().name());
    }

    public static @Nullable HostSession current() {
        return current;
    }

    /** Opens the loaded world. Returns false if it is already open to LAN or could not be opened. */
    public static boolean start(Minecraft client) {
        IntegratedServer server = client.getSingleplayerServer();
        if (server == null || server.isPublished()) {
            return false;
        }
        HostSession session = new HostSession(server);
        // Set first: opening the world starts the relay, and players may knock from then on.
        current = session;
        server.setUsesAuthentication(false);
        if (!server.publishServer(server.getDefaultGameType(), false, HttpUtil.getAvailablePort())) {
            server.setUsesAuthentication(true);
            current = null;
            return false;
        }
        return true;
    }

    /** Sends every friend out and closes the world to others. The host keeps playing. */
    public static void stopHosting() {
        HostSession session = current;
        if (session == null) {
            return;
        }
        IntegratedServer server = session.server;
        List<ChannelFuture> channels =
                ((ConnectionListenerAccessor) server.getConnection()).localmultiplayer$channels();
        synchronized (channels) {
            channels.removeIf(opened -> {
                // The host's own game is connected through the local channel.
                if (opened.channel() instanceof LocalServerChannel) {
                    return false;
                }
                opened.channel().close().syncUninterruptibly();
                return true;
            });
        }
        if (E4mcClient.session != null) {
            E4mcClient.session.stop();
            E4mcClient.session = null;
        }
        IntegratedServerAccessor access = (IntegratedServerAccessor) server;
        if (access.localmultiplayer$lanPinger() != null) {
            access.localmultiplayer$lanPinger().interrupt();
            access.localmultiplayer$setLanPinger(null);
        }
        // LoginGate refuses everyone from here on, because the world is no longer published.
        access.localmultiplayer$setPublishedPort(-1);
        stop();
        server.setUsesAuthentication(true);
        server.execute(() -> {
            Component reason = Component.translatable("localmultiplayer.refused.world_closed");
            for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
                if (!server.isSingleplayerOwner(player.nameAndId())) {
                    player.connection.disconnect(reason);
                }
            }
        });
    }

    /** For when the world itself is closing. */
    public static void stop() {
        HostSession session = current;
        current = null;
        if (session != null) {
            session.gate.close();
        }
    }

    public String worldName() {
        return server.getWorldData().getLevelName();
    }

    public Link link() {
        return link;
    }

    /** Empty while the relay is still connecting. Without internet, an ID for the same Wi-Fi. */
    public @Nullable String sessionId() {
        String address = switch (link) {
            case CONNECTING -> null;
            case ONLINE -> relayAddress;
            case OFFLINE -> wifiAddress() + ":" + server.getPort();
        };
        return address == null ? null : new SessionId(address, gate.secret()).encode();
    }

    public void kick(String name) {
        gate.forget(name);
        server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayerByName(name);
            if (player != null) {
                player.connection.disconnect(Component.translatable("localmultiplayer.refused.kicked"));
            }
        });
    }

    /** Returns true for messages the host does not need to see. */
    public boolean handleRelayMessage(Component message) {
        if (!(message.getContents() instanceof TranslatableContents text)) {
            return false;
        }
        if (text.getKey().equals("text.e4mc_minecraft.domainAssigned")
                && text.getArgs()[0] instanceof Component domain
                && domain.getStyle().getClickEvent() instanceof ClickEvent.CopyToClipboard(String address)) {
            relayAddress = address;
            return true;
        }
        return text.getKey().equals("text.e4mc_minecraft.error");
    }

    /** Follows the relay connection and restarts it when it drops. Runs on the client thread. */
    public void tick() {
        QuiclimeSession relay = E4mcClient.session;
        ticksInState++;
        boolean failed = relay == null
                || relay.state == QuiclimeSession.State.UNHEALTHY
                || relay.state == QuiclimeSession.State.STOPPED
                || relay.state == QuiclimeSession.State.STARTING && ticksInState > RELAY_START_TICKS;
        switch (link) {
            case CONNECTING, ONLINE -> {
                if (failed) {
                    relayAddress = null;
                    setLink(Link.OFFLINE);
                } else if (relayAddress != null && link != Link.ONLINE) {
                    setLink(Link.ONLINE);
                }
            }
            case OFFLINE -> {
                if (relayAddress != null && !failed) {
                    setLink(Link.ONLINE);
                } else if (relay != null && ticksInState % RELAY_RETRY_TICKS == 0) {
                    relay.stop();
                    E4mcClient.session = ((RelaySession) relay).localmultiplayer$copy();
                    E4mcClient.session.startAsync();
                }
            }
        }
    }

    private void setLink(Link link) {
        this.link = link;
        ticksInState = 0;
    }

    private static String wifiAddress() {
        // Asks the system which address it would go online with. This sends nothing.
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.connect(new InetSocketAddress("8.8.8.8", 53));
            if (socket.getLocalAddress() instanceof Inet4Address address && !address.isAnyLocalAddress()) {
                return address.getHostAddress();
            }
        } catch (SocketException | UncheckedIOException e) {
            LocalMultiplayer.LOGGER.debug("No route to the internet", e);
        }
        try {
            for (NetworkInterface card : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!card.isUp() || card.isLoopback() || card.isVirtual()) {
                    continue;
                }
                for (InetAddress address : Collections.list(card.getInetAddresses())) {
                    if (address instanceof Inet4Address && address.isSiteLocalAddress()) {
                        return address.getHostAddress();
                    }
                }
            }
        } catch (SocketException e) {
            LocalMultiplayer.LOGGER.warn("Could not read this computer's network address", e);
        }
        return "127.0.0.1";
    }
}
