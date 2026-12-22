package me.old.li.Utilss;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import me.old.li.Config;
import me.old.li.LotteryItem;
import me.old.li.Main;
import me.old.li.files.Saves;
import me.old.li.optionObjects.Gift;
import me.old.li.optionObjects.OptionObject;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;

public class LotteryExecuter {

	protected Player p;
	protected LotteryItem li;
	protected List<OptionObject> results;
	/** 一次性兌換旗標：任何兌換嘗試（成功或失敗）後都不可重用同一個 executer。 */
	protected boolean consumed;

	public LotteryExecuter(Player p, LotteryItem li) {
		this.p = p;
		this.li = li.clone();
		this.results = new ArrayList<>();
	}

	public boolean execute() {
		if (consumed)
			return false;
		if (!refreshFromConfig())
			return false;
		if (checkFirst())
			return false;
		try {
			draw();
		} catch (Throwable t) {
			Bukkit.getLogger().log(Level.WARNING, "[LotteryItem] 抽獎失敗（獎品設定不合法），未扣除任何物品", t);
			Utils.sendPluginMessage(p, Config.LOTTERYITEM_NOT_AVAILABLE);
			return false;
		}
		return redeem(results);
	}

	/**
	 * 兌換時重新從設定載入抽獎物：管理員在 GUI/表單開啟期間刪除或修改設定，
	 * 以最新設定為準；已被刪除則拒絕兌換。
	 */
	protected boolean refreshFromConfig() {
		Object saved = Saves.getConfig().get(li.getItemId());
		if (!(saved instanceof LotteryItem)) {
			Utils.sendPluginMessage(p, Config.LOTTERYITEM_NOT_AVAILABLE);
			return false;
		}
		this.li = ((LotteryItem) saved).clone();
		return true;
	}

	/**
	 * 原子兌換：先驗證所有獎品，再依序成功扣除抽獎物（PDC 核對）與鑰匙、
	 * 原子搶占冷卻，最後才給獎。任一步失敗都不給獎，已扣除的會退回。
	 * 給獎前的所有驗證都完成後才開始扣除，避免給獎後例外保留抽獎物刷獎。
	 */
	public boolean redeem(List<OptionObject> prizes) {
		if (consumed)
			return false;
		consumed = true;
		if (p == null || !p.isOnline())
			return false;
		if (prizes == null)
			prizes = new ArrayList<>();
		// 兌換當下重驗期限/冷卻/鑰匙（GUI 開啟期間狀態可能已改變）
		if (checkFirst())
			return false;
		if (!validatePrizes(prizes)) {
			Bukkit.getLogger().warning("[LotteryItem] 獎品/鑰匙/音效設定不合法，拒絕兌換: " + li.getItemId());
			Utils.sendPluginMessage(p, Config.LOTTERYITEM_NOT_AVAILABLE);
			return false;
		}
		// 1) 扣除抽獎物（核對 PDC id，成功扣除才繼續）
		Deduction deduction = deductLotteryItem();
		if (deduction == null) {
			Utils.sendPluginMessage(p, Config.LOTTERYITEM_NOT_AVAILABLE);
			return false;
		}
		// 2) 扣除鑰匙（成功扣除才繼續，失敗退回抽獎物）
		boolean keyDeducted = false;
		if (li.hasKey()) {
			if (!li.getKey().executeRemove(p)) {
				refundLotteryItem(deduction);
				Utils.sendPluginMessage(p, Config.LOTTERYITEM_NO_KEY);
				return false;
			}
			keyDeducted = true;
		}
		// 3) 原子搶占冷卻（失敗退回鑰匙與抽獎物）
		if (li.hasCoolDown()) {
			LICds cds = Main.liCds.computeIfAbsent(p.getUniqueId(), k -> new LICds());
			if (!cds.tryClaim(li.getItemId(), li.getCoolDown())) {
				if (keyDeducted)
					li.getKey().refundRemove(p);
				refundLotteryItem(deduction);
				showCdDisplay();
				return false;
			}
		}
		// 4) 扣除全部成功後才給獎；顯示/音效例外不影響已完成的兌換
		if (keyDeducted) {
			try {
				showConsumeKey();
			} catch (Throwable t) {
				Bukkit.getLogger().log(Level.WARNING, "[LotteryItem] 顯示鑰匙消耗失敗", t);
			}
		}
		try {
			showUseDisplay();
		} catch (Throwable t) {
			Bukkit.getLogger().log(Level.WARNING, "[LotteryItem] 顯示使用訊息失敗", t);
		}
		if (prizes.isEmpty()) {
			Utils.sendPluginMessage(p, Config.LOTTERYITEM_GET_SHIT);
		} else {
			for (OptionObject o : prizes) {
				try {
					showGiftDisplay(o);
				} catch (Throwable t) {
					Bukkit.getLogger().log(Level.WARNING, "[LotteryItem] 顯示獎品失敗", t);
				}
				try {
					o.executeGive(p);
				} catch (Throwable t) {
					Bukkit.getLogger().log(Level.SEVERE, "[LotteryItem] 給獎失敗（已扣除抽獎物）", t);
				}
				if (o instanceof Gift && ((Gift) o).getBroadcast()) {
					try {
						broadCastGift((Gift) o);
					} catch (Throwable t) {
						Bukkit.getLogger().log(Level.WARNING, "[LotteryItem] 廣播失敗", t);
					}
				}
			}
		}
		// 播放聲音（獎品音效優先於全域音效）
		try {
			String sound = li.hasSoundSet() ? li.getSoundSet() : null;
			for (OptionObject o : prizes) {
				if (o instanceof Gift && ((Gift) o).hasSoundSet()) {
					sound = ((Gift) o).getSound();
					break;
				}
			}
			if (sound != null)
				playSound(sound);
		} catch (Throwable t) {
			Bukkit.getLogger().log(Level.WARNING, "[LotteryItem] 播放音效失敗", t);
		}
		return true;
	}

	private static class Deduction {
		ItemStack stack; // 實際扣除的抽獎物（數量 1）
		boolean testerBypass; // tester 權限不實際扣除，退回時不補發
	}

	/**
	 * 從玩家背包（儲存格 + 副手）找 PDC id 相符的抽獎物並扣除 1 個。
	 * 找不到或扣除未成功回傳 null。tester 仍須持有相符抽獎物，但不扣除。
	 */
	private Deduction deductLotteryItem() {
		ItemStack[] storage = p.getInventory().getStorageContents();
		for (int i = 0; i < storage.length; i++) {
			ItemStack stack = storage[i];
			if (Utils.isNullableItem(stack) || stack.getAmount() < 1)
				continue;
			if (!li.getItemId().equals(Utils.getLiKey(stack)))
				continue;
			Deduction d = new Deduction();
			d.stack = stack.clone();
			d.stack.setAmount(1);
			if (p.hasPermission("lotteryitem.tester")) {
				d.testerBypass = true;
				return d;
			}
			int before = stack.getAmount();
			if (before == 1)
				p.getInventory().setItem(i, null);
			else
				stack.setAmount(before - 1);
			// 核對扣除結果
			ItemStack after = p.getInventory().getItem(i);
			int afterAmount = Utils.isNullableItem(after) ? 0 : after.getAmount();
			if (afterAmount != before - 1)
				return null;
			return d;
		}
		ItemStack offhand = p.getInventory().getItemInOffHand();
		if (!Utils.isNullableItem(offhand) && offhand.getAmount() >= 1
				&& li.getItemId().equals(Utils.getLiKey(offhand))) {
			Deduction d = new Deduction();
			d.stack = offhand.clone();
			d.stack.setAmount(1);
			if (p.hasPermission("lotteryitem.tester")) {
				d.testerBypass = true;
				return d;
			}
			int before = offhand.getAmount();
			if (before == 1)
				p.getInventory().setItemInOffHand(null);
			else
				offhand.setAmount(before - 1);
			ItemStack after = p.getInventory().getItemInOffHand();
			int afterAmount = Utils.isNullableItem(after) ? 0 : after.getAmount();
			if (afterAmount != before - 1)
				return null;
			return d;
		}
		return null;
	}

	private void refundLotteryItem(Deduction d) {
		if (d == null || d.testerBypass || d.stack == null)
			return;
		java.util.Map<Integer, ItemStack> map = p.getInventory().addItem(d.stack.clone());
		for (ItemStack is : map.values())
			p.getWorld().dropItemNaturally(p.getLocation(), is);
	}

	/** 給獎前驗證所有獎品、鑰匙、冷卻與音效設定，任一不合法回傳 false。 */
	protected boolean validatePrizes(List<OptionObject> prizes) {
		if (li.hasCoolDown() && li.getCoolDown() > Utils.MAX_COOLDOWN_SECONDS)
			return false;
		if (li.hasKey() && !li.getKey().isValidOption())
			return false;
		if (li.hasSoundSet() && !Utils.isValidSoundSet(li.getSoundSet()))
			return false;
		for (OptionObject o : prizes) {
			if (o == null || o.getRecive() == null)
				return false;
			if (o instanceof Gift) {
				Gift g = (Gift) o;
				if (!g.isResolvedAmountValid())
					return false;
				if (g.hasSoundSet() && !Utils.isValidSoundSet(g.getSound()))
					return false;
				Object receive = g.getRecive();
				if (receive instanceof ItemStack && LIApi.isLotteryItem((ItemStack) receive)) {
					String key = Utils.getLiKey((ItemStack) receive);
					if (!(Saves.getConfig().get(key) instanceof LotteryItem))
						return false;
				}
			} else if (!o.isValidOption()) {
				return false;
			}
		}
		return true;
	}

	protected boolean checkFirst() {
		// 超過使用期限（日期無法解析時 fail-closed，不放行）
		if (li.hasPeriodOfUse()) {
			try {
				Date current = new Date();
				SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
				sdf.setLenient(false);
				Date liDeadline = sdf.parse(li.getPeriodOfUse());
				if (!current.before(liDeadline)) {
					Utils.sendPluginMessage(p, Config.LOTTERYITEM_AFTER_DEADLINE);
					return true;
				}
			} catch (Throwable t) {
				Bukkit.getLogger().log(Level.WARNING, "無法轉換日期，拒絕使用抽獎物: " + li.getItemId(), t);
				Utils.sendPluginMessage(p, Config.LOTTERYITEM_AFTER_DEADLINE);
				return true;
			}
		}
		// 檢查冷卻時間
		if (li.hasCoolDown() && !coolDownYet()) {
			showCdDisplay();
			return true;
		}
		// 檢查開啟需求
		if (li.hasKey() && !li.getKey().hasContain(p)) {
			Utils.sendPluginMessage(p, Config.LOTTERYITEM_NO_KEY);
			return true;
		}
		return false;
	}

	protected boolean coolDownYet() {
		LICds liCds = Main.liCds.get(p.getUniqueId());
		return liCds == null || !liCds.hasLotteryItem(li.getItemId());
	}

	protected void showCdDisplay() {
		LICds liCds = Main.liCds.get(p.getUniqueId());
		if (liCds != null && liCds.hasLotteryItem(li.getItemId())) {
			Utils.sendPluginMessage(p,
					Config.LOTTERYITEM_NOT_COOLDOWN_YET.replace("{seconds}", liCds.getCountDown(li.getItemId()) + ""));
		}
	}

	public void showConsumeKey() {
		String consume_key = Config.LOTTERYITEM_CONSUME_KEY;
		if (consume_key == null)
			return;

		String keyName = li.getKey().getTypeDisplay();
		String amount = li.getKey().getResultAmount();
		consume_key = consume_key.replace("{amount}", amount);

		if (!Config.SHOW_ITEM) {
			consume_key = consume_key.replace("{key}", keyName);
			Utils.sendPluginMessage(p, consume_key);
			return;
		}

		String trans = trans(consume_key, "{key}");
		String[] split = trans.split("\\{spe\\}");

		ItemStack key = li.getKey().buildItem();

		TextComponent.Builder cb = Component.text().append(Component.text(Config.SETTINGS_PLUGIN_PREFIX + " "));
		for (String str : split) {
			if (str.equals("{key}")) {
				cb.append(Component.text(keyName).hoverEvent(key.asHoverEvent()));
				continue;
			}
			cb.append(Component.text(str));
		}

		this.p.sendMessage(cb.build());
	}

	protected void draw() {
		// 是否為單一抽取
		if (li.isSingleExtract()) {
			List<Gift> newGifts = new ArrayList<>(li.getGifts());
			if (newGifts.isEmpty())
				return;
			// 機率由小至大排序
			Utils.sortGifts(newGifts, 2);
			for (int i = 0; i <= newGifts.size(); i++) {
				if (results.size() > 0)
					break;
				if (i == newGifts.size()) {
					// 檢查是否有安慰獎；否則給最後一個獎品（須 draw 正規化數量）
					if (li.hasConsoPrize())
						results.add(li.getConsoPrize().clone());
					else
						results.add(newGifts.get(i - 1).draw());
					break;
				}
				newGifts.get(i).draw(results);
			}
			return;
		}
		// 正常抽
		for (Gift g : li.getGifts())
			g.draw(results);
		// 安慰獎（clone，避免給獎變動設定物件）
		if (results.size() == 0 && li.hasConsoPrize())
			results.add(li.getConsoPrize().clone());

	}

	/** 僅顯示抽獎結果，不給獎（給獎統一在 redeem 扣除成功後進行）。 */
	public void showGetDisplay() {
		if (results.size() == 0) {
			Utils.sendPluginMessage(p, Config.LOTTERYITEM_GET_SHIT);
			return;
		}
		for (OptionObject o : results)
			showGiftDisplay(o);
	}

	public void playSound(String soundStr) {
		if (!Utils.isValidSoundSet(soundStr))
			return;
		String soundSet[] = soundStr.split(",");
		Sound sound = Sound.valueOf(soundSet[0].trim().toUpperCase());
		float volume = Float.parseFloat(soundSet[1].trim());
		float pitch = Float.parseFloat(soundSet[2].trim());
		p.playSound(p.getLocation(), sound, volume, pitch);
	}

	private void broadCastGift(Gift o) {
		String bro = Config.LOTTERYITEM_BROADCAST
			.replace("{player}", p.getName()).replace("{amount}", o.getResultAmount())
			.replace("{li_name}", li.getLotteryItemName()).replace("{gift_name}", o.getTypeDisplay());
		Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "cmi broadcast " + bro);
	}

	public void showGiftDisplay(OptionObject o) {
		String gift_get = Config.LOTTERYITEM_GIFT_GET;
		if (gift_get == null)
			return;

		String giftName = o.getTypeDisplay();
		String amount = o.getResultAmount();
		gift_get = gift_get.replace("{amount}", amount);

		if (!Config.SHOW_ITEM) {
			gift_get = gift_get.replace("{gift_name}", giftName);
			Utils.sendPluginMessage(p, gift_get);
			return;
		}

		String trans = trans(gift_get, "{gift_name}");
		String[] split = trans.split("\\{spe\\}");

		ItemStack item = o.buildItem();

		TextComponent.Builder cb = Component.text().append(Component.text(Config.SETTINGS_PLUGIN_PREFIX + " "));

		for (String str : split) {
			if (str.equals("{gift_name}")) {
				cb.append(Component.text(giftName).hoverEvent(item.asHoverEvent()));
				continue;
			}
			cb.append(Component.text(str));
		}

		this.p.sendMessage(cb.build());
	}

	public void showUseDisplay() {
		String li_use = Config.LOTTERYITEM_USE;
		if (li_use == null)
			return;

		String lotteryName = li.getLotteryItemName();

		if (!Config.SHOW_ITEM) {
			li_use = li_use.replace("{li_name}", lotteryName);
			Utils.sendPluginMessage(p, li_use);
			return;
		}

		String trans = trans(li_use, "{li_name}");

		String[] split = trans.split("\\{spe\\}");

		ItemStack item = li.buildItem();

		TextComponent.Builder cb = Component.text().append(Component.text(Config.SETTINGS_PLUGIN_PREFIX + " "));

		for (String str : split) {
			if (str.equals("{li_name}")) {
				cb.append(Component.text(lotteryName).hoverEvent(item.asHoverEvent()));
				continue;
			}
			cb.append(Component.text(str));
		}

		this.p.sendMessage(cb.build());
	}

	private String trans(String str, String... args) {
		String temp = str;
		for (String s : args) {
			temp = temp.replace(s, "{spe}" + s + "{spe}");
		}
		return temp;
	}

	public LotteryItem getLottery() {
		return this.li;
	}

}
