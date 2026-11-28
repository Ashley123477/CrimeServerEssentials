package uk.co.crimecraft.crimeserveressentials.permission;

import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.RootCommandNode;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;

/** Identity-based structural snapshot; permission results are deliberately excluded. */
final class CommandTreeState {
    private record Node(CommandNode<?> node, Object command, Object requirement, CommandNode<?> redirect, List<CommandNode<?>> children) {
        boolean unchanged() {
            if (node.getCommand() != command || node.getRequirement() != requirement || node.getRedirect() != redirect
                    || node.getChildren().size() != children.size()) return false;
            var actual = node.getChildren().iterator();
            for (var child : children) if (actual.next() != child) return false;
            return true;
        }
    }
    private final List<Node> nodes;
    private CommandTreeState(List<Node> nodes) { this.nodes = nodes; }
    static CommandTreeState capture(CommandNode<?> root) {
        var nodes = new ArrayList<Node>();
        var pending = new ArrayDeque<CommandNode<?>>();
        var seen = Collections.newSetFromMap(new IdentityHashMap<CommandNode<?>, Boolean>());
        pending.add(root);
        while (!pending.isEmpty()) {
            var node = pending.removeFirst();
            if (!seen.add(node)) continue;
            nodes.add(new Node(node, node.getCommand(), node.getRequirement(), node.getRedirect(), List.copyOf(node.getChildren())));
            pending.addAll(node.getChildren());
            if (node.getRedirect() != null && !(node.getRedirect() instanceof RootCommandNode<?>)) pending.add(node.getRedirect());
        }
        return new CommandTreeState(List.copyOf(nodes));
    }
    boolean unchanged() {
        for (var node : nodes) if (!node.unchanged()) return false;
        return true;
    }
}
