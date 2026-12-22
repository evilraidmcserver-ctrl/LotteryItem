package me.old.li.Utilss;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import me.old.li.Config;
import me.old.li.LotteryItem;
import me.old.li.Main;
import me.old.li.files.Items;
import me.old.li.files.Saves;
import me.old.li.files.Strings;
import me.old.li.optionObjects.Gift;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;

public class Utils {

	// 數量/金額/冷卻上限：防止 Infinity、超大數值刷獎或讓經濟系統溢位
	public static final int MAX_ITEM_AMOUNT = 2304; // 36 格 * 64
	public static final double MAX_MONEY_AMOUNT = 1_000_000_000d;
	public static final int MAX_COOLDOWN_SECONDS = 2_592_000; // 30 天
	public static final float MAX_SOUND_VALUE = 100f;

	public static boolean isValidMoneyAmount(double v) {
		return Double.isFinite(v) && v > 0 && v <= MAX_MONEY_AMOUNT;
	}

	public static boolean isValidItemAmount(double v) {
		return Double.isFinite(v) && v >= 1 && v <= MAX_ITEM_AMOUNT && v == Math.floor(v);
	}

	/** 正規化數字字串："3.0" -> "3"，"3.50" -> "3.5"；無法解析回傳 null。 */
	public static String normalizeNumber(String s) {
		if (s == null)
			return null;
		try {
			double d = Double.parseDouble(s.trim());
			if (!Double.isFinite(d))
				return null;
			if (d == Math.floor(d) && Math.abs(d) <= 9_007_199_254_740_992d)
				return String.valueOf((long) d);
			return String.valueOf(d);
		} catch (NumberFormatException e) {
			return null;
		}
	}

	/** 音效設定 "NAME,volume,pitch" 是否合法（名稱存在、數值有限且有上限）。 */
	public static boolean isValidSoundSet(String soundStr) {
		if (soundStr == null)
			return false;
		String[] parts = soundStr.split(",");
		if (parts.length != 3)
			return false;
		try {
			org.bukkit.Sound.valueOf(parts[0].trim().toUpperCase());
			float volume = Float.parseFloat(parts[1].trim());
			float pitch = Float.parseFloat(parts[2].trim());
			return Float.isFinite(volume) && Float.isFinite(pitch) && volume >= 0 && pitch >= 0
					&& volume <= MAX_SOUND_VALUE && pitch <= MAX_SOUND_VALUE;
		} catch (IllegalArgumentException e) {
			return false;
		}
	}

	public static void sendPluginMessage(CommandSender sender, String message) {
		sender.sendMessage(
				Config.SETTINGS_PLUGIN_PREFIX + " §r" + ChatColor.translateAlternateColorCodes('&', message));
	}

	public static void sendActionBar(Player p, String message) {
		p.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(message));
	}

	public static boolean isNullableItem(ItemStack is) {
		return (is == null || is.getType() == Material.AIR);
	}

	public static void loadConfig(Class<?> clazz) {

		for (String key : Main.getInstance().getConfig().getKeys(true)) {
			String temp = key.toUpperCase().replace(".", "_");
			try {
				Field f = clazz.getDeclaredField(temp);
				try {
					Object o = transColor(Main.getInstance().getConfig().get(key));
					f.set(new Config(), o);
				} catch (IllegalArgumentException | IllegalAccessException e) {
					// TODO Auto-generated catch block
					continue;
				}
			} catch (NoSuchFieldException | SecurityException e) {
				// e.printStackTrace();
				continue;
			}
		}

		for (String key : Strings.getConfig().getKeys(true)) {
			String temp = key.toUpperCase().replace(".", "_");
			try {
				Field f = clazz.getDeclaredField(temp);
				try {
					Object o = transColor(Strings.getConfig().get(key));
					f.set(new Config(), o);
				} catch (IllegalArgumentException | IllegalAccessException e) {
					// TODO Auto-generated catch block
					continue;
				}
			} catch (NoSuchFieldException | SecurityException e) {
				// e.printStackTrace();
				continue;
			}
		}
	}

	@SuppressWarnings("unchecked")
	private static Object transColor(Object o) {
		Object temp = o;
		if (o.getClass() == String.class) {
			temp = ChatColor.translateAlternateColorCodes('&', (String) o);
		} else if (o.getClass() == ArrayList.class) {
			List<String> list = Arrays.asList(((List<String>) o).toArray(new String[0]));
			for (int i = 0; i < list.size(); i++)
				list.set(i, ChatColor.translateAlternateColorCodes('&', list.get(i)));
			temp = list;
		}
		return temp;
	}

	public static String getItemName(ItemStack is) {
		String name = is.getType().name();
		if (is.hasItemMeta() && is.getItemMeta().hasDisplayName())
			return is.getItemMeta().getDisplayName();
		for (String key : Items.getConfig().getKeys(false)) {
			if (key.toUpperCase().equals(name))
				return Items.getConfig().getString(key);
		}
		return name;
	}

	public static String getBooleanSymbol(boolean b) {
		return b ? "§a§l✔" : "§c✘";
	}

	public static String getReasons(LotteryItem li) {
		StringBuilder sb = new StringBuilder();
		if (!li.hasLiName())
			sb.append(Config.REASON_NO_NAME + "\n");
		if (!li.hasLiLore())
			sb.append(Config.REASON_NO_LORE + "\n");
		if (li.getGifts().size() == 0)
			sb.append(Config.REASON_NO_GIFTS);
		return sb.toString();
	}

	public static void replacePlayerLotteryItem(LotteryItem li) {
		for (Player p : Bukkit.getOnlinePlayers())
			replaceSinglePlayer(p, li);
	}

	public static void replaceSinglePlayer(Player p, LotteryItem li) {
		String liId = li.getItemId();
		// Clear cds
		LICds cds = Main.liCds.get(p.getUniqueId());
		if (cds != null && cds.hasLotteryItem(liId))
			cds.removeLotteryItem(liId);

		for (int i = 0; i < p.getInventory().getSize(); i++) {
			ItemStack is = p.getInventory().getItem(i);
			if (Utils.isNullableItem(is))
				continue;
			String itemId = getLiKey(is);
			if (itemId == null)
				continue;
			if (!liId.equals(itemId))
				continue;

			// replace item
			ItemStack replacedItem = li.buildItem();
			replacedItem.setAmount(is.getAmount());
			p.getInventory().setItem(i, replacedItem);
		}
	}

	public static void replaceAllPlayerLottery() {
		for (Player p : Bukkit.getOnlinePlayers()) {
			for (int i = 0; i < p.getInventory().getSize(); i++) {
				ItemStack is = p.getInventory().getItem(i);
				if (Utils.isNullableItem(is))
					continue;
				if (!LIApi.isLotteryItem(is))
					continue;
				String liKey = Utils.getLiKey(is);
				if (!Saves.getConfig().contains(liKey))
					continue;

				String key = Utils.getLiKey(is);
				LotteryItem li = (LotteryItem) Saves.getConfig().get(key);

				ItemStack li_item = li.buildItem();
				li_item.setAmount(is.getAmount());

				p.getInventory().setItem(i, li_item);
			}
		}
	}

	// 抽獎物標記改用原版 PDC（不再依賴 NBTAPI）
	public static final NamespacedKey LI_KEY = new NamespacedKey("lotteryitem", "likey");

	public static String getLiKey(ItemStack is) {
		if (isNullableItem(is) || !is.hasItemMeta())
			return null;
		return is.getItemMeta().getPersistentDataContainer().get(LI_KEY, PersistentDataType.STRING);
	}

	public static ItemStack setLiKey(ItemStack is, String liKey) {
		ItemMeta meta = is.getItemMeta();
		if (meta != null) {
			meta.getPersistentDataContainer().set(LI_KEY, PersistentDataType.STRING, liKey);
			is.setItemMeta(meta);
		}
		return is;
	}

	private static int amountParts(String amount) {
		return amount == null ? 1 : amount.split("-").length;
	}

	private static double parseAmountPart(String amount, int idx) {
		if (amount == null)
			return 0;
		String[] parts = amount.split("-");
		if (idx >= parts.length)
			return 0;
		try {
			double d = Double.parseDouble(parts[idx].trim());
			return Double.isFinite(d) ? d : 0;
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	public static void sortGifts(List<Gift> gifts, int order) {
		Collections.sort(gifts, new Comparator<Gift>() {
			@Override
			public int compare(Gift g1, Gift g2) {
				int x = (int) (((g2.getChance() - g1.getChance()) * 100000) / 100);
				int y = (int) (((g1.getChance() - g2.getChance()) * 100000) / 100);
				int z = g1.getItemName().compareTo(g2.getItemName());
				double d1 = parseAmountPart(g1.getAmount(), 0);
				double d2 = parseAmountPart(g2.getAmount(), 0);
				int w = (int) (((d1 - d2) * 100000) / 100);

				if (w == 0) {
					int l1 = amountParts(g1.getAmount());
					int l2 = amountParts(g2.getAmount());
					if (l1 != l2)
						w = l1 - l2;
					else {
						d1 = l1 > 1 ? parseAmountPart(g1.getAmount(), 1) : d1;
						d2 = l2 > 1 ? parseAmountPart(g2.getAmount(), 1) : d2;
						w = (int) (((d1 - d2) * 100000) / 100);
					}
				}

				switch (order) {
				case 1:
					return x;
				case 2:
					return y;
				case 3:
					return z;
				case 4:
					if (x == 0) {
						if (z == 0)
							return w;
						return z;
					}
					return x;
				case 5:
					if (y == 0) {
						if (z == 0)
							return w;
						return z;
					}
					return y;
				default:
					return z;
				}
			}
		});
	}


}
