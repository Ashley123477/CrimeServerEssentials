package uk.co.crimecraft.crimeserveressentials.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.datafixers.util.Pair;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.commands.ScheduleCommand;
import org.spongepowered.asm.mixin.Mixin;
import uk.co.crimecraft.crimeserveressentials.permission.ScheduledCommandActor;

@Mixin(ScheduleCommand.class)
public abstract class ScheduleCommandPermissionMixin {
    @WrapMethod(method = "schedule")
    private static int cse$trackScheduler(CommandSourceStack source, Pair<?, ?> function, int delay,
            boolean replace, Operation<Integer> original) {
        int[] result = new int[1];
        ScheduledCommandActor.schedule(source, () -> result[0] = original.call(source, function, delay, replace));
        return result[0];
    }
}
