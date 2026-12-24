package localmultiplayer.mixin;

import net.minecraft.network.Connection;
import net.minecraft.server.network.ServerLoginPacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ServerLoginPacketListenerImpl.class)
public interface LoginListenerAccessor {
    @Accessor("connection")
    Connection localmultiplayer$connection();

    @Accessor("requestedUsername")
    String localmultiplayer$name();

    /** Counts up to the "took too long to log in" kick. */
    @Accessor("tick")
    void localmultiplayer$setTick(int tick);
}
