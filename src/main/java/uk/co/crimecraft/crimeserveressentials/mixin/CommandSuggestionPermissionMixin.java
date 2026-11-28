package uk.co.crimecraft.crimeserveressentials.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.StringReader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import uk.co.crimecraft.crimeserveressentials.permission.CommandGate;

/** Server-backed argument suggestions need the same native command authority as execution. */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class CommandSuggestionPermissionMixin {
    @WrapOperation(method="handleCustomCommandSuggestions", at=@At(value="INVOKE",
            target="Lcom/mojang/brigadier/CommandDispatcher;parse(Lcom/mojang/brigadier/StringReader;Ljava/lang/Object;)Lcom/mojang/brigadier/ParseResults;"))
    private ParseResults<CommandSourceStack> cse$authorizeSuggestions(CommandDispatcher<CommandSourceStack> dispatcher,
            StringReader reader, Object source, Operation<ParseResults<CommandSourceStack>> original) {
        return CommandGate.authorize(original.call(dispatcher, reader, source));
    }

    @WrapOperation(method="handleCustomCommandSuggestions", at=@At(value="INVOKE",
            target="Lcom/mojang/brigadier/CommandDispatcher;getCompletionSuggestions(Lcom/mojang/brigadier/ParseResults;)Ljava/util/concurrent/CompletableFuture;"))
    private java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> cse$filterNativeSuggestions(
            CommandDispatcher<CommandSourceStack> dispatcher, ParseResults<CommandSourceStack> parsed,
            Operation<java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions>> original) {
        return original.call(dispatcher, parsed).thenApplyAsync(suggestions -> CommandGate.filterNativeSuggestions(parsed, suggestions),
                parsed.getContext().getSource().getServer());
    }
}
