package uk.co.crimecraft.crimeserveressentials.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.function.Predicate;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.world.entity.vehicle.MinecartCommandBlock;
import net.minecraft.world.level.BaseCommandBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Only progress automation gains command-block support; FTB's editor permissions stay intact. */
@Pseudo
@Mixin(targets = "dev.ftb.mods.ftbquests.command.FTBQuestsCommands", remap = false)
public abstract class FtbProgressCommandMixin {
    @WrapOperation(method = "register", at = @At(value = "INVOKE", target =
            "Lcom/mojang/brigadier/builder/LiteralArgumentBuilder;requires(Ljava/util/function/Predicate;)Lcom/mojang/brigadier/builder/ArgumentBuilder;"))
    private static ArgumentBuilder<CommandSourceStack, ?> cse$progressAutomation(
            LiteralArgumentBuilder<CommandSourceStack> builder, Predicate<CommandSourceStack> nativeRequirement,
            Operation<ArgumentBuilder<CommandSourceStack, ?>> original) {
        if (!builder.getLiteral().equals("change_progress")) return original.call(builder, nativeRequirement);
        Predicate<CommandSourceStack> requirement = source -> nativeRequirement.test(source)
                || source.source instanceof BaseCommandBlock && source.hasPermission(2)
                && (source.getEntity() == null || source.getEntity() instanceof MinecartCommandBlock)
                && source.getServer() != null && source.getServer().isSameThread();
        return original.call(builder, requirement);
    }
}
