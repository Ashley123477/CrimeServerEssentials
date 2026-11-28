package uk.co.crimecraft.crimeserveressentials.permission;

import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.RootCommandNode;
import java.util.*;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/** Code ownership only. Cached results are validated against live tree structure, never player grants. */
public final class CommandOwnership {
    public record Owner(String id, String name) {}
    private final Map<String,Owner> modules;
    private final Map<String,Owner> packages;
    private final Map<String,Owner> ids;
    private static ModList indexedMods;
    private static CommandOwnership current;
    private final Map<CommandNode<?>, CachedOwner> roots = new IdentityHashMap<>();
    private RootCommandNode<?> indexedTree;

    private record NodeState(CommandNode<?> node, Object command, CommandNode<?> redirect, List<CommandNode<?>> children) {
        static NodeState capture(CommandNode<?> node) {
            return new NodeState(node, node.getCommand(), node.getRedirect(), List.copyOf(node.getChildren()));
        }
        boolean unchanged() {
            if (node.getCommand() != command || node.getRedirect() != redirect || node.getChildren().size() != children.size()) return false;
            var actual = node.getChildren().iterator();
            for (var child : children) if (actual.next() != child) return false;
            return true;
        }
    }
    private record CachedOwner(String owner, List<NodeState> dependencies) {
        boolean unchanged() { return dependencies.stream().allMatch(NodeState::unchanged); }
    }

    public CommandOwnership() {
        var modules=new HashMap<String,Owner>();
        var packages=new HashMap<String,Owner>();
        var ids=new HashMap<String,Owner>();
        var mods=ModList.get();
        if(mods!=null)for(var file:mods.getModFiles()) {
            if(file.getMods().isEmpty())continue;
            var primary=file.getMods().getFirst();
            var owner=new Owner(primary.getModId(),primary.getDisplayName());
            modules.put(file.moduleName(),owner);
            for(String name:file.getFile().getSecureJar().moduleDataProvider().descriptor().packages())packages.putIfAbsent(name,owner);
            for(var mod:file.getMods())ids.put(mod.getModId(),new Owner(mod.getModId(),mod.getDisplayName()));
        }
        this.modules=Map.copyOf(modules);this.packages=Map.copyOf(packages);this.ids=Map.copyOf(ids);
    }

    public CommandOwnership(Map<String,Owner> packages) {
        this.modules=Map.of();this.packages=Map.copyOf(packages);this.ids=Map.of();
    }

    public Owner owner(Class<?> type) {
        var owner=codeOwner(type);
        if(owner!=null)return owner;
        // Some mods (including LuckPerms) load command implementations through an isolated loader.
        var loader=type.getClassLoader();
        return loader==null?null:codeOwner(loader.getClass());
    }

    private Owner codeOwner(Class<?> type) {
        String name=type.getPackageName();
        if(name.equals("net.minecraft")||name.startsWith("net.minecraft."))return new Owner("minecraft","Minecraft");
        String moduleName=type.getModule().getName();
        var module=moduleName==null?null:modules.get(moduleName);
        return module!=null?module:packages.get(name);
    }

    public Owner owner(CommandNode<?> node) {
        var owner=node.getCommand()==null?null:owner(node.getCommand().getClass());
        if(owner==null)owner=owner(node.getRequirement().getClass());
        if(owner==null) {
            String name=node.getName();int colon=name.indexOf(':');
            owner=ids.get(colon<0?name:name.substring(0,colon));
        }
        return owner;
    }

    /** A shared or unclassified executable branch must not unlock another mod's commands. */
    public synchronized String rootOwner(CommandNode<?> root) {
        var cached = roots.get(root);
        if (cached != null && cached.unchanged()) return cached.owner();
        var dependencies = new ArrayList<NodeState>();
        var owners=new HashSet<String>();
        var pending=new ArrayDeque<CommandNode<?>>();
        var seen=Collections.newSetFromMap(new IdentityHashMap<CommandNode<?>,Boolean>());
        pending.add(root);
        while(!pending.isEmpty()) {
            var node=pending.removeFirst();
            if(!seen.add(node))continue;
            dependencies.add(NodeState.capture(node));
            if(node.getCommand()!=null) {
                // A permission wrapper or a namespace may name a different mod from the executable code.
                var owner=owner(node.getCommand().getClass());
                if(owner==null)return cache(root, null, dependencies);
                owners.add(owner.id());
                if(owners.size()>1)return cache(root, null, dependencies);
            }
            pending.addAll(node.getChildren());
            if(node.getRedirect()!=null&&!(node.getRedirect() instanceof RootCommandNode<?>))pending.add(node.getRedirect());
        }
        return cache(root, owners.size()==1 ? owners.iterator().next() : null, dependencies);
    }

    private String cache(CommandNode<?> root, String owner, List<NodeState> dependencies) {
        // Bound ad-hoc trees too; the production cache is cleared when its dispatcher is replaced.
        if (roots.size() >= 2048) roots.clear();
        roots.put(root, new CachedOwner(owner, List.copyOf(dependencies)));
        return owner;
    }

    private synchronized void index(RootCommandNode<?> tree) {
        if (indexedTree != tree) { roots.clear(); indexedTree = tree; }
        roots.keySet().removeIf(root -> tree.getChild(root.getName()) != root);
    }

    private static synchronized CommandOwnership current() {
        if(current==null||indexedMods!=ModList.get()) { indexedMods=ModList.get();current=new CommandOwnership(); }
        return current;
    }

    public static String modId(String root) {
        var server=ServerLifecycleHooks.getCurrentServer();
        if(server==null||server.getCommands()==null)return null;
        var tree=server.getCommands().getDispatcher().getRoot();
        var node=tree.getChild(root);
        var ownership=current();
        if (ownership.indexedTree != tree) ownership.index(tree);
        return node==null?null:ownership.rootOwner(node);
    }

    public static Set<String> commandMods() {
        var server=ServerLifecycleHooks.getCurrentServer();
        if(server==null||server.getCommands()==null)return Set.of();
        var mods=new TreeSet<String>();
        current().index(server.getCommands().getDispatcher().getRoot());
        for(var root:server.getCommands().getDispatcher().getRoot().getChildren()) {
            var id=current().rootOwner(root);
            if(id!=null)mods.add(id);
        }
        return Set.copyOf(mods);
    }
}
