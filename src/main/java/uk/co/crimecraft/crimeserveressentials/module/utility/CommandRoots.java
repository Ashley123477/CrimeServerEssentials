package uk.co.crimecraft.crimeserveressentials.module.utility;
import com.mojang.brigadier.tree.CommandNode;
public final class CommandRoots {
    private CommandRoots(){}
    // Brigadier is bootstrap-loaded before game mixins, so it cannot receive a mixin accessor.
    // Update all three indexes; removing only getChildren() leaves stale parser entries.
    public static void remove(CommandNode<?> root,String name){
        try{for(String key:java.util.List.of("children","literals","arguments")){
            var field=CommandNode.class.getDeclaredField(key);field.setAccessible(true);((java.util.Map<?,?>)field.get(root)).remove(name);
        }}catch(ReflectiveOperationException|RuntimeException failure){throw new IllegalStateException("Cannot replace vanilla command permissions safely",failure);}
    }
}
