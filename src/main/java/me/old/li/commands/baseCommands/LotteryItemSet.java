package me.old.li.commands.baseCommands;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import me.old.li.Config;
import me.old.li.InputType;
import me.old.li.LotteryItem;
import me.old.li.Main;
import me.old.li.Utilss.LIApi;
import me.old.li.Utilss.Utils;
import me.old.li.commands.BaseCommand;
import me.old.li.files.Saves;
import me.old.li.optionObjects.Gift;
import me.old.li.optionObjects.Money;
import me.old.li.optionObjects.OptionObject;
import net.md_5.bungee.api.ChatColor;

/**
 * 指令版設定（基岩版友善）：不用 GUI/表單，全部用 /li set 子指令設定抽獎物。
 * 編輯對象是草稿（ServerLotteryItems）；已存檔的抽獎物會先 clone 成草稿，
 * 用 /li set save <ID> 驗證完成後才寫回 saves.yml，與 GUI 關閉存檔行為一致。
 */
public class LotteryItemSet implements BaseCommand {

	private final Main instance;

	public LotteryItemSet(Main instance) {
		this.instance = instance;
	}

	@Override
	public void execute(CommandSender sender, String[] args) {
		if (args.length < 2) {
			showHelp(sender);
			return;
		}
		String sub = args[1].toLowerCase();
		switch (sub) {
		case "list":
			list(sender);
			return;
		case "create":
			create(sender, args);
			return;
		case "info":
			info(sender, args);
			return;
		case "save":
			save(sender, args);
			return;
		case "name":
		case "lore":
		case "typeitem":
		case "cooldown":
		case "period":
		case "sound":
		case "giftlore":
		case "single":
		case "selectable":
		case "key":
		case "conso":
		case "consoprize":
		case "gift":
			edit(sender, args, sub);
			return;
		default:
			showHelp(sender);
		}
	}

	// ---------- 取得/建立草稿 ----------

	/** 草稿優先；只有存檔版時 clone 成草稿（未 save 前不影響已存檔設定）。找不到回傳 null。 */
	private LotteryItem draft(String id, boolean createDraft) {
		LotteryItem li = instance.getServerLotteryItems().getLotteryItem(id);
		if (li != null)
			return li;
		Object saved = Saves.getConfig().get(id);
		if (!(saved instanceof LotteryItem))
			return null;
		LotteryItem clone = ((LotteryItem) saved).clone();
		if (createDraft)
			instance.getServerLotteryItems().getLotteryItems().add(clone);
		return clone;
	}

	private LotteryItem requireDraft(CommandSender sender, String id) {
		LotteryItem li = draft(id, true);
		if (li == null)
			Utils.sendPluginMessage(sender, Config.MESSAGE_LOTTERYITEM_NOT_EXISTS);
		return li;
	}

	private void create(CommandSender sender, String[] args) {
		if (args.length < 3) {
			Utils.sendPluginMessage(sender, "&cUsage: /li set create <ID>");
			return;
		}
		if (LIApi.isExists(args[2])) {
			Utils.sendPluginMessage(sender, Config.MESSAGE_LOTTERYITEM_EXISTS);
			return;
		}
		instance.getServerLotteryItems().getLotteryItems().add(new LotteryItem(args[2]));
		Utils.sendPluginMessage(sender,
				"&a已建立草稿 &f" + args[2] + "&a，用 /li set name/lore/gift 等設定，最後 /li set save " + args[2]);
	}

	private void list(CommandSender sender) {
		List<String> ids = new ArrayList<>();
		for (String id : Saves.getConfig().getKeys(false))
			ids.add(id + " &7(已存檔)");
		for (LotteryItem li : instance.getServerLotteryItems().getLotteryItems())
			ids.add(li.getItemId() + " &e(草稿" + (li.isFinished() ? "，可 save" : "，未完成") + ")");
		if (ids.isEmpty()) {
			Utils.sendPluginMessage(sender, "&7目前沒有抽獎物，用 /li set create <ID> 建立");
			return;
		}
		Utils.sendPluginMessage(sender, "&6抽獎物清單：");
		for (String s : ids)
			sender.sendMessage(ChatColor.translateAlternateColorCodes('&', " &7- &f" + s));
	}

	private void info(CommandSender sender, String[] args) {
		if (args.length < 3) {
			Utils.sendPluginMessage(sender, "&cUsage: /li set info <ID>");
			return;
		}
		LotteryItem li = draft(args[2], false);
		if (li == null) {
			Utils.sendPluginMessage(sender, Config.MESSAGE_LOTTERYITEM_NOT_EXISTS);
			return;
		}
		boolean isDraft = instance.getServerLotteryItems().getLotteryItem(args[2]) != null;
		Utils.sendPluginMessage(sender, "&6" + li.getItemId() + (isDraft ? " &e(草稿)" : " &7(已存檔)"));
		sender.sendMessage(" §7名稱: §f" + (li.getCustomName() == null ? "(未設定)" : li.getCustomName()));
		sender.sendMessage(" §7外觀: §f" + li.getTypeItem().getType().name());
		sender.sendMessage(" §7Lore: §f" + (li.getCustomLore() == null ? "(未設定)" : li.getCustomLore().size() + " 行"));
		if (li.getCustomLore() != null)
			for (int i = 0; i < li.getCustomLore().size(); i++)
				sender.sendMessage("   §8" + (i + 1) + ". §r" + li.getCustomLore().get(i));
		sender.sendMessage(" §7冷卻: §f" + li.getCoolDown() + " 秒");
		sender.sendMessage(" §7期限: §f" + (li.hasPeriodOfUse() ? li.getPeriodOfUse() : "(無)"));
		sender.sendMessage(" §7音效: §f" + (li.hasSoundSet() ? li.getSoundSet() : "(無)"));
		sender.sendMessage(" §7顯示獎品Lore: §f" + li.isAddGiftsLore() + " §7單抽: §f" + li.isSingleExtract()
				+ " §7可選獎品: §f" + li.isSelectable());
		sender.sendMessage(" §7鑰匙: §f" + describe(li.getKey()));
		sender.sendMessage(" §7安慰獎: §f" + describe(li.getConsoPrize()));
		sender.sendMessage(" §7獎品: §f" + li.getGifts().size() + " 個（/li set gift " + li.getItemId() + " list 查看）");
		sender.sendMessage(" §7狀態: " + (li.isFinished() ? "§a完成，可 save" : "§c未完成"));
	}

	private String describe(OptionObject o) {
		if (o == null || o.getRecive() == null)
			return "(無)";
		String d = o.getDisplay();
		return d == null ? "(無)" : ChatColor.translateAlternateColorCodes('&', d);
	}

	private void save(CommandSender sender, String[] args) {
		if (args.length < 3) {
			Utils.sendPluginMessage(sender, "&cUsage: /li set save <ID>");
			return;
		}
		LotteryItem li = instance.getServerLotteryItems().getLotteryItem(args[2]);
		if (li == null) {
			Utils.sendPluginMessage(sender, "&c沒有這個草稿（已存檔的要用 set 指令改過才會有草稿）");
			return;
		}
		if (!li.isFinished()) {
			Utils.sendPluginMessage(sender,
					Config.MESSAGE_NOT_FINISHED_YET.replace("\\n", "\n")
							.replace("{reasons}", Utils.getReasons(li)).replace("{id}", li.getItemId()));
			return;
		}
		for (Gift g : li.getGifts()) {
			if (g == null || !g.isAmountConfigValid()) {
				Utils.sendPluginMessage(sender, "&c有獎品數量/機率不合法，未存檔。用 /li set gift " + li.getItemId() + " list 檢查");
				return;
			}
		}
		Saves.reloadConfig();
		Saves.getConfig().set(li.getItemId(), li.clone());
		Saves.saveConfig();
		instance.getServerLotteryItems().getLotteryItems().remove(li);
		Utils.replacePlayerLotteryItem(li);
		Utils.sendPluginMessage(sender, Config.MESSAGE_EDIT_FINISHED.replace("{id}", li.getItemId()));
	}

	// ---------- 編輯 ----------

	private void edit(CommandSender sender, String[] args, String sub) {
		if (args.length < 3) {
			showHelp(sender);
			return;
		}
		LotteryItem li = requireDraft(sender, args[2]);
		if (li == null)
			return;
		String id = li.getItemId();
		switch (sub) {
		case "name": {
			if (args.length < 4) {
				usage(sender, "/li set name <ID> <名稱|clear>");
				return;
			}
			String text = join(args, 3);
			li.setName(text.equalsIgnoreCase("clear") ? null
					: ChatColor.translateAlternateColorCodes('&', text));
			ok(sender, id, "名稱已設定");
			return;
		}
		case "lore":
			lore(sender, args, li);
			return;
		case "typeitem": {
			ItemStack hand = handItem(sender);
			if (hand == null)
				return;
			li.setTypeItem(hand);
			ok(sender, id, "外觀已設為手上物品 " + hand.getType().name());
			return;
		}
		case "cooldown": {
			Integer v = parseInt(sender, args, 3, "/li set cooldown <ID> <秒>");
			if (v == null)
				return;
			if (v < 0 || v > Utils.MAX_COOLDOWN_SECONDS) {
				Utils.sendPluginMessage(sender, "&c冷卻需在 0~" + Utils.MAX_COOLDOWN_SECONDS + " 秒");
				return;
			}
			li.setCoolDown(v);
			ok(sender, id, "冷卻已設為 " + v + " 秒");
			return;
		}
		case "period": {
			if (args.length < 4) {
				usage(sender, "/li set period <ID> <yyyy-MM-dd HH:mm:ss|clear>");
				return;
			}
			String text = join(args, 3);
			if (text.equalsIgnoreCase("clear")) {
				li.setPeriodOfUse(null);
				ok(sender, id, "期限已清除");
				return;
			}
			if (!text.matches(InputType.DATE.getReg()) || !isValidDate(text)) {
				Utils.sendPluginMessage(sender, "&c日期格式需為 yyyy-MM-dd HH:mm:ss");
				return;
			}
			li.setPeriodOfUse(text);
			ok(sender, id, "期限已設為 " + text);
			return;
		}
		case "sound": {
			if (args.length < 4) {
				usage(sender, "/li set sound <ID> <音效,音量,音調|clear>");
				return;
			}
			if (args[3].equalsIgnoreCase("clear")) {
				li.setSoundSet(null);
				ok(sender, id, "音效已清除");
				return;
			}
			if (!Utils.isValidSoundSet(args[3])) {
				Utils.sendPluginMessage(sender, "&c音效格式需為 NAME,音量,音調（例 ENTITY_PLAYER_LEVELUP,1,1）");
				return;
			}
			li.setSoundSet(args[3]);
			ok(sender, id, "音效已設定");
			return;
		}
		case "giftlore":
		case "single":
		case "selectable": {
			Boolean b = parseBool(sender, args, 3, "/li set " + sub + " <ID> <true|false>");
			if (b == null)
				return;
			if (sub.equals("giftlore"))
				li.setAddGiftsLore(b);
			else if (sub.equals("single"))
				li.setSingleExtract(b);
			else
				li.setSelectable(b);
			ok(sender, id, sub + " 已設為 " + b);
			return;
		}
		case "key":
			option(sender, args, li, li.getKey(), "鑰匙");
			return;
		case "conso":
		case "consoprize":
			option(sender, args, li, li.getConsoPrize(), "安慰獎");
			return;
		case "gift":
			gift(sender, args, li);
			return;
		}
	}

	private void lore(CommandSender sender, String[] args, LotteryItem li) {
		String id = li.getItemId();
		if (args.length < 4) {
			usage(sender, "/li set lore <ID> <add|set|remove|clear> ...");
			return;
		}
		List<String> lore = li.getCustomLore() == null ? new ArrayList<>() : new ArrayList<>(li.getCustomLore());
		switch (args[3].toLowerCase()) {
		case "add": {
			if (args.length < 5) {
				usage(sender, "/li set lore <ID> add <文字>");
				return;
			}
			lore.add(ChatColor.translateAlternateColorCodes('&', join(args, 4)));
			li.setLore(lore);
			ok(sender, id, "Lore 已新增第 " + lore.size() + " 行");
			return;
		}
		case "set": {
			Integer line = parseInt(sender, args, 4, "/li set lore <ID> set <行號> <文字>");
			if (line == null || args.length < 6)
				return;
			if (line < 1 || line > lore.size()) {
				Utils.sendPluginMessage(sender, "&c行號需在 1~" + lore.size());
				return;
			}
			lore.set(line - 1, ChatColor.translateAlternateColorCodes('&', join(args, 5)));
			li.setLore(lore);
			ok(sender, id, "Lore 第 " + line + " 行已修改");
			return;
		}
		case "remove": {
			Integer line = parseInt(sender, args, 4, "/li set lore <ID> remove <行號>");
			if (line == null)
				return;
			if (line < 1 || line > lore.size()) {
				Utils.sendPluginMessage(sender, "&c行號需在 1~" + lore.size());
				return;
			}
			lore.remove(line - 1);
			li.setLore(lore.isEmpty() ? null : lore);
			ok(sender, id, "Lore 第 " + line + " 行已刪除");
			return;
		}
		case "clear":
			li.setLore(null);
			ok(sender, id, "Lore 已清除");
			return;
		default:
			usage(sender, "/li set lore <ID> <add|set|remove|clear> ...");
		}
	}

	/** 鑰匙/安慰獎：hand（手上物品，數量取手上數量）| money <金額> | clear */
	private void option(CommandSender sender, String[] args, LotteryItem li, OptionObject target, String label) {
		String id = li.getItemId();
		if (args.length < 4) {
			usage(sender, "/li set " + args[1].toLowerCase() + " <ID> <hand|money 金額|clear>");
			return;
		}
		switch (args[3].toLowerCase()) {
		case "hand": {
			ItemStack hand = handItem(sender);
			if (hand == null)
				return;
			target.setReciveItem(hand);
			ok(sender, id, label + "已設為手上物品");
			return;
		}
		case "money": {
			Double v = parseDouble(sender, args, 4, "/li set " + args[1].toLowerCase() + " <ID> money <金額>");
			if (v == null)
				return;
			if (!Utils.isValidMoneyAmount(v)) {
				Utils.sendPluginMessage(sender, "&c金額不合法");
				return;
			}
			target.setReciveMoney(new Money(v));
			ok(sender, id, label + "已設為金錢 " + v);
			return;
		}
		case "clear":
			target.resetObjects();
			ok(sender, id, label + "已清除");
			return;
		default:
			usage(sender, "/li set " + args[1].toLowerCase() + " <ID> <hand|money 金額|clear>");
		}
	}

	private void gift(CommandSender sender, String[] args, LotteryItem li) {
		String id = li.getItemId();
		if (args.length < 4) {
			usage(sender, "/li set gift <ID> <list|add|remove|amount|chance|broadcast|sound> ...");
			return;
		}
		switch (args[3].toLowerCase()) {
		case "list": {
			if (li.getGifts().isEmpty()) {
				Utils.sendPluginMessage(sender, "&7" + id + " 還沒有獎品");
				return;
			}
			Utils.sendPluginMessage(sender, "&6" + id + " 獎品清單：");
			for (int i = 0; i < li.getGifts().size(); i++) {
				Gift g = li.getGifts().get(i);
				sender.sendMessage(ChatColor.translateAlternateColorCodes('&',
						" &7" + (i + 1) + ". &f" + safeDisplay(g) + " &7機率 " + g.getChance() + "%"
								+ (g.getBroadcast() ? " &6[廣播]" : "")
								+ (g.hasSoundSet() ? " &7音效 " + g.getSound() : "")));
			}
			return;
		}
		case "add": {
			// /li set gift <ID> add <hand|money> <數量/金額(可範圍)> <機率> [broadcast]
			if (args.length < 7) {
				usage(sender, "/li set gift <ID> add <hand|money> <數量> <機率> [broadcast]");
				return;
			}
			Gift g = new Gift();
			if (args[4].equalsIgnoreCase("hand")) {
				ItemStack hand = handItem(sender);
				if (hand == null)
					return;
				g.setReciveItem(hand);
			} else if (args[4].equalsIgnoreCase("money")) {
				g.setReciveMoney(new Money(1));
			} else {
				usage(sender, "/li set gift <ID> add <hand|money> <數量> <機率> [broadcast]");
				return;
			}
			if (!applyAmountChance(sender, g, args[5], args[6]))
				return;
			if (args.length > 7 && args[7].equalsIgnoreCase("broadcast"))
				g.setBroadcast(true);
			li.getGifts().add(g);
			li.sortGifts();
			ok(sender, id, "獎品已新增（共 " + li.getGifts().size() + " 個）");
			return;
		}
		case "remove": {
			Gift g = giftAt(sender, li, args, 4);
			if (g == null)
				return;
			li.getGifts().remove(g);
			ok(sender, id, "獎品已刪除（剩 " + li.getGifts().size() + " 個）");
			return;
		}
		case "amount": {
			Gift g = giftAt(sender, li, args, 4);
			if (g == null || args.length < 6)
				return;
			String old = g.getAmount();
			g.setAmount(args[5]);
			if (!g.isAmountConfigValid()) {
				g.setAmount(old);
				Utils.sendPluginMessage(sender, "&c數量不合法（物品整數、金錢正數，可用範圍如 1-3）");
				return;
			}
			ok(sender, id, "獎品數量已設為 " + g.getAmount());
			return;
		}
		case "chance": {
			Gift g = giftAt(sender, li, args, 4);
			Double v = parseDouble(sender, args, 5, "/li set gift <ID> chance <編號> <機率>");
			if (g == null || v == null)
				return;
			if (!Double.isFinite(v) || v < 0 || v > 100) {
				Utils.sendPluginMessage(sender, "&c機率需在 0~100");
				return;
			}
			g.setChance(v);
			li.sortGifts();
			ok(sender, id, "獎品機率已設為 " + v + "%");
			return;
		}
		case "broadcast": {
			Gift g = giftAt(sender, li, args, 4);
			Boolean b = parseBool(sender, args, 5, "/li set gift <ID> broadcast <編號> <true|false>");
			if (g == null || b == null)
				return;
			g.setBroadcast(b);
			ok(sender, id, "獎品廣播已設為 " + b);
			return;
		}
		case "sound": {
			Gift g = giftAt(sender, li, args, 4);
			if (g == null || args.length < 6)
				return;
			if (args[5].equalsIgnoreCase("clear")) {
				g.setSound(null);
				ok(sender, id, "獎品音效已清除");
				return;
			}
			if (!Utils.isValidSoundSet(args[5])) {
				Utils.sendPluginMessage(sender, "&c音效格式需為 NAME,音量,音調");
				return;
			}
			g.setSound(args[5]);
			ok(sender, id, "獎品音效已設定");
			return;
		}
		default:
			usage(sender, "/li set gift <ID> <list|add|remove|amount|chance|broadcast|sound> ...");
		}
	}

	private boolean applyAmountChance(CommandSender sender, Gift g, String amount, String chanceStr) {
		double chance;
		try {
			chance = Double.parseDouble(chanceStr);
		} catch (NumberFormatException e) {
			Utils.sendPluginMessage(sender, "&c機率需為數字");
			return false;
		}
		if (!Double.isFinite(chance) || chance <= 0 || chance > 100) {
			Utils.sendPluginMessage(sender, "&c機率需在 0~100（不含 0）");
			return false;
		}
		g.setAmount(amount);
		g.setChance(chance);
		if (!g.isAmountConfigValid()) {
			Utils.sendPluginMessage(sender, "&c數量不合法（物品整數、金錢正數，可用範圍如 1-3）");
			return false;
		}
		return true;
	}

	private Gift giftAt(CommandSender sender, LotteryItem li, String[] args, int indexArg) {
		Integer n = parseInt(sender, args, indexArg, "/li set gift <ID> <動作> <編號> ...");
		if (n == null)
			return null;
		if (n < 1 || n > li.getGifts().size()) {
			Utils.sendPluginMessage(sender, "&c編號需在 1~" + li.getGifts().size() + "（/li set gift " + li.getItemId() + " list）");
			return null;
		}
		return li.getGifts().get(n - 1);
	}

	private String safeDisplay(Gift g) {
		String d = g.getDisplay();
		return d == null ? "(未設定)" : d;
	}

	// ---------- 小工具 ----------

	private ItemStack handItem(CommandSender sender) {
		if (!(sender instanceof Player)) {
			Utils.sendPluginMessage(sender, "&c這個設定需要玩家手持物品執行");
			return null;
		}
		ItemStack hand = ((Player) sender).getInventory().getItemInMainHand();
		if (Utils.isNullableItem(hand)) {
			Utils.sendPluginMessage(sender, "&c手上沒有物品");
			return null;
		}
		return hand.clone();
	}

	private void ok(CommandSender sender, String id, String msg) {
		Utils.sendPluginMessage(sender, "&a" + msg + " &7（草稿，/li set save " + id + " 存檔）");
	}

	private void usage(CommandSender sender, String usage) {
		Utils.sendPluginMessage(sender, "&cUsage: " + usage);
	}

	private String join(String[] args, int from) {
		return String.join(" ", Arrays.copyOfRange(args, from, args.length));
	}

	private Integer parseInt(CommandSender sender, String[] args, int idx, String usage) {
		if (args.length <= idx) {
			usage(sender, usage);
			return null;
		}
		try {
			return Integer.valueOf(args[idx]);
		} catch (NumberFormatException e) {
			Utils.sendPluginMessage(sender, "&c需為整數: " + args[idx]);
			return null;
		}
	}

	private Double parseDouble(CommandSender sender, String[] args, int idx, String usage) {
		if (args.length <= idx) {
			usage(sender, usage);
			return null;
		}
		try {
			return Double.valueOf(args[idx]);
		} catch (NumberFormatException e) {
			Utils.sendPluginMessage(sender, "&c需為數字: " + args[idx]);
			return null;
		}
	}

	private Boolean parseBool(CommandSender sender, String[] args, int idx, String usage) {
		if (args.length <= idx) {
			usage(sender, usage);
			return null;
		}
		if (args[idx].equalsIgnoreCase("true") || args[idx].equalsIgnoreCase("on"))
			return true;
		if (args[idx].equalsIgnoreCase("false") || args[idx].equalsIgnoreCase("off"))
			return false;
		Utils.sendPluginMessage(sender, "&c需為 true 或 false");
		return null;
	}

	private boolean isValidDate(String text) {
		SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
		sdf.setLenient(false);
		try {
			sdf.parse(text);
			return true;
		} catch (ParseException e) {
			return false;
		}
	}

	@Override
	public List<String> getCompleteList(String[] args) {
		// args = set 之後的參數
		if (args.length == 1)
			return filter(args[0], Arrays.asList("list", "create", "info", "save", "name", "lore", "typeitem",
					"cooldown", "period", "sound", "giftlore", "single", "selectable", "key", "conso", "gift"));
		if (args.length == 2 && !args[0].equalsIgnoreCase("list") && !args[0].equalsIgnoreCase("create")) {
			List<String> ids = new ArrayList<>(Saves.getConfig().getKeys(false));
			for (LotteryItem li : instance.getServerLotteryItems().getLotteryItems())
				if (!ids.contains(li.getItemId()))
					ids.add(li.getItemId());
			return filter(args[1], ids);
		}
		if (args.length == 3 && args[0].equalsIgnoreCase("gift"))
			return filter(args[2], Arrays.asList("list", "add", "remove", "amount", "chance", "broadcast", "sound"));
		if (args.length == 3 && args[0].equalsIgnoreCase("lore"))
			return filter(args[2], Arrays.asList("add", "set", "remove", "clear"));
		if (args.length == 3 && (args[0].equalsIgnoreCase("key") || args[0].equalsIgnoreCase("conso")))
			return filter(args[2], Arrays.asList("hand", "money", "clear"));
		return null;
	}

	private List<String> filter(String prefix, List<String> options) {
		List<String> out = new ArrayList<>();
		for (String s : options)
			if (s.toLowerCase().startsWith(prefix.toLowerCase()))
				out.add(s);
		return out;
	}

	@Override
	public void showHelp(CommandSender sender) {
		String[] lines = {
				"&6/li set list &7- 清單",
				"&6/li set create <ID> &7- 建立草稿",
				"&6/li set info <ID> &7- 查看設定",
				"&6/li set name <ID> <名稱|clear>",
				"&6/li set lore <ID> add/set/remove/clear ...",
				"&6/li set typeitem <ID> &7- 外觀=手上物品",
				"&6/li set cooldown <ID> <秒> &7/ period <ID> <日期|clear> &7/ sound <ID> <音效,音量,音調|clear>",
				"&6/li set giftlore|single|selectable <ID> <true|false>",
				"&6/li set key|conso <ID> <hand|money 金額|clear>",
				"&6/li set gift <ID> add <hand|money> <數量> <機率> [broadcast]",
				"&6/li set gift <ID> list/remove/amount/chance/broadcast/sound ...",
				"&6/li set save <ID> &7- 存檔生效",
		};
		for (String line : lines)
			sender.sendMessage(ChatColor.translateAlternateColorCodes('&', line));
	}

	@Override
	public String description() {
		return " &3/li set ... &7-指令設定抽獎物（基岩版可用）";
	}
}
