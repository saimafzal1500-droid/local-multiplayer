package localmultiplayer.mixin;

import link.e4mc.Mirror;
import localmultiplayer.HostSession;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** e4mc only announces its address in chat. Take it from there and show the session ID instead. */
@Mixin(value = Mirror.class, remap = false)
public abstract class E4mcMessageMixin {
    @Inject(method = "addMessage", at = @At("HEAD"), cancellable = true)
    private static void localmultiplayer$takeAddress(Component message, CallbackInfo ci) {
        HostSession session = HostSession.current();
        if (session != null && session.handleRelayMessage(message)) {
            ci.cancel();
        }
    }
}
