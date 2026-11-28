package uk.co.crimecraft.crimeserveressentials.mixin;

import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.commands.CommandSourceStack;
import net.neoforged.neoforge.server.command.CommandHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import uk.co.crimecraft.crimeserveressentials.permission.CommandGate;

/** NeoForge uses its own tree copier instead of Minecraft's fillUsableCommands. */
@Mixin(value = CommandHelper.class, remap = false)
public abstract class CommandTreePermissionMixin {
    @WrapMethod(method = "mergeCommandNode")
    private static void cse$treeEvaluation(CommandNode<Object> node, CommandNode<Object> output,
            Map<CommandNode<Object>, CommandNode<Object>> mapping, Object source, Command<Object> execute,
            Function<SuggestionProvider<Object>, SuggestionProvider<Object>> suggestions, Operation<Void> original) {
        if (source instanceof CommandSourceStack stack)
            CommandGate.withTreeEvaluation(stack, () -> original.call(node, output, mapping, source, execute, suggestions));
        else original.call(node, output, mapping, source, execute, suggestions);
    }

    @Redirect(method = "mergeCommandNode", at = @At(value = "INVOKE",
            target = "Lcom/mojang/brigadier/tree/CommandNode;canUse(Ljava/lang/Object;)Z"))
    private static boolean cse$visibleCommand(CommandNode<Object> node, Object source) {
        if (source instanceof CommandSourceStack stack) {
            @SuppressWarnings("unchecked") var typed = (CommandNode<CommandSourceStack>)(CommandNode<?>)node;
            return CommandGate.canUse(typed, stack);
        }
        return node.canUse(source);
    }

    @Redirect(method = "toResult", at = @At(value = "INVOKE",
            target = "Lcom/mojang/brigadier/tree/CommandNode;getCommand()Lcom/mojang/brigadier/Command;"))
    private static Command<Object> cse$executableCommand(CommandNode<Object> node,
            CommandNode<Object> originalNode,
            Map<CommandNode<Object>, CommandNode<Object>> mapping, Object source, Command<Object> execute,
            Function<SuggestionProvider<Object>, SuggestionProvider<Object>> suggestions) {
        return source instanceof CommandSourceStack stack && !CommandGate.allowsExecution(node, stack) ? null : node.getCommand();
    }
}
