package uk.co.crimecraft.crimeserveressentials.module.utility;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import uk.co.crimecraft.crimeserveressentials.EssentialsConfig;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;
import static uk.co.crimecraft.crimeserveressentials.module.utility.CommandSupport.*;

/** Essentials-style spawning, using the live registry so modded entity IDs work too. */
public final class SpawnMobCommands {
    private static final String USAGE = "Usage: /spawnmob <mob>[:data][,<passenger>[:data]] [amount] [player]";
    private static final int TARGET_RANGE = 100;
    private final PermissionService permissions;
    private final BooleanSupplier enabled;
    private final IntSupplier limit;
    private final BiFunction<EntityType<?>, ServerLevel, Entity> factory;

    public SpawnMobCommands(PermissionService permissions, BooleanSupplier enabled) {
        this(permissions, enabled, () -> EssentialsConfig.SPAWN_MOB_LIMIT.get(), EntityType::create);
    }

    SpawnMobCommands(PermissionService permissions, BooleanSupplier enabled, IntSupplier limit,
                     BiFunction<EntityType<?>, ServerLevel, Entity> factory) {
        this.permissions = permissions;
        this.enabled = enabled;
        this.limit = limit;
        this.factory = factory;
    }

    private boolean has(CommandSourceStack source, String node) {
        return enabled.getAsBoolean() && permissions.has(source, node);
    }

    private void require(CommandSourceStack source, String node) throws CommandSyntaxException {
        if (!has(source, node)) throw error("You do not have permission to do that.");
    }

    public void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        // A greedy built-in argument accepts ':' and ',' without a custom client argument serializer.
        dispatcher.register(Commands.literal("spawnmob").requires(source -> has(source, Permissions.SPAWN_MOB))
                .executes(context -> { require(context.getSource(), Permissions.SPAWN_MOB); throw error(USAGE); })
                .then(Commands.argument("arguments", StringArgumentType.greedyString())
                        .suggests((context, builder) -> suggest(context.getSource(), builder))
                        .executes(context -> spawn(context.getSource(), StringArgumentType.getString(context, "arguments")))));
    }

    record Spec(EntityType<?> type, ResourceLocation id, String data) {}

    static Spec parseSpec(String input) throws CommandSyntaxException {
        String value = input.toLowerCase(Locale.ROOT);
        var type = findType(value);
        String data = "";
        if (type == null) {
            int colon = value.lastIndexOf(':');
            if (colon > 0 && colon < value.length() - 1) {
                type = findType(value.substring(0, colon));
                data = value.substring(colon + 1);
            }
        }
        if (type == null || !type.canSummon()) throw error("Unknown or unspawnable mob: " + input + ". Use Tab to list entity IDs.");
        return new Spec(type, BuiltInRegistries.ENTITY_TYPE.getKey(type), data);
    }

    private static EntityType<?> findType(String value) {
        var id = ResourceLocation.tryParse(value);
        if (id != null && BuiltInRegistries.ENTITY_TYPE.containsKey(id)) return BuiltInRegistries.ENTITY_TYPE.get(id);
        // Preserve familiar spellings such as CaveSpider and ZombiePigman; namespaces stay exact.
        if (value.contains(":")) return null;
        String alias = switch (value.replace("_", "").replace("-", "")) {
            case "pigzombie", "zombiepigman" -> "zombifiedpiglin";
            case "mushroomcow" -> "mooshroom";
            default -> value.replace("_", "").replace("-", "");
        };
        for (var entry : BuiltInRegistries.ENTITY_TYPE.entrySet()) {
            var key = entry.getKey().location();
            if (key.getNamespace().equals("minecraft") && key.getPath().replace("_", "").equals(alias)) return entry.getValue();
        }
        return null;
    }

    private int spawn(CommandSourceStack source, String arguments) throws CommandSyntaxException {
        require(source, Permissions.SPAWN_MOB);
        String[] args = arguments.trim().split("\\s+");
        if (args.length > 3) throw error(USAGE);
        int amount = 1;
        if (args.length >= 2) {
            try { amount = Integer.parseInt(args[1]); }
            catch (NumberFormatException failure) { throw error("Amount must be a positive whole number. " + USAGE); }
        }
        String[] parts = args[0].split(",", -1);
        int maximum = limit.getAsInt();
        if (amount < 1 || parts.length > maximum || amount > maximum / parts.length)
            throw error("Spawn limit is " + maximum + " entities per command, including passengers; amount must be at least 1.");
        if (parts.length > 1) require(source, Permissions.SPAWN_MOB_STACK);
        var specs = new ArrayList<Spec>();
        for (String part : parts) specs.add(parseSpec(part));

        ServerLevel level;
        Vec3 position;
        if (args.length == 3) {
            require(source, Permissions.others(Permissions.SPAWN_MOB));
            var target = online(source.getServer(), args[2]);
            if (source.isPlayer() && PlayerState.hiddenFrom(target, source.getEntity())) throw error("Player is not online.");
            level = target.serverLevel();
            position = target.position();
        } else {
            if (!source.isPlayer()) throw error("Console must specify an amount and online player. " + USAGE);
            var player = source.getPlayerOrException();
            var hit = player.pick(TARGET_RANGE, 0, false);
            if (!(hit instanceof BlockHitResult block) || hit.getType() != HitResult.Type.BLOCK)
                throw error("Look at a block within " + TARGET_RANGE + " blocks, or specify an online player.");
            level = player.serverLevel();
            position = Vec3.atBottomCenterOf(block.getBlockPos().relative(block.getDirection()));
        }
        BlockPos pos = BlockPos.containing(position);
        if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos) || !level.isInWorldBounds(pos))
            throw error("The spawn location must be in a loaded chunk, inside the world border and build height.");

        int spawned;
        try (var batch = new SpawnMobBatch(level, maximum)) {
            // Validate all requested data before finalizing or adding any entities.
            var stacks = new ArrayList<List<Entity>>();
            var modifiers = new ArrayList<Runnable>();
            for (int i = 0; i < amount; i++) {
                var stack = new ArrayList<Entity>();
                for (var spec : specs) {
                    var entity = factory.apply(spec.type(), level);
                    if (entity == null) throw error("Unable to create " + spec.id() + " in this world.");
                    batch.include(entity);
                    entity.moveTo(position.x, position.y, position.z, source.getRotation().y, 0);
                    modifiers.add(modifier(entity, spec.data()));
                    stack.add(entity);
                }
                stacks.add(stack);
            }
            for (var stack : stacks) for (var entity : stack) {
                // Do not let a zombie commandeer an existing chicken during preflight.
                if (entity instanceof Mob mob)
                    EventHooks.finalizeMobSpawn(mob, level, level.getCurrentDifficultyAt(pos), MobSpawnType.COMMAND,
                            mob instanceof Zombie ? new Zombie.ZombieGroupData(Zombie.getSpawnAsBabyOdds(level.getRandom()), false) : null);
            }
            modifiers.forEach(Runnable::run);
            for (var stack : stacks) {
                // Like Essentials, each following entry rides the preceding entity.
                for (int i = 1; i < stack.size(); i++) {
                    var vehicle = stack.get(i - 1);
                    var passenger = stack.get(i);
                    if (!passenger.startRiding(vehicle, true)) throw error("These entities cannot be stacked.");
                    vehicle.positionRider(passenger);
                }
            }
            spawned = batch.commit();
        } catch (IllegalStateException failure) { throw error(failure.getMessage()); }
        reply(source, "Spawned " + spawned + " entities (" + args[0] + ").");
        return spawned;
    }

    static Runnable modifier(Entity entity, String data) throws CommandSyntaxException {
        if (data.isEmpty()) return () -> {};
        if (data.equals("baby") || data.equals("adult")) {
            boolean baby = data.equals("baby");
            if (entity instanceof AgeableMob mob) return () -> mob.setBaby(baby);
            if (entity instanceof Zombie zombie) return () -> zombie.setBaby(baby);
        }
        if ((data.equals("charged") || data.equals("powered")) && entity instanceof Creeper creeper) return () -> {
            var tag = new CompoundTag();
            creeper.addAdditionalSaveData(tag);
            tag.putBoolean("powered", true);
            creeper.readAdditionalSaveData(tag);
        };
        if (entity instanceof Sheep sheep) {
            for (var color : DyeColor.values()) if (color.getName().equals(data)) return () -> sheep.setColor(color);
            if (data.equals("sheared")) return () -> sheep.setSheared(true);
        }
        if (entity instanceof Slime slime && data.matches("[0-9]{1,2}")) {
            int size = Integer.parseInt(data);
            if (size >= 1 && size <= 16) return () -> slime.setSize(size, true);
        }
        throw error("Unsupported mob data: " + data + ". Use baby/adult, creeper:charged, sheep:<colour|sheared>, or slime/magma_cube:<1-16> on compatible mobs.");
    }

    private CompletableFuture<Suggestions> suggest(CommandSourceStack source, SuggestionsBuilder builder) {
        if (!has(source, Permissions.SPAWN_MOB)) return builder.buildFuture();
        String input = builder.getRemaining();
        int space = input.length() - 1;
        while (space >= 0 && !Character.isWhitespace(input.charAt(space))) space--;
        String[] args = input.split("\\s+", -1);
        if (args.length == 2) return SharedSuggestionProvider.suggest(List.of("1", "5", "10").stream()
                .filter(value -> Integer.parseInt(value) <= limit.getAsInt() / args[0].split(",", -1).length), builder.createOffset(builder.getStart() + space + 1));
        if (args.length == 3 && has(source, Permissions.others(Permissions.SPAWN_MOB)))
            return SharedSuggestionProvider.suggest(source.getServer().getPlayerList().getPlayers().stream()
                    .filter(player -> !source.isPlayer() || !PlayerState.hiddenFrom(player, source.getEntity())).map(player -> player.getGameProfile().getName()),
                    builder.createOffset(builder.getStart() + space + 1));
        if (args.length != 1) return builder.buildFuture();
        int comma = input.lastIndexOf(',');
        if (comma >= 0 && !has(source, Permissions.SPAWN_MOB_STACK)) return builder.buildFuture();
        var offset = builder.createOffset(builder.getStart() + comma + 1);
        var names = new ArrayList<String>();
        for (var entry : BuiltInRegistries.ENTITY_TYPE.entrySet()) if (entry.getValue().canSummon()) {
            var id = entry.getKey().location();
            names.add(id.toString());
            if (id.getNamespace().equals("minecraft")) names.add(id.getPath());
        }
        for (String prefix : List.of("", "minecraft:")) {
            for (String mob : List.of("zombie", "cow", "pig", "sheep", "chicken", "villager"))
                for (String data : List.of("baby", "adult")) names.add(prefix + mob + ":" + data);
            for (String data : List.of("charged", "powered")) names.add(prefix + "creeper:" + data);
            for (var color : DyeColor.values()) names.add(prefix + "sheep:" + color.getName());
            names.add(prefix + "sheep:sheared");
            for (String mob : List.of("slime", "magma_cube"))
                for (int size = 1; size <= 16; size++) names.add(prefix + mob + ":" + size);
        }
        return SharedSuggestionProvider.suggest(names, offset);
    }
}
