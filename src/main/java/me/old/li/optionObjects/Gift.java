package me.old.li.optionObjects;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.bukkit.Bukkit;
import org.bukkit.configuration.serialization.ConfigurationSerializable;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import me.old.li.Config;
import me.old.li.LotteryItem;
import me.old.li.Utilss.Hooker;
import me.old.li.Utilss.LIApi;
import me.old.li.Utilss.Utils;
import me.old.li.files.Saves;

public class Gift extends OptionObject implements ConfigurationSerializable, Comparable<Gift> {

	private String amount;
	private double chance;
	private boolean broadcast;
	private String sound;

	public Gift() {
		super();
		this.amount = null;
		this.chance = 0;
		this.broadcast = false;
		this.sound = null;
	}

	@Override
	public Gift clone() {
		Gift conso = null;
		try {
			conso = (Gift) super.clone();
			conso.receiveItem = (receiveItem != null ? receiveItem.clone() : null);
			conso.receiveMoney = (receiveMoney != null ? receiveMoney.clone() : null);
		} catch (CloneNotSupportedException e) {
			e.printStackTrace();
		}
		return conso;
	}

	@Override
	public String toString() {
		StringBuilder sb = new StringBuilder();
		sb.append("item=" + (receiveItem != null ? receiveItem.toString() : "null"));
		sb.append(",money=" + (receiveMoney != null ? receiveMoney.toString() : "null"));
		sb.append(",amount=" + amount);
		sb.append(",chance=" + chance);
		sb.append(",broadcast=" + broadcast);
		sb.append(",sound=" + sound);
		return sb.toString();
	}

	public Gift(Map<String, Object> map) {
		this();
		Object o = map.get("receive");
		if (o == null)
			return;
		if (o instanceof ItemStack)
			this.receiveItem = (ItemStack) o;
		if (o instanceof Money)
			this.receiveMoney = (Money) o;
		Object amt = map.get("amount");
		this.amount = amt == null ? null : String.valueOf(amt);
		Object ch = map.get("chance");
		this.chance = ch instanceof Number ? ((Number) ch).doubleValue() : 0;
		Object bc = map.get("broadcast");
		this.broadcast = bc instanceof Boolean && (Boolean) bc;
		Object sd = map.get("sound");
		this.sound = sd == null ? null : String.valueOf(sd);
	}

	@Override
	public Map<String, Object> serialize() {
		Map<String, Object> map = new HashMap<>();
		map.put("receive", this.getRecive());
		map.put("amount", this.amount);
		map.put("chance", this.chance);
		map.put("broadcast", this.broadcast);
		map.put("sound", this.sound);
		return map;
	}

	@Override
	public void setReciveItem(ItemStack is) {
		this.receiveItem = Utils.isNullableItem(is) ? null : is.clone();
		if (!Utils.isNullableItem(this.receiveItem))
			this.receiveItem.setAmount(1);
		this.receiveMoney = null;
	}

	public void setAmount(String str) {
		if (str == null) {
			amount = null;
			return;
		}
		// 正規化："3.0" -> "3"、"3.0-5.0" -> "3-5"，避免 Integer.valueOf("3.0") 例外
		String[] parts = str.trim().split("-");
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < parts.length; i++) {
			String n = Utils.normalizeNumber(parts[i]);
			if (i > 0)
				sb.append("-");
			sb.append(n == null ? parts[i].trim() : n);
		}
		amount = sb.toString();
	}

	/**
	 * 解析並驗證 amount（單值或範圍）。不合法丟 IllegalArgumentException。
	 * 物品獎品必須是 1..MAX_ITEM_AMOUNT 的整數；金錢獎品必須有限、正數且不超過上限。
	 */
	private double[] parseAmountRange() {
		if (amount == null || amount.trim().isEmpty())
			throw new IllegalArgumentException("gift amount is null");
		if (getRecive() == null)
			throw new IllegalArgumentException("gift receive is null");
		String[] parts = amount.trim().split("-");
		if (parts.length < 1 || parts.length > 2)
			throw new IllegalArgumentException("gift amount format: " + amount);
		double[] vals = new double[parts.length];
		for (int i = 0; i < parts.length; i++) {
			try {
				vals[i] = Double.parseDouble(parts[i].trim());
			} catch (NumberFormatException e) {
				throw new IllegalArgumentException("gift amount not a number: " + amount);
			}
			boolean ok = receiveItem != null ? Utils.isValidItemAmount(vals[i])
					: Utils.isValidMoneyAmount(vals[i]);
			if (!ok)
				throw new IllegalArgumentException("gift amount out of range: " + amount);
		}
		if (vals.length == 2 && vals[0] > vals[1])
			throw new IllegalArgumentException("gift amount range reversed: " + amount);
		return vals;
	}

	/** 設定層級驗證（允許範圍）：給獎/兌換前先驗證所有獎品。 */
	public boolean isAmountConfigValid() {
		try {
			parseAmountRange();
		} catch (IllegalArgumentException e) {
			return false;
		}
		return Double.isFinite(chance) && chance >= 0 && chance <= 100;
	}

	/** 已抽出結果驗證（必須是單值）。 */
	public boolean isResolvedAmountValid() {
		try {
			return parseAmountRange().length == 1;
		} catch (IllegalArgumentException e) {
			return false;
		}
	}

	public String getAmount() {
		return amount;
	}

	public double getChance() {
		return this.chance;
	}

	public void setChance(double d) {
		this.chance = d;
	}

	public boolean getBroadcast() {
		return this.broadcast;
	}

	public void setBroadcast(boolean b) {
		this.broadcast = b;
	}

	public String getSound() {
		return this.sound;
	}

	public void setSound(String sound) {
		this.sound = sound;
	}

	public boolean hasSoundSet() {
		return this.sound != null;
	}

	public String getItemDisplay() {
		String item_display = getDisplayName();

		String chance_display = Config.CHANCE_DISPLAY.replace("{chance}", this.chance + "");
		item_display = item_display.replace("{chance_display}", chance_display);

		String dis = (this.chance == 100 ? Config.GIFT_FIXED_DISPLAY : Config.GIFT_RANDOM_DISPLAY);
		return dis.replace("{detail}", item_display);
	}

	public String getSelectableDisplay() {
		String item_display = getDisplayName();
		return Config.GIFT_SELECTABLE_DISPLAY.replace("{detail}", item_display);
	}

//	public String getShowName() {
//		String item_display = "";
//		if (this.getRecive() instanceof ItemStack) {
//			item_display = Utils.getItemName((ItemStack) this.getRecive());
//		} else if (this.getRecive() instanceof Money) {
//			item_display = Config.TYPE_MONEY_NAME;
//		}
//		return item_display;
//	}

	public String getItemName() {
		String item_display = "";
		if (this.getRecive() instanceof ItemStack) {
			String itemName = Utils.getItemName((ItemStack) this.getRecive());
			item_display = Config.ITEM_DISPLAY.replace("{item_name}", itemName);
		} else if (this.getRecive() instanceof Money) {
			item_display = Config.MONEY_DISPLAY.replace("{item_name}", Config.TYPE_MONEY_NAME);
		}
		return item_display;
	}

	public String getDisplayName() {
		if (this.getRecive() instanceof ItemStack) {
			String itemName = Utils.getItemName((ItemStack) this.getRecive());
			return Config.ITEM_DISPLAY.replace("{item_name}", itemName).replace("{amount}", this.getAmount() == null ? "?" : this.getAmount());
		} else if (this.getRecive() instanceof Money) {
			return Config.MONEY_DISPLAY.replace("{amount}", this.getAmount() == null ? "?" : this.getAmount()).replace("{item_name}",
					Config.TYPE_MONEY_NAME);
		}
		return null;
	}

	@Override
	public String getDisplay() {
		if (this.receiveItem != null) {
			String name = Utils.getItemName(this.receiveItem);
			return Config.ITEM_DISPLAY.replace("{item_name}", name).replace("{amount}", amount == null ? "?" : amount);
		}
		if (this.receiveMoney != null) {
			String name = Config.MONEY_DISPLAY.replace("{item_name}", Config.TYPE_MONEY_NAME);
			return name.replace("{amount}", amount == null ? "?" : amount);
		}
		return null;
	}

	public Gift draw() {
		Gift g = this.clone();
		double[] vals = g.parseAmountRange();
		if (vals.length == 1) {
			g.amount = Utils.normalizeNumber(String.valueOf(vals[0]));
		} else if (g.receiveItem != null) {
			long lo = (long) vals[0], hi = (long) vals[1];
			long v = lo + (long) (Math.random() * (hi - lo + 1));
			if (v > hi)
				v = hi;
			g.amount = String.valueOf(v);
		} else {
			// 金錢範圍：以分為單位隨機，避免小數誤差
			long loCents = (long) Math.ceil(vals[0] * 100);
			long hiCents = (long) Math.floor(vals[1] * 100);
			if (hiCents < loCents)
				hiCents = loCents;
			long cents = loCents + (long) (Math.random() * (hiCents - loCents + 1));
			if (cents > hiCents)
				cents = hiCents;
			g.amount = Utils.normalizeNumber(String.valueOf(cents / 100.0));
		}
		return g;
	}

	public void draw(List<OptionObject> source) {
		if (!Double.isFinite(chance) || chance <= 0 || chance > 100)
			return;
		if (Math.random() * 10000000 + 1 <= chance * 100000) {
			source.add(this.draw());
		}
	}

	@Override
	public String getResultAmount() {
		return this.amount;
	}

	@Override
	public void executeGive(Player p) {
		if (!isResolvedAmountValid()) {
			Bukkit.getLogger().warning("[LotteryItem] 獎品數量/金額不合法，未給獎: " + this);
			return;
		}
		double value = parseAmountRange()[0];
		if (this.receiveItem != null) {
			ItemStack give = this.receiveItem.clone();
			if (LIApi.isLotteryItem(give)) {
				String key = Utils.getLiKey(give);
				Object saved = key == null ? null : Saves.getConfig().get(key);
				if (!(saved instanceof LotteryItem)) {
					Bukkit.getLogger().warning("[LotteryItem] 獎品抽獎物不存在，未給獎: " + key);
					return;
				}
				give = ((LotteryItem) saved).buildItem();
			}
			give.setAmount((int) value);
			Map<Integer, ItemStack> map = p.getInventory().addItem(give);
			if (map.size() > 0) {
				Utils.sendPluginMessage(p, Config.INVENTORY_FULL);
				for (ItemStack is : map.values())
					p.getWorld().dropItemNaturally(p.getLocation(), is);
			}
			return;
		}
		if (this.receiveMoney != null) {
			if (Hooker.getEconomy() == null) {
				Bukkit.getLogger().warning("[LotteryItem] 經濟插件不存在，金錢獎品未入帳: " + this);
				return;
			}
			net.milkbowl.vault.economy.EconomyResponse resp = Hooker.getEconomy().depositPlayer(p, value);
			if (resp == null || !resp.transactionSuccess())
				Bukkit.getLogger().warning("[LotteryItem] 金錢獎品入帳失敗: " + p.getName() + " " + this);
		}
	}

	public boolean isFinished() {
		if (this.getRecive() == null || this.amount == null || this.chance == 0)
			return false;
		return true;
	}

	public boolean isSingleAmount() {
		try {
			double[] vals = parseAmountRange();
			return vals.length == 1 && vals[0] <= 1;
		} catch (IllegalArgumentException e) {
			return false;
		}
	}

	@Override
	public int compareTo(Gift g2) {
		int x = Double.compare(g2.getChance(), this.getChance());
		if (x != 0)
			return x;
		String n1 = this.getItemName(), n2 = g2.getItemName();
		int z = (n1 == null ? "" : n1).compareTo(n2 == null ? "" : n2);
		if (z != 0)
			return z;
		double[] a = amountOrZero(), b = g2.amountOrZero();
		int w = Double.compare(a[0], b[0]);
		if (w != 0)
			return w;
		if (a.length != b.length)
			return a.length - b.length;
		return a.length > 1 ? Double.compare(a[1], b[1]) : 0;
	}

	private double[] amountOrZero() {
		try {
			return parseAmountRange();
		} catch (IllegalArgumentException e) {
			return new double[] { 0 };
		}
	}

}
