package dev.attrswap.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.attrswap.AttrSwap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(Player.class)
public abstract class AttackMixin {
    @WrapMethod(method = "attack", require = 0)
    private void attrswap$attack(Entity target, Operation<Void> original) {
        if ((Object) this instanceof ServerPlayer sp) AttrSwap.around(sp, "attack", () -> original.call(target));
        else original.call(target);
    }
}
