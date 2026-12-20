package com.rankplugins.killboard;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

final class KillBoardCommand implements CommandExecutor, TabCompleter {
    private static final String PFX = "&6&l[KillBoard] &7";
    private static final List<String> TOP = List.of("help", "top", "rank", "set", "remove", "reset", "bot", "board", "title", "reload");
    private static final List<String> BOARD = List.of("create", "move", "remove", "rebuild", "scale", "height", "bg", "flip", "list", "refresh");

    private final KillBoard plugin;

    KillBoardCommand(KillBoard plugin) {
        this.plugin = plugin;
    }

    private void msg(CommandSender s, String m) { s.sendMessage(KillBoard.color(PFX + m)); }
    private void raw(CommandSender s, String m) { s.sendMessage(KillBoard.color(m)); }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (a.length == 0 || a[0].equalsIgnoreCase("help")) {
            help(s);
            return true;
        }
        String sub = a[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "top" -> top(s);
            case "rank" -> rank(s, a);
            case "set", "remove", "reset", "bot", "board", "title", "reload" -> {
                if (!s.hasPermission("killboard.admin")) {
                    msg(s, "&cYou don't have permission.");
                    return true;
                }
                admin(s, sub, a);
            }
            default -> help(s);
        }
        return true;
    }

    private void help(CommandSender s) {
        raw(s, "&6&l━━ KillBoard ━━");
        raw(s, "&e/kb top &7- show the Top 10");
        raw(s, "&e/kb rank [player] &7- show someone's rank");
        if (!s.hasPermission("killboard.admin")) return;
        raw(s, "&e/kb set <player|bot> <1-10> &7- force a rank");
        raw(s, "&e/kb remove <player|bot> &7- remove from Top 10");
        raw(s, "&e/kb reset confirm &7- wipe the whole ladder");
        raw(s, "&e/kb bot add|remove|list [name] &7- register bots");
        raw(s, "&e/kb title <text> &7- change billboard title");
        raw(s, "&e/kb reload &7- reload config.yml");
        raw(s, "&e/kb board &7- billboard commands (create/move/remove/rebuild/scale/height/bg/flip/list)");
    }

    private void boardHelp(CommandSender s) {
        raw(s, "&6&l━━ Billboard ━━");
        raw(s, "&e/kb board create <id> [width] [height] &7- builds a block billboard 4 blocks in front of you (default 15x10), facing you");
        raw(s, "&e/kb board move <id> &7- rebuild it in front of where you stand now");
        raw(s, "&e/kb board remove <id> &7- removes it and restores the old blocks");
        raw(s, "&e/kb board rebuild <id> &7- re-place the blocks if damaged");
        raw(s, "&e/kb board scale <id> <0.3-3> &7- text size multiplier");
        raw(s, "&e/kb board height <id> <blocks> &7- move the text up/down (negative ok)");
        raw(s, "&e/kb board bg <id> <on|off> &7- dark box behind the text");
        raw(s, "&e/kb board flip <id> &7- turn the text 180 if it looks mirrored");
        raw(s, "&e/kb board list &7| &e/kb board refresh");
    }

    private void top(CommandSender s) {
        RankManager rm = plugin.ranks();
        raw(s, "&6&l✦ TOP 10 ✦");
        for (int r = 1; r <= RankManager.MAX; r++) {
            RankManager.Entry e = rm.entry(r);
            if (e == null) raw(s, "&8#" + r + " - empty -");
            else raw(s, "&e#" + r + " &f" + e.name() + (e.bot() ? " &b[BOT]" : ""));
        }
    }

    private void rank(CommandSender s, String[] a) {
        RankManager rm = plugin.ranks();
        RankManager.Fighter f;
        if (a.length >= 2) f = rm.resolve(a[1]);
        else if (s instanceof Player p) f = rm.fighterOf(p);
        else f = null;
        if (f == null) {
            msg(s, "&cPlayer not found.");
            return;
        }
        int r = rm.rankOf(f.id());
        msg(s, "&e" + f.name() + (r > 0 ? " &7is rank &6#" + r : " &7is not in the Top 10"));
    }

    private void admin(CommandSender s, String sub, String[] a) {
        RankManager rm = plugin.ranks();
        switch (sub) {
            case "set" -> {
                if (a.length < 3) { msg(s, "&cUsage: /kb set <player|bot> <1-10>"); return; }
                RankManager.Fighter f = rm.resolve(a[1]);
                if (f == null) { msg(s, "&cUnknown player. For a bot run &e/kb bot add " + a[1] + " &cfirst."); return; }
                int r;
                try { r = Integer.parseInt(a[2]); } catch (NumberFormatException ex) { msg(s, "&cRank must be a number 1-10."); return; }
                if (!rm.setRank(f, r)) { msg(s, "&cRank must be between 1 and 10."); return; }
                msg(s, "&e" + f.name() + " &7is now rank &6#" + r);
            }
            case "remove" -> {
                if (a.length < 2) { msg(s, "&cUsage: /kb remove <player|bot>"); return; }
                RankManager.Fighter f = rm.resolve(a[1]);
                if (f == null || !rm.removeRank(f.id())) { msg(s, "&cThat player is not in the Top 10."); return; }
                msg(s, "&e" + f.name() + " &7removed from the Top 10.");
            }
            case "reset" -> {
                if (a.length < 2 || !a[1].equalsIgnoreCase("confirm")) { msg(s, "&cThis wipes ALL ranks and kills. Run &e/kb reset confirm"); return; }
                rm.resetAll();
                msg(s, "&aLadder reset.");
            }
            case "bot" -> {
                if (a.length < 2) { msg(s, "&cUsage: /kb bot add|remove|list [name]"); return; }
                switch (a[1].toLowerCase(Locale.ROOT)) {
                    case "list" -> msg(s, "&7Registered bots: &f" + (rm.bots().isEmpty() ? "none" : String.join(", ", rm.bots())));
                    case "add" -> {
                        if (a.length < 3) { msg(s, "&cUsage: /kb bot add <name>"); return; }
                        msg(s, rm.addBot(a[2]) ? "&aBot &e" + a[2] + " &aregistered." : "&cAlready registered.");
                    }
                    case "remove" -> {
                        if (a.length < 3) { msg(s, "&cUsage: /kb bot remove <name>"); return; }
                        msg(s, rm.removeBot(a[2]) ? "&aBot removed." : "&cNot registered.");
                    }
                    default -> msg(s, "&cUsage: /kb bot add|remove|list [name]");
                }
            }
            case "title" -> {
                if (a.length < 2) { msg(s, "&cUsage: /kb title <text with & colors>"); return; }
                plugin.getConfig().set("title", String.join(" ", Arrays.copyOfRange(a, 1, a.length)));
                plugin.saveConfig();
                plugin.refreshAll();
                msg(s, "&aTitle updated.");
            }
            case "reload" -> {
                plugin.reloadConfig();
                plugin.refreshAll();
                msg(s, "&aConfig reloaded.");
            }
            case "board" -> board(s, a);
            default -> { }
        }
    }

    private void board(CommandSender s, String[] a) {
        BoardManager bm = plugin.boards();
        if (a.length < 2) { boardHelp(s); return; }
        String op = a[1].toLowerCase(Locale.ROOT);
        switch (op) {
            case "list" -> msg(s, "&7Billboards: &f" + (bm.ids().isEmpty() ? "none" : String.join(", ", bm.ids())));
            case "refresh" -> { plugin.refreshAll(); msg(s, "&aRefreshed."); }
            case "create" -> {
                if (!(s instanceof Player p)) { msg(s, "&cOnly players can do this."); return; }
                if (a.length < 3) { msg(s, "&cUsage: /kb board create <id> [width] [height]"); return; }
                int w = 15, h = 10;
                try {
                    if (a.length >= 4) w = Integer.parseInt(a[3]);
                    if (a.length >= 5) h = Integer.parseInt(a[4]);
                } catch (NumberFormatException ex) { msg(s, "&cWidth and height must be numbers."); return; }
                w = Math.max(9, Math.min(w, 41));
                if (w % 2 == 0) w++;
                h = Math.max(8, Math.min(h, 24));
                if (!bm.create(a[2], p.getLocation(), w, h)) { msg(s, "&cA billboard with that id already exists."); return; }
                msg(s, "&aBillboard &e" + a[2].toLowerCase() + " &abuilt (" + w + "x" + h + ") in front of you. Stand on flat, open ground next time; &e/kb board remove &arestores the old blocks.");
            }
            case "move" -> {
                if (!(s instanceof Player p)) { msg(s, "&cOnly players can do this."); return; }
                if (a.length < 3) { msg(s, "&cUsage: /kb board move <id>"); return; }
                msg(s, bm.move(a[2], p.getLocation()) ? "&aBillboard rebuilt in front of you." : "&cNo billboard with that id.");
            }
            case "remove" -> {
                if (a.length < 3) { msg(s, "&cUsage: /kb board remove <id>"); return; }
                msg(s, bm.remove(a[2]) ? "&aBillboard removed and old blocks restored." : "&cNo billboard with that id.");
            }
            case "rebuild" -> {
                if (a.length < 3) { msg(s, "&cUsage: /kb board rebuild <id>"); return; }
                msg(s, bm.rebuild(a[2]) ? "&aBlocks re-placed." : "&cNo billboard with that id.");
            }
            case "scale", "height" -> {
                if (a.length < 4) { msg(s, "&cUsage: /kb board " + op + " <id> <number>"); return; }
                double v;
                try { v = Double.parseDouble(a[3]); } catch (NumberFormatException ex) { msg(s, "&cThat's not a number."); return; }
                boolean ok = op.equals("scale") ? bm.setScale(a[2], (float) v) : bm.raiseText(a[2], v);
                msg(s, ok ? "&aDone." : "&cNo billboard with that id.");
            }
            case "bg" -> {
                if (a.length < 4) { msg(s, "&cUsage: /kb board bg <id> <on|off>"); return; }
                msg(s, bm.setBackground(a[2], a[3].equalsIgnoreCase("on")) ? "&aDone." : "&cNo billboard with that id.");
            }
            case "flip" -> {
                if (a.length < 3) { msg(s, "&cUsage: /kb board flip <id>"); return; }
                msg(s, bm.flip(a[2]) ? "&aText turned around." : "&cNo billboard with that id.");
            }
            default -> boardHelp(s);
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String alias, String[] a) {
        List<String> out = new ArrayList<>();
        if (a.length == 1) {
            out.addAll(TOP);
        } else if (a.length == 2 && a[0].equalsIgnoreCase("board")) {
            out.addAll(BOARD);
        } else if (a.length == 2 && a[0].equalsIgnoreCase("bot")) {
            out.addAll(List.of("add", "remove", "list"));
        } else if (a.length == 3 && a[0].equalsIgnoreCase("board")) {
            out.addAll(plugin.boards().ids());
        } else if (a.length == 4 && a[0].equalsIgnoreCase("board") && a[1].equalsIgnoreCase("bg")) {
            out.addAll(List.of("on", "off"));
        } else if (a.length == 2 && (a[0].equalsIgnoreCase("set") || a[0].equalsIgnoreCase("remove") || a[0].equalsIgnoreCase("rank"))) {
            plugin.getServer().getOnlinePlayers().forEach(p -> out.add(p.getName()));
        }
        String last = a[a.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(x -> !x.toLowerCase(Locale.ROOT).startsWith(last));
        return out;
    }
}
