package uk.co.crimecraft.crimeserveressentials.module.audit;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import java.lang.reflect.Field;
import java.util.*;

/** Optional CEconomy bridge: no CEconomy classes are linked when the mod is absent. */
public final class EconomyAudit {
    private static final Map<Object,java.lang.ref.WeakReference<BlockEntity>> BANKS=Collections.synchronizedMap(new WeakHashMap<>());
    public static void bind(Object inventory,BlockEntity bank) { BANKS.put(inventory,new java.lang.ref.WeakReference<>(bank)); }
    public static Object call(Object object,String method) {
        try { return object.getClass().getMethod(method).invoke(object); }
        catch(ReflectiveOperationException failure) { throw new IllegalStateException("CEconomy audit API mismatch: "+method,failure); }
    }
    public static Object field(Object object,String name) {
        for(Class<?> type=object.getClass();type!=null;type=type.getSuperclass()) {
            try { Field field=type.getDeclaredField(name); field.setAccessible(true); return field.get(object); }
            catch(NoSuchFieldException absent) { /* try parent */ }
            catch(ReflectiveOperationException failure) { throw new IllegalStateException(failure); }
        }
        return null;
    }
    public static long balance(Object inventory) { return ((Number)call(inventory,"getCurrency")).longValue(); }
    public static BlockPos anchor(Object packet,ServerPlayer player) {
        Object pos=field(packet,"pos"); return pos instanceof BlockPos p?p:player.blockPosition();
    }
    public static void changed(Object inventory,long before) {
        var audit=AuditService.active(); if(audit==null) return;
        try {
            long after=balance(inventory); if(before==after) return;
            var context=AuditContext.current();
            var ref=BANKS.get(inventory); var bank=ref==null?null:ref.get();
            var owner=field(inventory,"player");
            ServerPlayer player=owner instanceof ServerPlayer p?p:context==null || context.uuid().isEmpty()?null:audit.server().getPlayerList().getPlayer(UUID.fromString(context.uuid()));
            var level=bank!=null && bank.getLevel() instanceof net.minecraft.server.level.ServerLevel l?l:player==null?null:player.serverLevel();
            if(level==null) {
                audit.unlocated(inventory.getClass().getSimpleName().startsWith("Item")?"wallet":"bank",inventory.getClass().getName(),
                        "delta="+(after-before)+"; location/holder unavailable; cause="+(context==null?"automation/other-mod":context.cause()),Long.toString(before),Long.toString(after)); return;
            }
            BlockPos pos=bank!=null?bank.getBlockPos():context!=null?context.anchor():player.blockPosition();
            String kind=inventory.getClass().getSimpleName().replace("CurrencyInventory","").toLowerCase(Locale.ROOT);
            String action=kind.equals("item")?"wallet":kind.equals("ender")?"ender_bank":"bank";
            String target=bank!=null?net.minecraft.core.registries.BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(bank.getType())+"@"+pos.toShortString():player==null?"unknown":player.getUUID().toString();
            var wallet=field(inventory,"stack");
            String details="delta="+(after-before)+"; cause="+(context==null?"automation/other-mod":context.cause());
            if(wallet instanceof net.minecraft.world.item.ItemStack stack) details+="; wallet="+AuditService.item(stack,level);
            audit.record(level,pos,context==null?"":context.uuid(),context==null?"#environment":context.name(),action,target,details,
                    Long.toString(before),Long.toString(after),context==null?UUID.randomUUID().toString():context.transaction());
        } catch(Exception failure) { audit.captureFailure(failure); }
    }
    /** Snapshot the ordinary quote before commit changes stock or dynamic pricing. Rejected quotes never interrupt gameplay. */
    public record OrdinaryTrade(net.minecraft.world.item.ItemStack stack,long price,int amount,boolean sell) {}
    public static OrdinaryTrade ordinaryTrade(Object post,int amount) {
        try {
            int set=((Number)call(post,"getTradeAmount")).intValue();
            if(set<=0 || amount<=0 || amount%set!=0) return null;
            long price=((Number)post.getClass().getMethod("getBulkTradePrice",int.class).invoke(post,amount/set)).longValue();
            return new OrdinaryTrade(((net.minecraft.world.item.ItemStack)call(post,"getTradeStack")).copy(),price,amount,(Boolean)call(post,"isBuyMode"));
        } catch(Exception rejectedQuote) { return null; /* CEconomy validates and reports rejected quotes itself. */ }
    }
    public static void successfulTrade(Object post,net.minecraft.world.entity.player.Player entity,net.minecraft.world.item.ItemStack stack,long price,int amount,boolean sell) {
        if(!(entity instanceof ServerPlayer player) || AuditService.active()==null) return;
        try {
            var block=(BlockEntity)post;
            AuditService.active().record(player,sell?"trade_sell":"trade_buy",block.getBlockPos(),stack.getItem().toString(),
                    "count="+amount+"; price="+price+"; admin="+call(post,"isAdminMode")+"; fileKey="+call(post,"getFileKey")
                            +"; owner="+call(call(post,"getSecurityProfile"),"getOwnerName")+"; ownerUUID="+call(call(post,"getSecurityProfile"),"getOwnerID"),
                    "",AuditService.item(stack.copyWithCount(1),player.serverLevel()));
        } catch(Exception failure) { AuditService.active().captureFailure(failure); }
    }
}

