package dev.attrswap.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.attrswap.AttrSwap;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class PacketMixin {
    /** Remember what was held before a hotbar-slot change. */
    @Inject(method = "handleSetCarriedItem", at = @At("HEAD"), require = 0)
    private void attrswap$slot(ServerboundSetCarriedItemPacket packet, CallbackInfo ci) {
        AttrSwap.note(((ServerGamePacketListenerImpl) (Object) this).getPlayer());
    }

    /** Spear jab / other player actions: use the old item's attributes if the slot changed this tick. */
    @WrapMethod(method = "handlePlayerAction", require = 0)
    private void attrswap$action(ServerboundPlayerActionPacket packet, Operation<Void> original) {
        AttrSwap.around(((ServerGamePacketListenerImpl) (Object) this).getPlayer(), "player action", () -> original.call(packet));
    }

    /** Normal attacks on entities. */
    @WrapMethod(method = "handleInteract", require = 0)
    private void attrswap$interact(ServerboundInteractPacket packet, Operation<Void> original) {
        AttrSwap.around(((ServerGamePacketListenerImpl) (Object) this).getPlayer(), "interact", () -> original.call(packet));
    }
}
