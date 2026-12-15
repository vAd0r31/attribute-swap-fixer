package dev.attrswap.mixin;

import dev.attrswap.AttrSwap;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class PacketMixin {
    @Inject(method = "handleSetCarriedItem", at = @At("HEAD"), require = 0)
    private void attrswap$slot(ServerboundSetCarriedItemPacket packet, CallbackInfo ci) {
        AttrSwap.note(((ServerGamePacketListenerImpl) (Object) this).getPlayer());
    }
}
