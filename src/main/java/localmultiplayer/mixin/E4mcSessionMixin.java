package localmultiplayer.mixin;

import io.netty.channel.ChannelHandler;
import io.netty.channel.EventLoopGroup;
import link.e4mc.QuiclimeSession;
import localmultiplayer.HostSession;
import localmultiplayer.RelaySession;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps a plain "Open to LAN" off the internet: only worlds shared with this mod use the relay. */
@Mixin(value = QuiclimeSession.class, remap = false)
public abstract class E4mcSessionMixin implements RelaySession {
    @Shadow @Final ChannelHandler handler;
    @Shadow @Final EventLoopGroup group;

    @Inject(method = "startAsync", at = @At("HEAD"), cancellable = true)
    private void localmultiplayer$onlyWhenSharing(CallbackInfo ci) {
        if (HostSession.current() == null) {
            ci.cancel();
        }
    }

    @Override
    public QuiclimeSession localmultiplayer$copy() {
        return new QuiclimeSession(handler, group);
    }
}
