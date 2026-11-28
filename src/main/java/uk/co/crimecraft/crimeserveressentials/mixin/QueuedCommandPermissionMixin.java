package uk.co.crimecraft.crimeserveressentials.mixin;

import com.mojang.brigadier.context.ContextChain;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.ExecutionCommandSource;
import net.minecraft.commands.execution.ChainModifiers;
import net.minecraft.commands.execution.ExecutionContext;
import net.minecraft.commands.execution.Frame;
import net.minecraft.commands.execution.CustomCommandExecutor;
import net.minecraft.commands.execution.ExecutionControl;
import net.minecraft.commands.execution.tasks.BuildContexts;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uk.co.crimecraft.crimeserveressentials.permission.CommandGate;
import uk.co.crimecraft.crimeserveressentials.permission.QuestCommandAuthority;

/** Functions use cached parses and queue execution without passing through Commands.performCommand. */
@Mixin(BuildContexts.class)
public abstract class QueuedCommandPermissionMixin<T extends ExecutionCommandSource<T>> {
    @Shadow @Final private String commandInput;
    @Shadow @Final private ContextChain<T> command;

    @WrapMethod(method = "execute")
    private void cse$queuedScope(T source, List<T> sources, ExecutionContext<T> execution,
            Frame frame, ChainModifiers modifiers, Operation<Void> original) {
        if (source instanceof CommandSourceStack stack)
            CommandGate.commandScope(stack, commandInput, () -> original.call(source, sources, execution, frame, modifiers));
        else original.call(source, sources, execution, frame, modifiers);
    }

    @WrapOperation(method = "execute", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/commands/execution/CustomCommandExecutor;run(Ljava/lang/Object;Lcom/mojang/brigadier/context/ContextChain;Lnet/minecraft/commands/execution/ChainModifiers;Lnet/minecraft/commands/execution/ExecutionControl;)V"))
    private void cse$customRewardExecution(CustomCommandExecutor<?> executor, Object source, ContextChain<?> chain,
            ChainModifiers modifiers, ExecutionControl<?> control, Operation<Void> original) {
        // Vanilla function dispatch only queues its body; the body's executables determine delivery.
        // Treat opaque custom executors conservatively because they can mutate state before failing.
        if (source instanceof CommandSourceStack stack
                && executor.getClass().getEnclosingClass() != net.minecraft.server.commands.FunctionCommand.class)
            QuestCommandAuthority.enterExecutable(stack);
        original.call(executor, source, chain, modifiers, control);
    }

    @Inject(method = "execute", at = @At("HEAD"), cancellable = true)
    private void cse$commandPermission(T originalSource, List<T> sources, ExecutionContext<T> execution,
            Frame frame, ChainModifiers modifiers, CallbackInfo result) {
        if (originalSource instanceof CommandSourceStack source
                && !CommandGate.check(source, commandInput, command.getTopContext())) result.cancel();
    }
}
