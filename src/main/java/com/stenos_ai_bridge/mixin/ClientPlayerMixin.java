package com.stenos_ai_bridge.mixin;

import com.stenos_ai_bridge.BridgeCommands;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LocalClientPlayerEntity.class)
public class ClientPlayerMixin {
    @Inject(method = "sendChat", at = @At("HEAD"), cancellable = true)
    private void onSendChat(String msg, CallbackInfo ci) {
        // catch client commands before they hit the server
        if (BridgeCommands.handle(msg)) {ci.cancel();}
    }
}
