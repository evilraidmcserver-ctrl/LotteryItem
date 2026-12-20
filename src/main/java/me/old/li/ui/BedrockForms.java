package me.old.li.ui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.geysermc.cumulus.form.CustomForm;
import org.geysermc.cumulus.form.ModalForm;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.floodgate.api.FloodgateApi;

import me.old.li.Config;
import me.old.li.InputType;
import me.old.li.LotteryItem;
import me.old.li.Main;
import me.old.li.Utilss.LIApi;
import me.old.li.Utilss.LICds;
import me.old.li.Utilss.LotteryItemBuilder;
import me.old.li.Utilss.SelectableLotteryExecuter;
import me.old.li.Utilss.Utils;
import me.old.li.files.Saves;
import me.old.li.optionObjects.Gift;
import me.old.li.optionObjects.Money;
import me.old.li.optionObjects.OptionObject;
import org.bukkit.ChatColor;

/**
 * 基岩版設定/管理表單（Floodgate + Cumulus）。
 * 只在 BedrockSupport 確認是基岩版玩家後才會被載入；
 * Java 版維持原本的箱子 GUI。物品類設定在基岩版改用「手上拿的物品」，
 * 因為表單沒辦法像箱子 GUI 那樣拖曳游標物品。
 */
public final class BedrockForms {

	private BedrockForms() {
	}

	// ---------- 共用 ----------

	private static void run(Player p, Runnable task) {
		Bukkit.getScheduler().runTask(Main.getInstance(), task);
	}

	private static void send(Player p, Object form) {
		if (form instanceof SimpleForm)
			FloodgateApi.getInstance().sendForm(p.getUniqueId(), (SimpleForm) form);
		else if (form instanceof CustomForm)
			FloodgateApi.getInstance().sendForm(p.getUniqueId(), (CustomForm) form);
		else if (form instanceof ModalForm)
			FloodgateApi.getInstance().sendForm(p.getUniqueId(), (ModalForm) form);
	}

	private static String strip(String s) {
		return s == null ? "" : ChatColor.stripColor(s);
	}

	private static String color(String s) {
		return s == null ? null : ChatColor.translateAlternateColorCodes('&', s);
	}

	private static String input(String s) {
		return s == null ? "" : s.trim();
	}

	private static boolean valid(String value, InputType type) {
		return value != null && value.matches(type.getReg());
	}

	private static void wrong(Player p) {
		Utils.sendPluginMessage(p, Config.MESSAGE_INPUT_WRONG);
	}

	private static List<LotteryItem> allItems() {
		List<LotteryItem> list = new ArrayList<>();
		for (String key : Saves.getConfig().getKeys(false)) {
			LotteryItem li = (LotteryItem) Saves.getConfig().get(key);
			if (li != null)
				list.add(li.clone());
		}
		list.addAll(Main.getInstance().getServerLotteryItems().getLotteryItems());
		Collections.sort(list, new Comparator<LotteryItem>() {
			@Override
			public int compare(LotteryItem a, LotteryItem b) {
				return a.getItemId().compareTo(b.getItemId());
			}
		});
		return list;
	}

	/** 與 EditLIPage.onClose 相同的存檔邏輯。 */
	private static void save(Player p, LotteryItem li) {
		if (!li.isFinished()) {
			Utils.sendPluginMessage(p, Config.MESSAGE_NOT_FINISHED_YET.replace("\\n", "\n")
					.replace("{reasons}", Utils.getReasons(li)).replace("{id}", li.getItemId()));
			return;
		}
		Saves.reloadConfig();
		String id = li.getItemId();
		if (LIApi.isConfigExists(id)) {
			LotteryItem saved = (LotteryItem) Saves.getConfig().get(id);
			if (saved != null && saved.equals(li))
				return;
			Utils.sendPluginMessage(p, Config.MESSAGE_EDIT_FINISHED.replace("{id}", id));
			Saves.getConfig().set(id, li.clone());
			Saves.saveConfig();
			Utils.replacePlayerLotteryItem(li);
		} else {
			Utils.sendPluginMessage(p, Config.MESSAGE_EDIT_FINISHED.replace("{id}", id));
			Saves.getConfig().set(id, li.clone());
			Saves.saveConfig();
			Main.getInstance().getServerLotteryItems().getLotteryItems().remove(li);
		}
	}

	// ---------- 管理列表 ----------

	public static void showManager(Player p) {
		final List<LotteryItem> list = allItems();
		SimpleForm.Builder f = SimpleForm.builder().title(strip(Config.GUI_MANAGER_TITLE))
				.content(list.isEmpty() ? "§7目前還沒有抽獎物，按下方新增。" : "§7選擇要管理的抽獎物");
		for (LotteryItem li : list) {
			String name = li.getLotteryItemName();
			f.button("§f" + li.getItemId() + (name == null ? "" : " §7- " + strip(name))
					+ (li.isFinished() ? "" : "\n§c未完成"));
		}
		f.button("§a＋ 新增抽獎物");
		f.validResultHandler(r -> run(p, () -> {
			int i = r.clickedButtonId();
			if (i >= 0 && i < list.size())
				showActions(p, list.get(i));
			else if (i == list.size())
				showCreate(p);
		}));
		send(p, f.build());
	}

	private static void showCreate(Player p) {
		CustomForm f = CustomForm.builder().title("新增抽獎物")
				.input("§7抽獎物 ID（英文/數字，不要空格）", "例如 vip_box", "")
				.validResultHandler(r -> run(p, () -> {
					String id = input(r.asInput(0));
					if (id.isEmpty() || id.contains(" ")) {
						wrong(p);
						showCreate(p);
						return;
					}
					if (LIApi.isExists(id)) {
						Utils.sendPluginMessage(p, Config.MESSAGE_LOTTERYITEM_EXISTS);
						showManager(p);
						return;
					}
					LotteryItem li = new LotteryItem(id);
					Main.getInstance().getServerLotteryItems().getLotteryItems().add(li);
					showEdit(p, li);
				})).build();
		send(p, f);
	}

	private static void showActions(Player p, LotteryItem li) {
		SimpleForm f = SimpleForm.builder().title(li.getItemId())
				.content(summary(li))
				.button("§a取得物品").button("§e編輯設定").button("§c刪除").button("§7返回列表")
				.validResultHandler(r -> run(p, () -> {
					switch (r.clickedButtonId()) {
					case 0:
						if (li.isFinished())
							p.getInventory().addItem(new LotteryItemBuilder(li).buildLotteryItem());
						else
							Utils.sendPluginMessage(p, Config.MESSAGE_NOT_FINISHED_YET.replace("\\n", "\n")
									.replace("{reasons}", Utils.getReasons(li)).replace("{id}", li.getItemId()));
						showActions(p, li);
						break;
					case 1:
						showEdit(p, li);
						break;
					case 2:
						confirm(p, "刪除抽獎物", "§7確定刪除 §f" + li.getItemId() + "§7？",
								() -> {
									Utils.sendPluginMessage(p,
											Config.MESSAGE_LOTTERYITEM_REMOVED.replace("{id}", li.getItemId()));
									if (Saves.getConfig().contains(li.getItemId())) {
										Saves.getConfig().set(li.getItemId(), null);
										Saves.saveConfig();
									}
									Main.getInstance().getServerLotteryItems().getLotteryItems().remove(li);
									showManager(p);
								}, () -> showActions(p, li));
						break;
					default:
						showManager(p);
					}
				})).build();
		send(p, f);
	}

	private static void confirm(Player p, String title, String content, Runnable yes, Runnable no) {
		ModalForm f = ModalForm.builder().title(title).content(content)
				.button1("§4確認").button2("§7取消")
				.validResultHandler(r -> run(p, () -> {
					if (r.clickedFirst())
						yes.run();
					else
						no.run();
				})).build();
		send(p, f);
	}

	private static String summary(LotteryItem li) {
		StringBuilder sb = new StringBuilder();
		sb.append("§7ID：§f").append(li.getItemId()).append("\n");
		sb.append("§7名稱：§f").append(li.getLotteryItemName() == null ? "§c未設定" : strip(li.getLotteryItemName()))
				.append("\n");
		sb.append("§7外觀物品：§f").append(li.getTypeItem().getType().name()).append("\n");
		sb.append("§7獎品數量：§f").append(li.getGifts().size()).append("\n");
		sb.append("§7冷卻：§f").append(li.getCoolDown()).append(" 秒\n");
		sb.append("§7狀態：").append(li.isFinished() ? "§a已完成" : "§c未完成");
		return sb.toString();
	}

	// ---------- 編輯抽獎物 ----------

	public static void showEdit(Player p, LotteryItem li) {
		SimpleForm f = SimpleForm.builder().title(strip(Config.GUI_EDIT_TITLE) + " - " + li.getItemId())
				.content(summary(li))
				.button("§f基本設定").button("§f外觀物品（手上物品）").button("§f安慰獎")
				.button("§f鑰匙").button("§f獎品列表（" + li.getGifts().size() + "）")
				.button("§a儲存").button("§7儲存並返回列表")
				.validResultHandler(r -> run(p, () -> {
					switch (r.clickedButtonId()) {
					case 0:
						showBasic(p, li);
						break;
					case 1:
						showTypeItem(p, li);
						break;
					case 2:
						showOption(p, li, li.getConsoPrize(), "安慰獎");
						break;
					case 3:
						showOption(p, li, li.getKey(), "鑰匙");
						break;
					case 4:
						showGifts(p, li);
						break;
					case 5:
						save(p, li);
						showEdit(p, li);
						break;
					default:
						save(p, li);
						showManager(p);
					}
				})).build();
		send(p, f);
	}

	private static void showBasic(Player p, LotteryItem li) {
		String lore = "";
		if (li.getCustomLore() != null) {
			StringBuilder sb = new StringBuilder();
			for (String line : li.getCustomLore()) {
				if (sb.length() > 0)
					sb.append("\\n");
				sb.append(line.replace('§', '&'));
			}
			lore = sb.toString();
		}
		CustomForm f = CustomForm.builder().title("基本設定 - " + li.getItemId())
				.input("§7名稱（可加 & 色碼，留空清除）", "名稱",
						li.getCustomName() == null ? "" : li.getCustomName().replace('§', '&'))
				.input("§7Lore（用 \\n 換行，可加 & 色碼，留空清除）", "第一行\\n第二行", lore)
				.input("§7冷卻秒數（0 = 無冷卻）", "0", String.valueOf(li.getCoolDown()))
				.input("§7使用期限 yyyy-MM-dd HH:mm:ss（留空無期限）", "2027-12-31 23:59:59",
						li.getPeriodOfUse() == null ? "" : li.getPeriodOfUse())
				.input("§7音效 音效名,音量,音調（留空無音效）", "ENTITY_PLAYER_LEVELUP,1,1",
						li.getSoundSet() == null ? "" : li.getSoundSet())
				.toggle("§7顯示獎品 Lore", li.isAddGiftsLore())
				.toggle("§7單抽模式", li.isSingleExtract())
				.toggle("§7可選獎品模式", li.isSelectable())
				.validResultHandler(r -> run(p, () -> {
					String name = input(r.asInput(0));
					String loreIn = input(r.asInput(1));
					String cd = input(r.asInput(2));
					String period = input(r.asInput(3));
					String sound = input(r.asInput(4));
					if (!cd.isEmpty() && !valid(cd, InputType.INTEGER_INCLUDE_ZERO)) {
						wrong(p);
						showBasic(p, li);
						return;
					}
					if (!period.isEmpty() && !valid(period, InputType.DATE)) {
						wrong(p);
						showBasic(p, li);
						return;
					}
					if (!sound.isEmpty() && !validSound(p, sound)) {
						showBasic(p, li);
						return;
					}
					li.setName(name.isEmpty() ? null : color(name));
					if (loreIn.isEmpty()) {
						li.setLore(null);
					} else {
						List<String> lines = new ArrayList<>();
						for (String line : loreIn.replace("\\n", "\n").split("\n"))
							lines.add(color(line));
						li.setLore(lines);
					}
					li.setCoolDown(cd.isEmpty() ? 0 : Integer.parseInt(cd));
					li.setPeriodOfUse(period.isEmpty() ? null : period);
					li.setSoundSet(sound.isEmpty() ? null : sound);
					li.setAddGiftsLore(r.asToggle(5));
					boolean selectable = r.asToggle(7);
					li.setSelectable(selectable);
					li.setSingleExtract(selectable ? false : r.asToggle(6));
					showEdit(p, li);
				})).build();
		send(p, f);
	}

	private static boolean validSound(Player p, String sound) {
		if (!valid(sound, InputType.SOUND)) {
			wrong(p);
			return false;
		}
		try {
			Sound.valueOf(sound.split(",")[0]);
			return true;
		} catch (IllegalArgumentException e) {
			Utils.sendPluginMessage(p, Config.MESSAGE_NO_SOUND_NAME);
			return false;
		}
	}

	private static ItemStack hand(Player p) {
		ItemStack hand = p.getInventory().getItemInMainHand();
		return Utils.isNullableItem(hand) ? null : hand.clone();
	}

	private static void showTypeItem(Player p, LotteryItem li) {
		SimpleForm f = SimpleForm.builder().title("外觀物品")
				.content("§7目前：§f" + li.getTypeItem().getType().name()
						+ "\n§7把要用的物品拿在手上，再按下方按鈕。")
				.button("§a設為手上物品").button("§7返回")
				.validResultHandler(r -> run(p, () -> {
					if (r.clickedButtonId() == 0) {
						ItemStack hand = hand(p);
						if (hand == null)
							Utils.sendPluginMessage(p, "&c手上沒有物品。");
						else
							li.setTypeItem(hand);
					}
					showEdit(p, li);
				})).build();
		send(p, f);
	}

	/** 安慰獎 / 鑰匙：物品（手上）或金錢，二選一，可清除。 */
	private static void showOption(Player p, LotteryItem li, OptionObject option, String label) {
		Object receive = option.getRecive();
		String current = receive == null ? "§c未設定"
				: receive instanceof Money ? "§6金錢 " + ((Money) receive).getValue()
						: "§f物品 " + ((ItemStack) receive).getType().name();
		SimpleForm f = SimpleForm.builder().title(label)
				.content("§7目前：" + current + "\n§7物品類請先拿在手上。")
				.button("§a設為手上物品").button("§6設定金錢").button("§c清除").button("§7返回")
				.validResultHandler(r -> run(p, () -> {
					switch (r.clickedButtonId()) {
					case 0:
						ItemStack hand = hand(p);
						if (hand == null)
							Utils.sendPluginMessage(p, "&c手上沒有物品。");
						else
							option.setReciveItem(hand);
						showOption(p, li, option, label);
						break;
					case 1:
						showMoneyInput(p, label + "金額", receive instanceof Money
								? String.valueOf(((Money) receive).getValue()) : "",
								value -> {
									option.setReciveMoney(value == 0 ? null : new Money(value));
									showOption(p, li, option, label);
								}, () -> showOption(p, li, option, label));
						break;
					case 2:
						option.resetObjects();
						showOption(p, li, option, label);
						break;
					default:
						showEdit(p, li);
					}
				})).build();
		send(p, f);
	}

	private interface MoneyCallback {
		void accept(double value);
	}

	private static void showMoneyInput(Player p, String title, String current, MoneyCallback ok, Runnable back) {
		CustomForm f = CustomForm.builder().title(title)
				.input("§7金額（0 = 清除）", "例如 1000", current)
				.validResultHandler(r -> run(p, () -> {
					String value = input(r.asInput(0));
					if (!valid(value, InputType.DOUBLE_INCLUDE_ZERO)) {
						wrong(p);
						showMoneyInput(p, title, current, ok, back);
						return;
					}
					ok.accept(Double.parseDouble(value));
				}))
				.closedOrInvalidResultHandler(r -> run(p, back)).build();
		send(p, f);
	}

	// ---------- 獎品 ----------

	private static String giftLabel(Gift g) {
		String name = g.getDisplayName();
		return (name == null ? "§c未設定獎品" : strip(name)) + "\n§7機率 " + g.getChance() + "%"
				+ (g.getBroadcast() ? " §6全服廣播" : "");
	}

	private static void showGifts(Player p, LotteryItem li) {
		SimpleForm.Builder f = SimpleForm.builder().title("獎品列表 - " + li.getItemId())
				.content(li.getGifts().isEmpty() ? "§7還沒有獎品，按下方新增。" : "§7選擇要編輯的獎品");
		for (Gift g : li.getGifts())
			f.button(giftLabel(g));
		f.button("§a＋ 新增獎品").button("§7返回編輯");
		f.validResultHandler(r -> run(p, () -> {
			int i = r.clickedButtonId();
			if (i >= 0 && i < li.getGifts().size())
				showGift(p, li, li.getGifts().get(i));
			else if (i == li.getGifts().size()) {
				Gift g = new Gift();
				li.getGifts().add(g);
				showGift(p, li, g);
			} else
				showEdit(p, li);
		}));
		send(p, f.build());
	}

	private static void showGift(Player p, LotteryItem li, Gift g) {
		SimpleForm f = SimpleForm.builder().title(strip(Config.GUI_EDIT_GIFT_TITLE))
				.content("§7獎品：" + giftLabel(g)
						+ "\n§7數量/金額：§f" + (g.getAmount() == null ? "§c未設定" : g.getAmount())
						+ "\n§7音效：§f" + (g.hasSoundSet() ? g.getSound() : "無"))
				.button("§a設為手上物品").button("§6改為金錢獎品").button("§f設定數量/金額")
				.button("§f設定機率").button("§f全服廣播：" + (g.getBroadcast() ? "§a開" : "§c關"))
				.button("§f設定音效").button("§c刪除獎品").button("§7返回獎品列表")
				.validResultHandler(r -> run(p, () -> {
					switch (r.clickedButtonId()) {
					case 0:
						ItemStack hand = hand(p);
						if (hand == null) {
							Utils.sendPluginMessage(p, "&c手上沒有物品。");
						} else {
							g.setReciveItem(hand);
							g.setAmount(String.valueOf(hand.getAmount()));
						}
						showGift(p, li, g);
						break;
					case 1:
						g.setReciveMoney(new Money(0));
						g.setAmount(null);
						showGift(p, li, g);
						break;
					case 2:
						showGiftAmount(p, li, g);
						break;
					case 3:
						showGiftChance(p, li, g);
						break;
					case 4:
						g.setBroadcast(!g.getBroadcast());
						showGift(p, li, g);
						break;
					case 5:
						showGiftSound(p, li, g);
						break;
					case 6:
						confirm(p, "刪除獎品", "§7確定刪除這個獎品？", () -> {
							li.getGifts().remove(g);
							showGifts(p, li);
						}, () -> showGift(p, li, g));
						break;
					default:
						showGifts(p, li);
					}
				})).build();
		send(p, f);
	}

	private static void showGiftAmount(Player p, LotteryItem li, Gift g) {
		boolean money = g.getRecive() instanceof Money;
		CustomForm f = CustomForm.builder().title("獎品數量/金額")
				.input(money ? "§7金額（可用 100-500 表示隨機範圍）" : "§7數量（可用 1-5 表示隨機範圍）",
						money ? "例如 1000" : "例如 3", g.getAmount() == null ? "" : g.getAmount())
				.validResultHandler(r -> run(p, () -> {
					String value = input(r.asInput(0));
					InputType type = money ? InputType.DOUBLE_AMOUNT : InputType.INTEGER_AMOUNT;
					if (!valid(value, type) || value.equals("0")) {
						wrong(p);
						showGiftAmount(p, li, g);
						return;
					}
					if (value.contains("-")) {
						String[] parts = value.split("-");
						double d1 = Double.parseDouble(parts[0]);
						double d2 = Double.parseDouble(parts[1]);
						if (d1 > d2) {
							wrong(p);
							showGiftAmount(p, li, g);
							return;
						}
						if (d1 == d2)
							value = String.valueOf(d1);
					}
					g.setAmount(value);
					showGift(p, li, g);
				})).build();
		send(p, f);
	}

	private static void showGiftChance(Player p, LotteryItem li, Gift g) {
		CustomForm f = CustomForm.builder().title("獎品機率")
				.input("§7機率 %（0-100，100 = 必得）", "例如 5", g.getChance() == 0 ? "" : String.valueOf(g.getChance()))
				.validResultHandler(r -> run(p, () -> {
					String value = input(r.asInput(0));
					if (!valid(value, InputType.DOUBLE_NOT_INCLUDE_ZERO)
							|| Double.parseDouble(value) > 100) {
						wrong(p);
						showGiftChance(p, li, g);
						return;
					}
					g.setChance(Double.parseDouble(value));
					showGift(p, li, g);
				})).build();
		send(p, f);
	}

	private static void showGiftSound(Player p, LotteryItem li, Gift g) {
		CustomForm f = CustomForm.builder().title("獎品音效")
				.input("§7音效名,音量,音調（留空清除）", "ENTITY_PLAYER_LEVELUP,1,1",
						g.getSound() == null ? "" : g.getSound())
				.validResultHandler(r -> run(p, () -> {
					String value = input(r.asInput(0));
					if (!value.isEmpty() && !validSound(p, value)) {
						showGiftSound(p, li, g);
						return;
					}
					g.setSound(value.isEmpty() ? null : value);
					showGift(p, li, g);
				})).build();
		send(p, f);
	}

	// ---------- 可選獎品（玩家抽獎） ----------

	public static void showSelectGift(Player p, LotteryItem li, SelectableLotteryExecuter sle) {
		SimpleForm.Builder f = SimpleForm.builder().title(strip(Config.GUI_SELECTABLE_GIFT_TITLE))
				.content("§7選擇一個獎品");
		for (Gift g : li.getGifts()) {
			String name = g.getDisplayName();
			f.button(name == null ? "獎品" : strip(name));
		}
		f.validResultHandler(r -> run(p, () -> {
			int i = r.clickedButtonId();
			if (i < 0 || i >= li.getGifts().size())
				return;
			Gift drawn = li.getGifts().get(i).draw();
			ItemStack hand = p.getInventory().getItemInMainHand().clone();
			hand.setAmount(1);
			if (!p.hasPermission("lotteryitem.tester"))
				p.getInventory().removeItem(hand);
			if (sle.getLottery().hasCoolDown()) {
				LICds cds = Main.liCds.get(p);
				if (cds != null)
					cds.addLotteryItem(sle.getLottery().getItemId(), sle.getLottery().getCoolDown());
			}
			if (sle.getLottery().hasKey()) {
				sle.getLottery().getKey().executeRemove(p);
				sle.showConsumeKey();
			}
			sle.showUseDisplay();
			sle.showGiftDisplay(drawn);
			if (sle.getLottery().hasSoundSet())
				sle.playSound(sle.getLottery().getSoundSet());
			drawn.executeGive(p);
		}));
		send(p, f.build());
	}
}
