package uk.co.crimecraft.crimeserveressentials.integration;

import dev.ftb.mods.ftbquests.quest.*;
import dev.ftb.mods.ftbquests.quest.reward.*;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** Loaded only when FTB Quests is installed. No FTB or LuckPerms code is bundled. */
public final class FtbTagRewards {
    private static RewardType TYPE;
    private FtbTagRewards(){}
    public static void register(){TYPE=RewardTypes.register(ResourceLocation.fromNamespaceAndPath("crimeserveressentials","tag"),TagReward::new,()->dev.ftb.mods.ftblibrary.icon.Icons.ACCEPT);}
    public static final class TagReward extends Reward {
        private String tag="vip";
        public TagReward(long id,Quest quest){super(id,quest);}
        @Override public RewardType getType(){return TYPE;}
        @Override public MutableComponent getAltTitle(){return Component.literal("Unlock tag: "+tag);}
        @Override public void readData(CompoundTag data,HolderLookup.Provider provider){super.readData(data,provider);tag=clean(data.getString("tag"));}
        @Override public void writeData(CompoundTag data,HolderLookup.Provider provider){super.writeData(data,provider);data.putString("tag",tag);}
        @Override public void readNetData(RegistryFriendlyByteBuf b){super.readNetData(b);tag=clean(b.readUtf(48));}
        @Override public void writeNetData(RegistryFriendlyByteBuf b){super.writeNetData(b);b.writeUtf(tag,48);}
        @Override public void fillConfigGroup(dev.ftb.mods.ftblibrary.config.ConfigGroup group){super.fillConfigGroup(group);group.addString("tag",tag,value->tag=clean(value),"vip");}
        /** Lowercase, trimmed and at most 48 characters; anything else falls back to "vip" so sync and claims never throw. */
        static String clean(String value){
            String tag=value==null?"":value.strip().toLowerCase(java.util.Locale.ROOT);
            return tag.matches("[a-z0-9][a-z0-9_-]{0,47}")?tag:"vip";
        }
        @Override public boolean claim(ServerPlayer player,boolean notify){
            try{uk.co.crimecraft.crimeserveressentials.module.chat.QuestTagGrants.enqueue(player,tag);}
            catch(RuntimeException|LinkageError failure){com.mojang.logging.LogUtils.getLogger().error("Could not grant quest tag {} to {}",tag,player.getGameProfile().getName(),failure);}
            return true;
        }
    }
}
