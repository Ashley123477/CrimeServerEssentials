package uk.co.crimecraft.crimeserveressentials.module.audit;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.registries.BuiltInRegistries;

/** Registry IDs, full properties and full block-entity NBT. */
public record BlockSnapshot(String state,String blockEntity) {
    public static BlockSnapshot capture(Level level,BlockPos pos) {
        var entity=level.getBlockEntity(pos);
        return new BlockSnapshot(NbtUtils.writeBlockState(level.getBlockState(pos)).toString(),
                entity==null?"":entity.saveWithFullMetadata(level.registryAccess()).toString());
    }
    public String encode() { var tag=new CompoundTag(); tag.putString("state",state); tag.putString("blockEntity",blockEntity); return tag.toString(); }
    public static BlockSnapshot decode(String value) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var tag=TagParser.parseTag(value); return new BlockSnapshot(tag.getString("state"),tag.getString("blockEntity"));
    }
    public net.minecraft.world.level.block.state.BlockState resolve(Level level) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var tag=TagParser.parseTag(state); var key=net.minecraft.resources.ResourceLocation.parse(tag.getString("Name"));
        if(!BuiltInRegistries.BLOCK.containsKey(key)) throw new IllegalArgumentException("Missing block: "+key);
        var resolved=NbtUtils.readBlockState(level.holderLookup(Registries.BLOCK),tag);
        if(!NbtUtils.writeBlockState(resolved).equals(tag)) throw new IllegalArgumentException("Block properties no longer match: "+key);
        return resolved;
    }
    public boolean equivalent(BlockSnapshot other) {
        try { return TagParser.parseTag(state).equals(TagParser.parseTag(other.state)) &&
                (blockEntity.isEmpty()?other.blockEntity.isEmpty():!other.blockEntity.isEmpty() && TagParser.parseTag(blockEntity).equals(TagParser.parseTag(other.blockEntity))); }
        catch(Exception invalid) { return false; }
    }
}
