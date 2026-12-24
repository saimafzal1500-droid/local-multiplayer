package localmultiplayer.mixin;

import net.minecraft.client.server.IntegratedServer;
import net.minecraft.client.server.LanServerPinger;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(IntegratedServer.class)
public interface IntegratedServerAccessor {
    /** -1 means the world is not open to other players. */
    @Accessor("publishedPort")
    void localmultiplayer$setPublishedPort(int port);

    @Accessor("lanPinger")
    @Nullable LanServerPinger localmultiplayer$lanPinger();

    @Accessor("lanPinger")
    void localmultiplayer$setLanPinger(@Nullable LanServerPinger pinger);
}
