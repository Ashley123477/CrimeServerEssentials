package uk.co.crimecraft.crimeserveressentials.permission;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import com.mojang.brigadier.tree.RootCommandNode;
import java.util.*;

/** Registered literal paths, never argument values or player permission decisions. */
final class CommandPaths {
    record Path(String root, String name) {
        Path(String root) { this(root, root); }
        Path append(String literal) { return new Path(root, name + "." + literal); }
    }

    private final Map<CommandNode<?>, Set<Path>> paths = new IdentityHashMap<>();
    private final Map<Path, Set<Path>> below = new HashMap<>();

    CommandPaths(RootCommandNode<?> tree) {
        for (var root : tree.getChildren()) {
            walk(root, new Path(root.getName()), Collections.newSetFromMap(new IdentityHashMap<>()), true);
        }
        var all = new HashSet<>(below.keySet());
        for (var path : all) {
            String name = path.name();
            while (true) {
                below.computeIfAbsent(new Path(path.root(), name), ignored -> new HashSet<>()).add(path);
                if (name.equals(path.root())) break;
                name = name.substring(0, name.lastIndexOf('.'));
            }
        }
    }

    private void walk(CommandNode<?> node, Path path, Set<CommandNode<?>> visited, boolean indexNode) {
        if (!visited.add(node)) return;
        below.computeIfAbsent(path, ignored -> new HashSet<>());
        if (indexNode) paths.computeIfAbsent(node, ignored -> new HashSet<>()).add(path);
        for (var child : node.getChildren()) {
            walk(child, child instanceof LiteralCommandNode<?> ? path.append(NativeCommandAdapters.permissionLiteral(child)) : path, visited, indexNode);
        }
        // An alias inherits its target's syntax, but the target retains its own authority.
        // Root redirects (execute ... run) start a separate command instead.
        if (node.getRedirect() != null && !(node.getRedirect() instanceof RootCommandNode<?>)) {
            walk(node.getRedirect(), path, visited, false);
        }
        visited.remove(node);
    }

    Set<Path> at(CommandNode<?> node) { return paths.getOrDefault(node, Set.of()); }
    Set<Path> below(Path path) { return below.getOrDefault(path, Set.of(path)); }
    Set<Path> all() { return Set.copyOf(below.keySet()); }

    /** Each redirect context needs independent permission; a nested root starts a new path. */
    List<Set<Path>> required(CommandContext<?> context) {
        var result = new ArrayList<Set<Path>>();
        for (var current = context; current != null; current = current.getChild()) {
            var literals = literals(current);
            for (var child = current.getChild(); child != null && !(child.getRootNode() instanceof RootCommandNode<?>); child = child.getChild()) {
                literals.addAll(literals(child));
            }
            var candidates = new HashSet<Path>();
            if (current.getRootNode() instanceof RootCommandNode<?>) {
                if (literals.isEmpty()) continue;
                var path = new Path(literals.removeFirst());
                var nativePath = NativeCommandAdapters.resolve(path.root(), current.getInput().substring(current.getNodes().getFirst().getRange().getStart()));
                if (nativePath == null) {
                    for (String literal : literals) path = path.append(literal);
                    candidates.add(path);
                } else if (nativePath.isPresent()) candidates.add(new Path(path.root(), nativePath.get()));
            } else {
                for (var prefix : at(current.getRootNode())) {
                    var path = prefix;
                    for (String literal : literals) path = path.append(literal);
                    candidates.add(path);
                }
            }
            result.add(candidates);
        }
        return result;
    }

    private static ArrayList<String> literals(CommandContext<?> context) {
        var result = new ArrayList<String>();
        for (var parsed : context.getNodes()) {
            if (parsed.getNode() instanceof LiteralCommandNode<?>) result.add(NativeCommandAdapters.permissionLiteral(parsed.getNode()));
        }
        return result;
    }
}
