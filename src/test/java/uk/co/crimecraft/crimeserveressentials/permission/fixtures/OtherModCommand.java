package uk.co.crimecraft.crimeserveressentials.permission.fixtures;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;

public final class OtherModCommand implements Command<CommandSourceStack> {
    @Override public int run(CommandContext<CommandSourceStack> context) { return 1; }
}
