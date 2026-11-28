package uk.co.crimecraft.crimeserveressentials.presentation;

import com.mojang.brigadier.tree.CommandNode;
import java.util.*;
import net.minecraft.commands.CommandSourceStack;
import uk.co.crimecraft.crimeserveressentials.permission.CommandOwnership;

/** Immutable code ownership metadata only; never stores player permission results. */
final class CommandHelpOwners {
    record Topic(String id,String name) {}
    static final Topic CSE=new Topic("csessentials","CrimeServerEssentials");
    static final Topic MINECRAFT=new Topic("minecraft","Minecraft");
    static final Topic OTHER=new Topic("other","Other commands");
    private final CommandOwnership ownership;

    CommandHelpOwners() {
        ownership=new CommandOwnership();
    }
    CommandHelpOwners(Map<String,Topic> packages) {
        var owners=new HashMap<String,CommandOwnership.Owner>();
        packages.forEach((name,topic)->owners.put(name,new CommandOwnership.Owner(topic.id(),topic.name())));
        ownership=new CommandOwnership(owners);
    }

    private static Topic topic(CommandOwnership.Owner owner) {
        if(owner==null)return null;
        return owner.id().equals("crimeserveressentials")?CSE:new Topic(owner.id(),owner.name());
    }

    Topic owner(CommandNode<CommandSourceStack> node) {
        return topic(ownership.owner(node));
    }
    Topic owner(Class<?> type) {
        return topic(ownership.owner(type));
    }
}
