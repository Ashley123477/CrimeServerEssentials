package uk.co.crimecraft.crimeserveressentials.permission;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.context.StringRange;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import java.lang.reflect.Field;
import java.util.*;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.slf4j.LoggerFactory;
import uk.co.crimecraft.crimeserveressentials.module.utility.CommandRoots;

/** Expose native command metadata as literals while retaining the original executors and parsers. */
public final class NativeCommandAdapters {
    private static volatile Map<String, Set<String>> luckPermsPermissions = Map.of();
    private static volatile Map<String, Grammar> grammars = Map.of();
    private static volatile Map<CommandNode<?>, String> permissionLiterals = Map.of();
    private static volatile Set<String> unavailable = Set.of();
    private static final String LP_EXECUTOR = "me.lucko.luckperms.neoforge.NeoForgeCommandExecutor";
    private static final String WE_WRAPPER = "com.sk89q.worldedit.neoforge.CommandWrapper";

    record Prefix(String name, boolean required) {}
    record Branch(String name, List<String> aliases, String target, List<Prefix> prefixes, List<Branch> children, Set<String> permissions) {}
    private record Grammar(List<Branch> branches, ClassLoader loader, boolean luckPerms) {}
    private NativeCommandAdapters() {}

    public static void register(IEventBus bus) {
        bus.addListener(EventPriority.LOWEST, (RegisterCommandsEvent event) -> expand(event.getDispatcher()));
        bus.addListener((ServerStoppedEvent event) -> {
            luckPermsPermissions = Map.of(); grammars = Map.of(); permissionLiterals = Map.of(); unavailable = Set.of();
        });
    }

    static Map<String, Set<String>> luckPermsPermissions() { return luckPermsPermissions; }
    static boolean adapted(String root) { return grammars.containsKey(root) || unavailable.contains(root); }

    public static void expand(CommandDispatcher<CommandSourceStack> dispatcher) {
        var permissions = new HashMap<String, Set<String>>();
        var discovered = new HashMap<String, Grammar>();
        var literals = new IdentityHashMap<CommandNode<?>, String>();
        var failed = new HashSet<String>();
        for (var root : List.copyOf(dispatcher.getRoot().getChildren())) {
            var execute = root.getCommand();
            if (execute == null) continue;
            String type = execute.getClass().getName();
            try {
                if (type.equals(LP_EXECUTOR)) {
                    var commands = (Map<?, ?>) invoke(execute, "getMainCommands");
                    var branches = new ArrayList<Branch>();
                    for (Object command : commands.values()) branches.add(luckPerms(command, "", "", permissions));
                    install(root, branches);
                    recordLiterals(root, branches, literals);
                    discovered.put(root.getName(), new Grammar(List.copyOf(branches), execute.getClass().getClassLoader(), true));
                } else if (type.startsWith(WE_WRAPPER + "$$Lambda")) {
                    Class<?> worldEdit = Class.forName("com.sk89q.worldedit.WorldEdit", true, execute.getClass().getClassLoader());
                    Object platform = invoke(invoke(worldEdit.getMethod("getInstance").invoke(null), "getPlatformManager"), "getPlatformCommandManager");
                    Object manager = invoke(platform, "getCommandManager");
                    var mapping = (Optional<?>) invoke(manager, "getCommand", String.class, root.getName());
                    if (mapping.isPresent()) {
                        var branches = worldEditChildren(mapping.get());
                        install(root, branches);
                        recordLiterals(root, branches, literals);
                        discovered.put(root.getName(), new Grammar(branches, execute.getClass().getClassLoader(), false));
                    }
                }
            } catch (ReflectiveOperationException | RuntimeException error) {
                failed.add(root.getName());
                LoggerFactory.getLogger(NativeCommandAdapters.class).error("Could not adapt native command /{}; player access fails closed until its metadata is supported", root.getName(), error);
            }
        }
        luckPermsPermissions = Map.copyOf(permissions);
        grammars = Map.copyOf(discovered);
        permissionLiterals = Collections.unmodifiableMap(literals);
        unavailable = Set.copyOf(failed);
    }

    static String permissionLiteral(CommandNode<?> node) { return permissionLiterals.getOrDefault(node, node.getName()); }

    private static void recordLiterals(CommandNode<CommandSourceStack> parent, List<Branch> branches, Map<CommandNode<?>, String> names) {
        for (var child : parent.getChildren()) if (child instanceof ArgumentCommandNode<?, ?>) recordLiterals(child, branches, names);
        for (var branch : branches) {
            var spellings = new ArrayList<>(branch.aliases());
            spellings.add(branch.name());
            for (String spelling : spellings) {
                var node = parent.getChild(spelling);
                names.put(node, branch.name());
                if (node != null) recordLiterals(node, branch.children(), names);
            }
        }
    }

    /** Use each mod's own tokenizer so quoting/case and raw native fallbacks cannot bypass a branch denial. */
    static Optional<String> resolve(String root, String input) {
        if (unavailable.contains(root)) return Optional.empty();
        var grammar = grammars.get(root);
        if (grammar == null) return null;
        try {
            List<String> tokens;
            if (grammar.luckPerms()) {
                var tokenizer = Class.forName("me.lucko.luckperms.common.command.utils.ArgumentTokenizer", true, grammar.loader());
                tokens = new ArrayList<>((List<String>) invoke(tokenizer.getField("EXECUTE").get(null), "tokenizeInput", String.class, input));
                String label = tokens.removeFirst();
                var manager = Class.forName("me.lucko.luckperms.common.command.CommandManager", false, grammar.loader());
                var aliases = manager.getDeclaredMethod("applyConvenienceAliases", List.class, boolean.class);
                aliases.setAccessible(true);
                aliases.invoke(null, tokens, true);
                tokens.addFirst(label);
            } else {
                var parser = Class.forName("com.sk89q.worldedit.internal.command.CommandArgParser", true, grammar.loader());
                var instance = parser.getMethod("forArgString", String.class).invoke(null, input);
                try (var stream = (java.util.stream.Stream<?>) invoke(instance, "parseArgs")) {
                    tokens = new ArrayList<>();
                    for (Object token : stream.toList()) tokens.add((String) invoke(token, "getSubstring"));
                }
            }
            var paths = resolveBranches(grammar.branches(), tokens, 1, root);
            if (paths.isEmpty()) return Optional.of(root);
            return paths.size() == 1 ? Optional.of(paths.iterator().next()) : Optional.empty();
        } catch (ReflectiveOperationException | RuntimeException error) {
            return Optional.empty();
        }
    }

    private static Set<String> resolveBranches(List<Branch> branches, List<String> tokens, int index, String prefix) {
        if (index >= tokens.size()) return Set.of();
        var result = new HashSet<String>();
        for (var branch : branches) {
            String word = tokens.get(index);
            if (!branch.name().equalsIgnoreCase(word) && branch.aliases().stream().noneMatch(alias -> alias.equalsIgnoreCase(word))) continue;
            String path = prefix + "." + branch.name();
            if (branch.children().isEmpty()) { result.add(path); continue; }
            Set<Integer> positions = Set.of(index + 1 + (branch.target() == null ? 0 : 1));
            for (var argument : branch.prefixes()) {
                var next = new HashSet<Integer>();
                for (int position : positions) {
                    if (position < tokens.size()) next.add(position + 1);
                    if (!argument.required()) next.add(position);
                }
                positions = next;
            }
            var nested = new HashSet<String>();
            for (int position : positions) nested.addAll(resolveBranches(branch.children(), tokens, position, path));
            result.addAll(nested.isEmpty() ? Set.of(path) : nested);
        }
        return result;
    }

    private static Branch luckPerms(Object command, String prefix, String holder, Map<String, Set<String>> permissions)
            throws ReflectiveOperationException {
        String name = ((String) invoke(command, "getName")).toLowerCase(Locale.ROOT);
        String path = prefix.isEmpty() ? name : prefix + "." + name;
        if (prefix.isEmpty() && (name.equals("user") || name.equals("group"))) holder = name;
        var children = new ArrayList<Branch>();
        String target = null;
        Field childField = field(command.getClass(), "children");
        for (Class<?> type = command.getClass(); type != null; type = type.getSuperclass()) {
            if ((type.getName().endsWith(".ParentCommand") || type.getName().endsWith(".GenericParentCommand")) && childField == null)
                throw new NoSuchFieldException("Native LuckPerms parent metadata is unavailable");
        }
        if (childField != null) {
            for (Object child : (Collection<?>) childField.get(command)) children.add(luckPerms(child, path, holder, permissions));
            Field typeField = field(command.getClass(), "type");
            if (typeField != null) {
                Object value = typeField.get(command);
                if (value instanceof Enum<?> kind && kind.getDeclaringClass().getName().endsWith("ParentCommand$Type")
                        && kind.name().equals("TARGETED")) target = name;
            }
        }
        var nativePermissions = new HashSet<String>();
        if (children.isEmpty()) {
            Object nativePermission;
            if (command.getClass().getSuperclass() != null && field(command.getClass(), "userPermission") != null) {
                nativePermission = invoke(command, holder.equals("group") ? "getGroupPermission" : "getUserPermission");
            } else {
                var value = (Optional<?>) invoke(command, "getPermission");
                nativePermission = value.orElse(null);
            }
            if (nativePermission != null) nativePermissions.add((String) invoke(nativePermission, "getPermission"));
            if (!nativePermissions.isEmpty()) permissions.put(path, Set.copyOf(nativePermissions));
        }
        return new Branch(name, luckPermsAliases(prefix, name), target, List.of(), List.copyOf(children), Set.copyOf(nativePermissions));
    }

    private static List<String> luckPermsAliases(String prefix, String name) {
        if (prefix.isEmpty()) return switch (name) {
            case "user" -> List.of("u"); case "group" -> List.of("g"); case "track" -> List.of("t"); case "info" -> List.of("i"); default -> List.of();
        };
        if (prefix.equals("user") || prefix.equals("group")) return switch (name) {
            case "permission" -> List.of("p", "perm"); case "parent" -> List.of("g", "group"); case "meta" -> List.of("m");
            case "info" -> List.of("i"); case "editor" -> List.of("e"); default -> List.of();
        };
        if (name.equals("info") && (prefix.startsWith("user.") || prefix.startsWith("group."))) return List.of("i");
        return List.of();
    }

    private static List<Branch> worldEditChildren(Object command) throws ReflectiveOperationException {
        var result = new ArrayList<Branch>();
        for (Object part : (Collection<?>) invoke(command, "getParts")) {
            Class<?> subcommands = Class.forName("org.enginehub.piston.part.SubCommandPart", false, command.getClass().getClassLoader());
            if (!subcommands.isInstance(part)) continue;
            for (Object child : (Collection<?>) invoke(part, "getCommands")) {
                result.add(new Branch((String) invoke(child, "getName"), List.copyOf((Collection<String>) invoke(child, "getAliases")),
                        null, worldEditPrefixes(child), worldEditChildren(child), Set.of()));
            }
        }
        return List.copyOf(result);
    }

    private static List<Prefix> worldEditPrefixes(Object command) throws ReflectiveOperationException {
        var result = new ArrayList<Prefix>();
        var loader = command.getClass().getClassLoader();
        var subcommand = Class.forName("org.enginehub.piston.part.SubCommandPart", false, loader);
        var positional = Class.forName("org.enginehub.piston.part.CommandArgument", false, loader);
        var parts = (Collection<?>) invoke(command, "getParts");
        if (parts.stream().noneMatch(subcommand::isInstance)) return List.of();
        for (Object part : parts) {
            if (subcommand.isInstance(part)) return List.copyOf(result);
            if (!positional.isInstance(part)) continue;
            if ((Boolean) invoke(part, "isVariable")) throw new IllegalStateException("Variable argument before a WorldEdit subcommand");
            String name = (String) invoke(invoke(part, "getArgumentName"), "key");
            name = name.substring(name.lastIndexOf('.') + 1);
            result.add(new Prefix(name, (Boolean) invoke(part, "isRequired")));
        }
        return List.of();
    }

    static void install(CommandNode<CommandSourceStack> root, List<Branch> branches) {
        var execute = root.getCommand();
        SuggestionProvider<CommandSourceStack> suggestions = null;
        var arguments = new ArrayList<ArgumentCommandNode<CommandSourceStack, ?>>();
        for (var child : List.copyOf(root.getChildren())) {
            if (!(child instanceof ArgumentCommandNode<CommandSourceStack, ?> argument)) continue;
            if (argument.getCustomSuggestions() != null) suggestions = argument.getCustomSuggestions();
            arguments.add(argument);
        }
        final var nativeSuggestions = suggestions;
        SuggestionProvider<CommandSourceStack> complete = nativeSuggestions == null ? null : (context, builder) -> {
            int start = context.getNodes().isEmpty() ? 0 : context.getNodes().getFirst().getRange().getStart();
            String command = builder.getInput().substring(start);
            String nativeInput = "/" + command;
            var nativeBuilder = new SuggestionsBuilder(nativeInput, nativeInput.indexOf(' ') + 1);
            return CommandGate.querySuggestions(context.getSource(), command, () -> {
                try { return nativeSuggestions.getSuggestions(context, nativeBuilder); }
                catch (com.mojang.brigadier.exceptions.CommandSyntaxException error) { return builder.buildFuture(); }
            }).thenApply(result -> Suggestions.create(builder.getInput(), result.getList().stream()
                    .filter(suggestion -> CommandGate.canSuggestInput(context.getSource(), suggestion.apply(nativeInput).substring(1)))
                    .map(suggestion -> new Suggestion(StringRange.between(suggestion.getRange().getStart() + start - 1,
                            suggestion.getRange().getEnd() + start - 1), suggestion.getText(), suggestion.getTooltip())).toList()));
        };
        for (var argument : arguments) {
            CommandRoots.remove(root, argument.getName());
            var fallback = argument.createBuilder().requires(source -> CommandGate.allowsWholeRoot(source, root.getName()) && argument.canUse(source));
            if (argument.getCustomSuggestions() != null) fallback.suggests(complete);
            // Native fallback syntax remains available to whole-root grants, never to a sibling grant.
            root.addChild(fallback.build());
        }
        for (var branch : branches) {
            root.addChild(build(branch, branch.name(), execute, complete));
            for (String alias : branch.aliases()) root.addChild(build(branch, alias, execute, complete));
        }
    }

    private static CommandNode<CommandSourceStack> build(Branch branch, String name, Command<CommandSourceStack> execute,
            SuggestionProvider<CommandSourceStack> suggestions) {
        var literal = Commands.literal(name).executes(execute);
        ArgumentBuilder<CommandSourceStack, ?> parent = literal;
        if (branch.target() != null) {
            var target = branch.target().equals("user") ? Commands.argument("user", EntityArgument.entities())
                    : Commands.argument(branch.target(), StringArgumentType.string());
            if (suggestions != null) target.suggests(suggestions);
            target.executes(execute);
            parent = target;
        }
        addTail(parent, branch, 0, execute, suggestions);
        if (parent != literal) literal.then(parent);
        return literal.build();
    }

    private static void addTail(ArgumentBuilder<CommandSourceStack, ?> parent, Branch branch, int index,
            Command<CommandSourceStack> execute, SuggestionProvider<CommandSourceStack> suggestions) {
        if (index < branch.prefixes().size()) {
            var prefix = branch.prefixes().get(index);
            var argument = Commands.argument(prefix.name(), StringArgumentType.string()).executes(execute);
            if (suggestions != null) argument.suggests(suggestions);
            addTail(argument, branch, index + 1, execute, suggestions);
            parent.then(argument);
            if (!prefix.required()) addTail(parent, branch, index + 1, execute, suggestions);
            return;
        }
        if (branch.children().isEmpty()) {
            var arguments = Commands.argument("arguments", StringArgumentType.greedyString()).executes(execute);
            if (suggestions != null) arguments.suggests(suggestions);
            parent.then(arguments);
        }
        for (var child : branch.children()) {
            parent.then(build(child, child.name(), execute, suggestions));
            for (String alias : child.aliases()) parent.then(build(child, alias, execute, suggestions));
        }
    }

    private static Object invoke(Object value, String name) throws ReflectiveOperationException {
        var method = value.getClass().getMethod(name);
        if (!method.canAccess(value)) method.trySetAccessible();
        return method.invoke(value);
    }

    private static Object invoke(Object value, String name, Class<?> type, Object argument) throws ReflectiveOperationException {
        var method = value.getClass().getMethod(name, type);
        if (!method.canAccess(value)) method.trySetAccessible();
        return method.invoke(value, argument);
    }

    private static Field field(Class<?> type, String name) {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            try { var field = current.getDeclaredField(name); return field.trySetAccessible() ? field : null; }
            catch (NoSuchFieldException ignored) { }
        }
        return null;
    }
}
