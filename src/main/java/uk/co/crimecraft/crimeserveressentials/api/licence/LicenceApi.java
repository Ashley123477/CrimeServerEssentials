package uk.co.crimecraft.crimeserveressentials.api.licence;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

/** Server-thread API. Adapters must check BEFORE changing progress, consuming inputs/energy or creating output. */
public final class LicenceApi {
    public static final ResourceLocation INSCRIBER = ResourceLocation.parse("ae2:inscriber");
    public static final ResourceLocation BLOCK_TICK = ResourceLocation.parse("crimeserveressentials:block_entity_tick");
    public static final ResourceLocation ITEM_USE = ResourceLocation.parse("crimeserveressentials:item_use");
    private static final Map<ResourceLocation, Capabilities> ADAPTERS = new LinkedHashMap<>();
    private static volatile java.util.function.Function<Process, Decision> checker;
    private static volatile Set<ResourceLocation> active = Set.of();
    private static volatile java.util.function.BiPredicate<ResourceLocation, ResourceLocation> machineFilter = (adapter, machine) -> false;
    static {
        registerAdapter(INSCRIBER, new Capabilities(true, true, false));
        registerAdapter(BLOCK_TICK, new Capabilities(false, false, false));
        registerAdapter(ITEM_USE, new Capabilities(true, false, false));
    }
    private LicenceApi() {}

    /** Register in common setup, before server startup/config validation. A multiblock adapter must supply its entire footprint. */
    public static synchronized void registerAdapter(ResourceLocation id, Capabilities capabilities) {
        Objects.requireNonNull(id); Objects.requireNonNull(capabilities);
        var previous = ADAPTERS.putIfAbsent(id, capabilities);
        if (previous != null && !previous.equals(capabilities)) throw new IllegalArgumentException("Adapter already registered: " + id);
    }
    public static synchronized Map<ResourceLocation, Capabilities> adapters() { return Map.copyOf(ADAPTERS); }
    public static Decision check(Process process) {
        var current = checker;
        return current == null ? Decision.deny("Licence service is not ready", Set.of()) : current.apply(process);
    }
    /** Fast path for native hooks; also leaves integrated/client worlds alone when CSE's dedicated service is absent. */
    public static boolean active(ResourceLocation adapter) { return active.contains(adapter); }
    public static boolean mayApply(ResourceLocation adapter, ResourceLocation machine) { return machineFilter.test(adapter, machine); }
    /** Internal lifecycle entry point. External adapters only need registerAdapter and check. */
    public static void install(java.util.function.Function<Process, Decision> service, Set<ResourceLocation> adapters,
                               java.util.function.BiPredicate<ResourceLocation, ResourceLocation> filter) {
        checker = service; machineFilter = filter; active = Set.copyOf(adapters);
    }

    public record Capabilities(boolean inputs, boolean outputs, boolean multiblock) {}
    /** Stacks are borrowed for this synchronous call and must not be mutated by a checker. */
    public record Process(ServerLevel level, ResourceLocation adapter, ResourceLocation machine, BlockPos controller,
                          List<BlockPos> footprint, List<ItemStack> inputs, List<ItemStack> outputs) {
        public Process {
            Objects.requireNonNull(level); Objects.requireNonNull(adapter); Objects.requireNonNull(machine);
            controller = Objects.requireNonNull(controller).immutable();
            if (footprint.isEmpty() || footprint.size() > 65_536) throw new IllegalArgumentException("Footprint must contain 1..65536 positions");
            footprint = footprint.stream().map(BlockPos::immutable).distinct().toList();
            if (!footprint.contains(controller)) throw new IllegalArgumentException("Footprint must include the controller");
            inputs = List.copyOf(inputs); outputs = List.copyOf(outputs);
        }
        public static Process single(ServerLevel level, ResourceLocation adapter, ResourceLocation machine,
                                     BlockPos pos, List<ItemStack> inputs, List<ItemStack> outputs) {
            return new Process(level, adapter, machine, pos, List.of(pos), inputs, outputs);
        }
    }
    public record Decision(boolean allowed, String reason, Set<String> missingLicences) {
        public Decision { missingLicences = Set.copyOf(missingLicences); }
        public static Decision allow() { return new Decision(true, "Allowed", Set.of()); }
        public static Decision deny(String reason, Set<String> missing) { return new Decision(false, reason, missing); }
    }
}
