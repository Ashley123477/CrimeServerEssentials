package uk.co.crimecraft.crimeserveressentials.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.ExecutionCommandSource;
import net.minecraft.commands.execution.ExecutionContext;
import net.minecraft.commands.execution.Frame;
import net.minecraft.commands.execution.tasks.ExecuteCommand;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import uk.co.crimecraft.crimeserveressentials.permission.CommandGate;

@Mixin(ExecuteCommand.class)
public abstract class ExecutableCommandPermissionMixin<T extends ExecutionCommandSource<T>> {
    @Shadow @Final private String commandInput;

    @WrapMethod(method = "execute(Lnet/minecraft/commands/ExecutionCommandSource;Lnet/minecraft/commands/execution/ExecutionContext;Lnet/minecraft/commands/execution/Frame;)V")
    private void cse$commandScope(T source, ExecutionContext<T> context, Frame frame, Operation<Void> original) {
        if (source instanceof CommandSourceStack stack)
            CommandGate.execute(stack, commandInput, () -> original.call(source, context, frame));
        else original.call(source, context, frame);
    }
}
