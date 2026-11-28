package uk.co.crimecraft.crimeserveressentials.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.authlib.GameProfile;
import java.time.Instant;
import net.minecraft.client.GuiMessageTag;
import net.minecraft.client.multiplayer.chat.ChatListener;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.PlayerChatMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import uk.co.crimecraft.crimeserveressentials.module.chat.ChatPresentation;

/** Cosmetic handling only: trust evaluation, signatures and reporting logs remain vanilla. */
@Mixin(ChatListener.class)
public abstract class ClientChatMixin {
    @ModifyExpressionValue(method = "showMessageToPlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/chat/ChatTrustLevel;createTag(Lnet/minecraft/network/chat/PlayerChatMessage;)Lnet/minecraft/client/GuiMessageTag;"))
    private GuiMessageTag crimeserveressentials$formattingIndicator(GuiMessageTag original,
            ChatType.Bound type, PlayerChatMessage message, Component displayed,
            GameProfile sender, boolean secureOnly, Instant receivedAt) {
        if (original != null && original.icon() == GuiMessageTag.Icon.CHAT_MODIFIED
                && type.chatType().unwrapKey().map(key -> key.location().toString()
                        .equals("crimeserveressentials:essentials")).orElse(false)
                && ChatPresentation.formattingOnly(message.signedContent(), message.unsignedContent())) return null;
        return original;
    }
}
