package uk.co.crimecraft.crimeserveressentials.mixin;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.ServerFunctionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import uk.co.crimecraft.crimeserveressentials.permission.CommandGate;

@Mixin(ServerFunctionManager.class)
public abstract class FunctionCommandActorMixin {
    @ModifyVariable(method = "execute", at = @At("HEAD"), argsOnly = true)
    private CommandSourceStack cse$retainFunctionActor(CommandSourceStack source) {
        return CommandGate.retainFunctionActor(source);
    }
}
