package uk.co.crimecraft.crimeserveressentials.presentation;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.CommandNode;
import java.util.*;
import java.util.function.Predicate;
import java.util.function.Function;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.*;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;
import uk.co.crimecraft.crimeserveressentials.permission.CommandGate;
import uk.co.crimecraft.crimeserveressentials.module.utility.CommandRoots;
import static uk.co.crimecraft.crimeserveressentials.module.utility.CommandSupport.error;
import static uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.*;
import static uk.co.crimecraft.crimeserveressentials.presentation.CommandHelpOwners.*;

/** A fresh contextual permission query on every request; no cross-player help cache. */
public final class CrimeHelp {
    public record Entry(String module, String category, String syntax, String description, List<String> nodes, boolean playerOnly) {
        public String root() { return syntax.substring(1).split(" ", 2)[0]; }
    }
    private static final int PAGE_SIZE=6;
    private static final List<Entry> CATALOG=catalog();
    private static final Set<String> TOPICS=Set.of("csessentials","crimeserveressentials","cse");
    private static final List<Entry> GUIDE=List.of(
            new Entry("","help","/help [mod|search term] [page]","Browse mods or search your available commands. Alias: /?.",List.of(),false),
            new Entry("","help","/help csessentials [page]","List your CrimeServerEssentials commands.",List.of(),false),
            new Entry("","help","/crime help [category] [page]","Browse the command guide by category.",List.of(),false));
    private final PermissionService permissions;
    private final Predicate<String> moduleEnabled;
    private final Function<CommandNode<CommandSourceStack>,Topic> owner;
    public CrimeHelp(PermissionService permissions, Predicate<String> moduleEnabled) { this(permissions,moduleEnabled,new CommandHelpOwners()::owner); }
    CrimeHelp(PermissionService permissions, Predicate<String> moduleEnabled,Function<CommandNode<CommandSourceStack>,Topic> owner) {
        this.permissions=permissions;this.moduleEnabled=moduleEnabled;this.owner=owner;
    }
    public List<Entry> visible(CommandDispatcher<CommandSourceStack> dispatcher, CommandSourceStack source) {
        return CommandGate.queryTreeEvaluation(source, () -> visibleEntries(dispatcher, source));
    }
    private List<Entry> visibleEntries(CommandDispatcher<CommandSourceStack> dispatcher, CommandSourceStack source) {
        return CATALOG.stream().filter(entry -> entry.module.isEmpty() || moduleEnabled.test(entry.module))
                .filter(entry -> CommandGate.allowsRoot(source, entry.root()))
                .filter(entry -> !entry.playerOnly || source.getEntity() instanceof net.minecraft.server.level.ServerPlayer)
                .filter(entry -> registeredPathAllowed(dispatcher,source,entry))
                .filter(entry -> CommandGate.queryCommand(source, entry.syntax.substring(1),
                        () -> entry.nodes.stream().allMatch(node -> permissions.has(source, Permissions.PREFIX+node))))
                .collect(java.util.stream.Collectors.toMap(Entry::syntax,entry->entry,(first,second)->first,LinkedHashMap::new))
                .values().stream().toList();
    }
    // Check literal branches as well as the root; contextual requirements may be stricter
    // than the documented nodes. Parameter/resource checks still belong to execution.
    private static boolean registeredPathAllowed(CommandDispatcher<CommandSourceStack> dispatcher,CommandSourceStack source,Entry entry) {
        CommandNode<CommandSourceStack> node=dispatcher.getRoot();
        for(String word:entry.syntax.substring(1).split(" ")) {
            if(word.startsWith("<")||word.startsWith("["))break;
            if(node.getRedirect()!=null) { node=node.getRedirect(); if(!CommandGate.canUse(node,source))return false; }
            node=node.getChild(word);
            if(node==null||!CommandGate.canUse(node,source))return false;
        }
        return CommandGate.allowsExecution(node, source);
    }
    public void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        // Replace all parser indexes: merging into vanilla help retains its greedy
        // argument, which would bypass this permission-filtered guide.
        for(String name:List.of("help","?"))CommandRoots.remove(dispatcher.getRoot(),name);
        var help=dispatcher.register(Commands.literal("help").executes(c->showHelp(dispatcher,c.getSource(),""))
                .then(Commands.argument("query",StringArgumentType.greedyString())
                        .suggests((c,b)->SharedSuggestionProvider.suggest(helpSuggestions(dispatcher,c.getSource()),b))
                        .executes(c->showHelp(dispatcher,c.getSource(),StringArgumentType.getString(c,"query")))));
        dispatcher.register(Commands.literal("?").executes(c->showHelp(dispatcher,c.getSource(),"")).redirect(help));
        dispatcher.register(Commands.literal("crime").executes(c -> show(dispatcher,c.getSource(),"",1))
                .then(Commands.literal("help").executes(c -> show(dispatcher,c.getSource(),"",1))
                    .then(Commands.argument("page",IntegerArgumentType.integer(1)).executes(c -> show(dispatcher,c.getSource(),"all",IntegerArgumentType.getInteger(c,"page"))))
                    .then(Commands.argument("category",StringArgumentType.word()).suggests((c,b) -> SharedSuggestionProvider.suggest(categories(visible(dispatcher,c.getSource())),b))
                        .executes(c -> show(dispatcher,c.getSource(),StringArgumentType.getString(c,"category"),1))
                        .then(Commands.argument("page",IntegerArgumentType.integer(1)).executes(c -> show(dispatcher,c.getSource(),StringArgumentType.getString(c,"category"),IntegerArgumentType.getInteger(c,"page")))))));
    }
    private List<String> helpSuggestions(CommandDispatcher<CommandSourceStack> dispatcher,CommandSourceStack source) {
        var names=new TreeSet<String>(TOPICS);
        topics(dispatcher,source).keySet().forEach(topic->names.add(topic.id()));
        return List.copyOf(names);
    }
    private int showHelp(CommandDispatcher<CommandSourceStack> dispatcher,CommandSourceStack source,String input) throws CommandSyntaxException {
        String query=input.trim();int page=1;
        int split=query.lastIndexOf(' ');String last=query.substring(split+1);
        if(last.matches("[+-]?\\d+")) {
            try { page=Integer.parseInt(last); } catch(NumberFormatException invalid) { throw error("Page number is too large."); }
            query=split<0?"":query.substring(0,split).trim();
        }
        if(page<1)throw error("Page must be at least 1.");
        if(query.isEmpty())return showIndex(dispatcher,source,page);
        String search=query.toLowerCase(Locale.ROOT);
        var available=entries(dispatcher,source,search);
        if(available.isEmpty())throw error("No available commands match that search.");
        String command="/help"+(query.isEmpty()?"":" "+query);
        return render(source,available,query.isEmpty()?"Commands":query,page,command,null);
    }
    /** Only mods with usable commands enter this live, per-source index. */
    Map<Topic,List<Entry>> topics(CommandDispatcher<CommandSourceStack> dispatcher,CommandSourceStack source) {
        return CommandGate.queryTreeEvaluation(source, () -> collectTopics(dispatcher, source));
    }
    private Map<Topic,List<Entry>> collectTopics(CommandDispatcher<CommandSourceStack> dispatcher,CommandSourceStack source) {
        var result=new LinkedHashMap<Topic,List<Entry>>();
        var cse=new ArrayList<>(GUIDE.stream().filter(entry -> entry.root().equals("crime")
                ? registeredPathAllowed(dispatcher,source,entry) : CommandGate.allowsRoot(source,entry.root())).toList());
        cse.addAll(visible(dispatcher,source));result.put(CSE,cse);
        // CSE metadata is authoritative; never fall back to a permissive shared root.
        var owned=new HashSet<>(List.of("help","?","cse","csessentials"));
        CATALOG.forEach(entry->owned.add(entry.root()));
        for(var root:dispatcher.getRoot().getChildren()) {
            if(owned.contains(root.getName())||!CommandGate.canUse(root,source)||!CommandGate.allowsRoot(source,root.getName()))continue;
            collect(root,source,"/"+root.getName(),null,result,Collections.newSetFromMap(new IdentityHashMap<>()));
        }
        result.replaceAll((topic,entries)->sorted(entries));
        return result;
    }
    List<Entry> entries(CommandDispatcher<CommandSourceStack> dispatcher,CommandSourceStack source,String query) {
        String search=query.toLowerCase(Locale.ROOT).replaceFirst("^/","").trim();
        var topics=topics(dispatcher,source);List<Entry> entries=null;
        for(var topic:topics.keySet()) {
            var names=topic.equals(CSE)?TOPICS:Set.of(topic.id().toLowerCase(Locale.ROOT));
            for(String name:names) {
                if(search.equals(name))return topics.get(topic);
                if(search.startsWith(name+" ")) { entries=new ArrayList<>(topics.get(topic));search=search.substring(name.length()).trim();break; }
            }
            if(entries!=null)break;
        }
        if(entries==null)entries=new ArrayList<>(topics.values().stream().flatMap(List::stream).toList());
        if(!search.isEmpty()) {
            String[] words=search.split("\\s+");
            entries.removeIf(entry->{String haystack=(entry.syntax+" "+entry.description).toLowerCase(Locale.ROOT);
                return Arrays.stream(words).anyMatch(word->!haystack.contains(word));});
        }
        return sorted(entries);
    }
    private static List<Entry> sorted(List<Entry> entries) {
        return entries.stream().distinct().sorted(Comparator.comparing(Entry::syntax)).toList();
    }
    private void collect(CommandNode<CommandSourceStack> node,CommandSourceStack source,String syntax,Topic inherited,
                         Map<Topic,List<Entry>> topics,Set<CommandNode<CommandSourceStack>> path) {
        if(!CommandGate.canUse(node,source)||!path.add(node))return;
        var own=owner.apply(node);var topic=own==null?inherited:own;
        if(node.getCommand()!=null && CommandGate.allowsExecution(node,source)
                && !syntax.equals("/crime") && !syntax.equals("/crime help") && !syntax.startsWith("/crime help ")) addForeign(topics,topic,syntax);
        if(node.getRedirect()!=null) {
            var target=node.getRedirect();
            if(target.getName().isEmpty()) { if(CommandGate.canUse(target,source))addForeign(topics,topic,syntax+" …"); }
            else collect(target,source,syntax,topic,topics,path);
        } else for(var child:node.getChildren()) {
            collect(child,source,syntax+" "+child.getUsageText(),topic,topics,path);
        }
        path.remove(node);
    }
    private static void addForeign(Map<Topic,List<Entry>> topics,Topic owner,String syntax) {
        var topic=owner==null?OTHER:owner;
        topics.computeIfAbsent(topic,key->new ArrayList<>()).add(new Entry(topic.id(),"server",syntax,topic.name()+" command.",List.of(),false));
    }
    private int showIndex(CommandDispatcher<CommandSourceStack> dispatcher,CommandSourceStack source,int page) throws CommandSyntaxException {
        var topics=topics(dispatcher,source);
        var mods=topics.keySet().stream().sorted(Comparator.comparing(Topic::name,String.CASE_INSENSITIVE_ORDER).thenComparing(Topic::id)).toList();
        int pages=(mods.size()+PAGE_SIZE-1)/PAGE_SIZE;
        if(page>pages)throw error("Page must be between 1 and "+pages+".");
        send(source,title("HELP","Mods with commands • Page "+page+" of "+pages));
        for(var topic:mods.subList((page-1)*PAGE_SIZE,Math.min(page*PAGE_SIZE,mods.size())))
            send(source,button(topic.name(),"/help "+topic.id(),"Open your available "+topic.name()+" commands")
                    .append(text(" — /help "+topic.id()+" • "+topics.get(topic).size()+" command entries",MUTED)));
        var navigation=text("",TEXT);
        if(page>1)navigation.append(button("Previous","/help "+(page-1),"Previous mods")).append(" ");
        if(page<pages)navigation.append(button("Next","/help "+(page+1),"Next mods")).append(" ");
        send(source,navigation.append(text("Choose a mod: /help <mod> [page]",MUTED)));return 1;
    }
    private static List<String> categories(List<Entry> entries) { var categories=new ArrayList<>(entries.stream().map(Entry::category).distinct().toList()); if(!entries.isEmpty())categories.add("all"); return categories; }
    private int show(CommandDispatcher<CommandSourceStack> dispatcher, CommandSourceStack source, String category, int page) throws CommandSyntaxException {
        var allowed=visible(dispatcher,source);
        if(category.isEmpty()) {
            send(source,title("CRIME","Your command guide"));
            if(allowed.isEmpty()) { send(source,text("No mod commands are currently available to you.",MUTED)); return 1; }
            for(var name:categories(allowed))send(source,button(name,"/crime help "+name,"Show your available "+name+" commands"));
            send(source,text("Only your current permissions and enabled modules are shown.",MUTED));return 1;
        }
        var entries=allowed.stream().filter(entry -> category.equals("all") || entry.category.equals(category)).toList();
        if(entries.isEmpty())throw uk.co.crimecraft.crimeserveressentials.module.utility.CommandSupport.error("No available commands in that category. Use /crime help.");
        return render(source,entries,category,page,"/crime help "+category,button("Categories","/crime help","Your available categories"));
    }
    private int render(CommandSourceStack source,List<Entry> entries,String topic,int page,String command,MutableComponent navigation) throws CommandSyntaxException {
        int pages=(entries.size()+PAGE_SIZE-1)/PAGE_SIZE;
        if(page>pages)throw uk.co.crimecraft.crimeserveressentials.module.utility.CommandSupport.error("Page must be between 1 and "+pages+".");
        send(source,title("HELP",topic+" • Page "+page+" of "+pages+" • "+entries.size()+" commands"));
        for(var entry:entries.subList((page-1)*PAGE_SIZE,Math.min(page*PAGE_SIZE,entries.size()))) {
            var line=text(entry.syntax,CYAN).withStyle(style -> style.withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND,entry.syntax))
                    .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,text(entry.description+"\nClick to copy the syntax into chat; replace placeholders.",TEXT))));
            send(source,line.append(text(" — "+entry.description,MUTED)));
        }
        if(navigation==null)navigation=button("Mods","/help","Back to mods with commands");
        if(page>1)navigation.append(" ").append(button("Previous",command+" "+(page-1),"Previous page"));
        if(page<pages)navigation.append(" ").append(button("Next",command+" "+(page+1),"Next page"));
        navigation.append(text("  /help <mod|search term> [page]",MUTED));
        send(source,navigation);return 1;
    }
    private static void add(List<Entry> entries,String module,String category,String syntax,String description,boolean playerOnly,String... nodes) {
        entries.add(new Entry(module,category,syntax,description,List.of(nodes),playerOnly));
    }
    private static List<Entry> catalog() {
        var e=new ArrayList<Entry>();
        add(e,"","admin","/csessentials doctor","Check storage, queues, failures, free disk space and dependencies.",false,"doctor");
        add(e,"licences","admin","/cslicence","Show production licence settings and pending offline lookups.",false,"licence.admin");
        add(e,"licences","admin","/cslicence status","Show production licence settings and registered adapters.",false,"licence.admin");
        add(e,"licences","admin","/cslicence reload","Validate and reload production licence rules.",false,"licence.admin");
        add(e,"licences","admin","/cslicence check <x> <y> <z>","Check whether a loaded machine can process in its current plot.",false,"licence.admin");
        add(e,"essentials","staff","/dossier [player|UUID]","View current restrictions, history, staff notes and recovery links.",true,"warnings","warnings.gui");
        add(e,"essentials","staff","/staffnote <player|UUID> <note>","Add a persistent staff-only note; maximum 256 characters.",false,"dossier.notes","dossier.notes.add");
        add(e,"essentials","staff","/staffnote list <player|UUID> [page]","List stable note IDs and current status.",false,"dossier.notes");
        add(e,"essentials","staff","/staffnote history <player|UUID> <note-id> [page]","Read original text and attributed revision history.",false,"dossier.notes");
        add(e,"essentials","staff","/staffnote correct <player|UUID> <note-id> <reason> <replacement>","Append a correction; quote reasons containing spaces.",false,"dossier.notes","dossier.notes.correct");
        add(e,"essentials","staff","/staffnote withdraw <player|UUID> <note-id> <reason>","Withdraw a note while retaining its original and revisions.",false,"dossier.notes","dossier.notes.withdraw");
        for(String time:List.of("day","night","midnight","noon"))
            add(e,"essentials","staff","/"+time,"Set "+time+" across all server dimensions, using vanilla time values.",false,"time."+time);
        add(e,"snapshots","inventory","/snapshots list <player|UUID> [daysAgo] [page]","Browse compressed inventory snapshots retained for 90 days.",false,"snapshots.view");
        add(e,"snapshots","inventory","/snapshots view <id> [page]","View a read-only snapshot including armour, offhand and Curios.",true,"snapshots.view");
        add(e,"snapshots","inventory","/snapshots restore <id>","Preview restoring to the original online player; confirmation and backup required.",true,"snapshots.view","snapshots.restore");
        add(e,"snapshots","inventory","/snapshots copy <id>","Preview replacing your contents with a snapshot copy; duplicates items.",true,"snapshots.view","snapshots.copy");
        add(e,"snapshots","inventory","/snapshots status","Show snapshot storage and capture timing.",false,"snapshots.view");
        add(e,"snapshots","inventory","/snapshots history <player|UUID> <page>","Browse all retained snapshot history.",false,"snapshots.view");
        for(String operation:List.of("restore","copy"))
            add(e,"snapshots","inventory","/snapshots confirm <token>","Confirm your pending snapshot preview; its operation permission is rechecked.",true,"snapshots.view","snapshots."+operation);
        add(e,"snapshots","inventory","/snapshots cancel","Cancel your snapshot preview or pending operation.",true,"snapshots.view");
        for(String name:List.of("heal","feed","repair","god","freeze","unfreeze","vanish","kill","spawn","clearinventory")) {
            String node=name.equals("unfreeze")?"freeze":name;
            add(e,"essentials","player","/"+name,"Use "+name+" on yourself.",true,node);
            add(e,"essentials","staff","/"+name+" <player>","Use "+name+" on another player.",false,node,node+".others");
        }
        add(e,"essentials","player","/fly [on|off]","Toggle or set your flight allowance.",true,"fly");
        add(e,"essentials","staff","/fly <player> [on|off]","Set flight for an eligible player.",false,"fly","fly.others");
        for(String state:List.of("on","off"))add(e,"essentials","staff","/fly "+state+" <player>","Set another eligible player's flight allowance.",false,"fly","fly.others");
        for(String kind:List.of("fly","walk")) {
            add(e,"essentials","player","/speed <0–10>","Set speed for your current movement mode; its speed permission is required.",true,"speed."+kind);
            add(e,"essentials","player","/speed "+kind+" <0–10>","Set your "+kind+" speed; 1 is normal.",true,"speed."+kind);
            add(e,"essentials","staff","/speed "+kind+" <0–10> <player>","Set an eligible player's speed.",false,"speed."+kind,"speed."+kind+".others");
        }
        for(var pair:Map.of("gmc","creative","gms","survival","gma","adventure","gmsp","spectator").entrySet()) {
            add(e,"essentials","player","/"+pair.getKey(),"Enter "+pair.getValue()+" mode.",true,"gamemode."+pair.getValue());
            add(e,"essentials","staff","/"+pair.getKey()+" <player>","Set another player's gamemode.",false,"gamemode."+pair.getValue(),"gamemode."+pair.getValue()+".others");
        }
        for(String name:List.of("afk","anvil","workbench","furnace","cartographytable","grindstone","loom","smithingtable","stonecutter","hat","itemdb","top","setspawn","exp","enderchest"))
            add(e,"essentials","player","/"+name,switch(name){case "afk"->"Toggle AFK; replaces your tab tag while away.";case "top"->"Reach the highest safe surface, including water/leaves.";case "itemdb"->"Inspect your held item's ID/components.";default->"Use "+name+".";},true,name);
        add(e,"essentials","player","/back","Return to your previous teleport or death location, if safe.",true,"back");
        add(e,"essentials","player","/disposal","Open trash; discarded items are deleted on close. Alias: /trash.",true,"disposal");
        add(e,"essentials","inventory","/clearinventory confirm <token>","Confirm your pending inventory clear; target permissions are rechecked.",false,"clearinventory");
        for(String name:List.of("itemname","itemlore"))add(e,"essentials","player","/"+name+" <text|clear>","Change or clear held item text.",true,name);
        add(e,"essentials","player","/firework power <0–3>","Set held rocket flight power.",true,"firework");
        for(String mode:List.of("add","set")) {
            add(e,"essentials","player","/exp "+mode+" <levels>","Change your experience levels.",true,"exp");
            add(e,"essentials","staff","/exp "+mode+" <levels> <player>","Change another player's levels.",false,"exp","exp.others");
        }
        add(e,"essentials","player","/discord","Show the configured Discord invite.",false,"discord");
        add(e,"essentials","player","/list","List visible online players.",false,"list");
        add(e,"essentials","staff","/seen <player>","Show online status or recorded logout.",false,"seen");
        add(e,"essentials","staff","/near [radius]","List visible nearby players.",true,"near");
        add(e,"essentials","staff","/tpoffline <player|UUID>","Teleport to an existing offline save.",true,"tpoffline");
        add(e,"essentials","staff","/burn <player> [seconds]","Ignite an online player for 1–300 seconds.",false,"burn");
        add(e,"essentials","staff","/spawnmob <mob>[:data] [amount]","Spawn at your targeted block; supports modded entity IDs and Tab completion.",true,"spawnmob");
        add(e,"essentials","staff","/spawnmob <mob>[:data] <amount> <player>","Spawn at an online player in their dimension.",false,"spawnmob","spawnmob.others");
        add(e,"essentials","staff","/spawnmob <mob>[:data],<passenger>[:data] [amount] [player]","Spawn stacks; each following entity rides the previous one. The entity limit includes passengers.",false,"spawnmob","spawnmob.stack");
        add(e,"essentials","staff","/freeze <player> <duration> [reason]","Apply a timed freeze.",false,"freeze","freeze.others");
        add(e,"essentials","staff","/freeze <duration> <player> [reason]","Apply a timed freeze using duration-first syntax.",false,"freeze","freeze.others");
        add(e,"essentials","staff","/sudo <player> <command>","Run a command with the target's own permissions.",false,"sudo");
        add(e,"essentials","inventory","/invsee <player|UUID>","Inspect online inventory; edits require invsee.edit.",true,"invsee");
        add(e,"essentials","inventory","/invsee <player|UUID> curios [page]","Inspect Curios equipment/cosmetics.",true,"invsee","invsee.curios");
        add(e,"essentials","inventory","/invsee <offline-player|UUID>","Inspect an offline save; unreadable items force read-only.",true,"invsee","invsee.offline");
        add(e,"essentials","inventory","/enderchest <player|UUID>","Inspect another player's ender chest; edits need others.edit.",true,"enderchest","enderchest.others");
        add(e,"essentials","inventory","/enderchest <offline-player|UUID>","Inspect an offline ender chest.",true,"enderchest","enderchest.others","enderchest.others.offline");
        add(e,"chat","chat","/tags","Open the tag picker.",true,"tags");
        add(e,"chat","chat","/tags search <query>","Search permitted tags.",true,"tags","tags.search");
        add(e,"chat","chat","/tags select <tag>","Select a tag you have tags.<tag> permission for.",true,"tags");
        add(e,"chat","chat","/tags clear","Remove your selected tag.",true,"tags");
        add(e,"chat","chat","/nick <nickname|off>","Set/reset your nickname.",true,"nick");
        add(e,"chat","staff","/nick <nickname|off> <player>","Set another player's nickname.",false,"nick","nick.others");
        add(e,"chat","chat","/msg <player|selector> <message>","Send a private message; selectors require vanilla selector permission. Aliases: /tell, /w.",false,"msg");
        add(e,"chat","chat","/reply <message>","Reply to your last correspondent. Alias: /r.",true,"reply","msg");
        for(String name:List.of("msgtoggle","socialspy"))add(e,"chat",name.equals("socialspy")?"staff":"chat","/"+name,"Toggle "+(name.equals("socialspy")?"private-message staff monitoring.":"incoming private messages."),true,name);
        add(e,"chat","chat","/ignore <player> [duration]","Ignore a player indefinitely or temporarily.",true,"ignore");
        add(e,"chat","chat","/unignore <player>","Remove an ignore.",true,"ignore");
        add(e,"chat","staff","/mute <player> [duration] [reason]","Apply a permanent or timed mute.",false,"mute");
        add(e,"chat","staff","/unmute <player>","Remove a mute.",false,"mute");
        add(e,"chat","staff","/broadcast <message>","Broadcast chat text; /broadcast chat also works.",false,"broadcast");
        add(e,"chat","staff","/broadcast chat <message>","Broadcast a chat message.",false,"broadcast");
        add(e,"chat","staff","/broadcast screen <message>","Broadcast a screen title.",false,"broadcast","broadcast.screen");
        for(String name:List.of("ban","banip","unban","unbanip"))add(e,"essentials","moderation","/"+name+" <target>"+(name.startsWith("un")?"":" [reason]"),"Manage "+(name.endsWith("ip")?"IP":"player")+" bans.",false,name);
        for(String name:List.of("tempban","tempbanip"))add(e,"essentials","moderation","/"+name+" <target> <duration> [reason]","Apply a timed ban.",false,name);
        add(e,"essentials","moderation","/warn <player> <reason>","Record and deliver a warning.",false,"warn");
        add(e,"essentials","moderation","/warnings <player> [page]","Read moderation history.",false,"warnings");
        add(e,"essentials","moderation","/warnings <player> gui","Open filtered moderation history.",true,"warnings","warnings.gui");
        add(e,"essentials","moderation","/punishments [player]","Open moderation-history screens.",true,"warnings","warnings.gui");
        add(e,"essentials","staff","/lag","Show server health. Alias: /gc.",false,"lag");
        add(e,"essentials","staff","/lag profile [5–60 seconds]","Sample server performance.",false,"lag","lag.profile");
        add(e,"alts","moderation","/alts <player|UUID> [page]","Read possible-alt history.",false,"alts.view");
        add(e,"alts","moderation","/alts review <player> <other> <possible|confirmed|household> <note>","Record an alt-pair review.",false,"alts.view","alts.review");
        add(e,"audit","audit","/csaudit status","Show audit storage/capture health.",false,"audit.lookup");
        add(e,"audit","audit","/csaudit quarantine list [page]","List unreviewed audit quarantine entries.",false,"audit.quarantine.view");
        add(e,"audit","audit","/csaudit quarantine all [page]","Include acknowledged quarantine evidence.",false,"audit.quarantine.view");
        add(e,"audit","audit","/csaudit quarantine export <id>","Export raw quarantine evidence and metadata.",false,"audit.quarantine.view","audit.quarantine.export");
        add(e,"audit","audit","/csaudit quarantine acknowledge <id> <reason>","Record an attributed review without deleting evidence.",false,"audit.quarantine.view","audit.quarantine.acknowledge");
        add(e,"audit","audit","/csaudit purge <7d|1m|6m|1y>","Preview permanently deleting older audit history; requires confirmation.",false,"audit.purge");
        add(e,"audit","audit","/csaudit lookup [filters]","Search recorded actions.",false,"audit.lookup");
        add(e,"audit","audit","/csaudit show <id>","Show record details and snapshots.",false,"audit.lookup");
        add(e,"audit","audit","/csaudit inspect","Toggle the block inspector.",true,"audit.inspect");
        for(String scope:List.of("block","chunk"))add(e,"audit","audit","/csaudit rollback "+scope+" [minutes] [player]","Preview a guarded rollback.",true,"audit.rollback");
        add(e,"audit","audit","/csaudit rollback at <x y z> [minutes] [player]","Preview rollback at loaded coordinates.",false,"audit.rollback");
        add(e,"audit","audit","/csaudit restore <batch>","Preview restoration of a rollback batch.",false,"audit.restore");
        add(e,"audit","audit","/csaudit recover <batch>","Preview recovery of interrupted changes.",false,"audit.restore");
        for(String scope:List.of("block","chunk"))add(e,"audit","audit","/csaudit restore "+scope+" <batch>","Preview restoration in the selected block or current chunk.",true,"audit.restore");
        add(e,"audit","audit","/csaudit restore at <batch> <x y z>","Preview restoration at loaded coordinates.",false,"audit.restore");
        for(String operation:List.of("rollback","restore"))
            add(e,"audit","audit","/csaudit confirm <token>","Confirm your recovery preview; its operation permission is rechecked.",false,"audit."+operation);
        for(String permission:List.of("lookup","inspect","rollback","restore","purge","quarantine.view"))
            add(e,"audit","audit","/csaudit cancel","Cancel your pending audit preview or recovery operation.",false,"audit."+permission);
        add(e,"audit","audit","/csaudit purge confirm <token>","Confirm your pending history purge.",false,"audit.purge");
        add(e,"audit","audit","/csaudit purge cancel","Cancel your pending purge preview.",false,"audit.purge");
        add(e,"","admin","/csessentials reload","Validate and reload all module settings.",false,"reload");
        add(e,"essentials","staff","/staffnote add <player|UUID> <note>","Add a persistent staff-only note.",false,"dossier.notes","dossier.notes.add");
        add(e,"disclaimer","player","/disclaimer","Reopen your acknowledgement notice.",true,"disclaimer");
        add(e,"disclaimer","player","/disclaimer accept <token> age-confirmed acknowledged","Acknowledge both statements in your current disclaimer session.",true,"disclaimer");
        add(e,"disclaimer","player","/disclaimer decline <token>","Decline the current disclaimer and disconnect.",true,"disclaimer");
        add(e,"disclaimer","admin","/disclaimerreset <player>","Require fresh acknowledgement from a saved player.",false,"disclaimer.reset");
        for(var alias:Map.of("cse","csessentials","trash","disposal","tell","msg","w","msg","r","reply","gc","lag","ban-ip","banip").entrySet()) {
            for(var entry:List.copyOf(e))if(entry.root().equals(alias.getValue()))
                add(e,entry.module,entry.category,"/"+alias.getKey()+entry.syntax.substring(entry.root().length()+1),entry.description,entry.playerOnly,entry.nodes.toArray(String[]::new));
        }
        return List.copyOf(e);
    }
}
