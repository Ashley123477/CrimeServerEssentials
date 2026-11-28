package uk.co.crimecraft.crimeserveressentials.mixin;

import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.context.ContextChain;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.execution.ExecutionContext;
import java.util.function.Consumer;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import uk.co.crimecraft.crimeserveressentials.permission.CommandGate;
import uk.co.crimecraft.crimeserveressentials.permission.QuestCommandAuthority;

@Mixin(Commands.class)
public abstract class CommandExecutionPermissionMixin {
    @WrapMethod(method = "executeCommandInContext")
    private static void cse$bindQuestCommands(CommandSourceStack source,
            Consumer<ExecutionContext<CommandSourceStack>> action, Operation<Void> original) {
        if (!QuestCommandAuthority.allows(source)) {
            original.call(source, action);
            return;
        }
        original.call(source, (Consumer<ExecutionContext<CommandSourceStack>>) queue -> {
            QuestCommandAuthority.bind(source, queue);
            action.accept(queue);
        });
    }

    @Unique
    private ParseResults<CommandSourceStack> cse$authorizeCommand(ParseResults<CommandSourceStack> parsed) {
        return CommandGate.authorize(parsed);
    }

    /** Native mods may consume CommandEvent before vanilla reaches finishParsing or its queue. */
    @WrapMethod(method = "performCommand")
    private void cse$nativeDispatch(ParseResults<CommandSourceStack> parsed, String input, Operation<Void> original) {
        var authorized = cse$authorizeCommand(parsed);
        var source = authorized.getContext().getSource();
        if (!CommandGate.check(source, input, authorized.getContext().build(input))) return;
        CommandGate.runQueue(source, () -> CommandGate.commandScope(source, input, () -> original.call(authorized, input)));
    }

    @Redirect(method = "executeCommandInContext", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/commands/execution/ExecutionContext;runCommandQueue()V"))
    private static void cse$preserveInitiator(ExecutionContext<CommandSourceStack> execution, CommandSourceStack source,
            Consumer<ExecutionContext<CommandSourceStack>> action) {
        CommandGate.runQueue(source, execution::runCommandQueue);
    }

    @Inject(method = "finishParsing", at = @At("HEAD"), cancellable = true)
    private static void cse$commandPermission(ParseResults<CommandSourceStack> parsed, String input,
            CommandSourceStack source, CallbackInfoReturnable<ContextChain<CommandSourceStack>> result) {
        if (!CommandGate.check(source, input, parsed.getContext().build(input))) result.setReturnValue(null);
    }
}
