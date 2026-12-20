package com.stenos_ai_bridge.mixin;

import com.stenos_ai_bridge.ChatHook;
import net.minecraft.client.gui.chat.ChatGui;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChatGui.class)
public class ChatHudMixin {
    @Inject(method = "addMessage(Lnet/minecraft/text/Text;I)V", at = @At("HEAD"))
    private void onAddMessage(Text msg, int id, CallbackInfo ci) {
        if (msg == null) {return;}
        String s = msg.getString();
        if (!s.isBlank()) {ChatHook.onChatLine(s);}
    }
}
