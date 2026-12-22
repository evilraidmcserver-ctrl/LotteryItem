package me.old.li.optionObjects;

import java.util.Map;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import me.old.li.Config;
import me.old.li.Utilss.Hooker;
import me.old.li.Utilss.ItemBuilder;
import me.old.li.Utilss.Utils;

public class OptionObject implements Cloneable {

	protected ItemStack receiveItem;
	protected Money receiveMoney;

	public OptionObject() {
		resetObjects();
	}

	@Override
	public boolean equals(Object o) {
		if (!(o instanceof OptionObject))
			return false;
		OptionObject oo = (OptionObject) o;
		return this.toString().equals(oo.toString());
	}

	public Object getRecive() {
		if (this.receiveItem != null)
			return this.receiveItem.clone();
		if (this.receiveMoney != null)
			return this.receiveMoney;
		return null;
	}

	public void setReciveItem(ItemStack is) {
		this.receiveItem = Utils.isNullableItem(is) ? null : is.clone();
		this.receiveMoney = null;
	}

	public void setReciveMoney(Money money) {
		this.receiveMoney = money;
		this.receiveItem = null;
	}

	public void resetObjects() {
		this.receiveItem = null;
		this.receiveMoney = null;
	}

	public String getReciveName() {
		Object o = this.getRecive();
		if (o == null)
			return null;
		if (o instanceof ItemStack)
			return Config.TYPE_ITEM_NAME;
		else if (o instanceof Money)
			return Config.TYPE_MONEY_NAME;
		return null;
	}

	public String getDisplay() {
		if (this.receiveItem != null) {
			String name = Utils.getItemName(this.receiveItem);
			int amount = this.receiveItem.getAmount();
			return Config.ITEM_DISPLAY.replace("{item_name}", name).replace("{amount}", String.valueOf(amount));
		}
		if (this.receiveMoney != null) {
			String name = Config.MONEY_DISPLAY.replace("{item_name}", Config.TYPE_MONEY_NAME);
			double amount = this.receiveMoney.getValue();
			return name.replace("{amount}", String.valueOf(amount));
		}
		return null;
	}

	public String getTypeDisplay() {
		if (this.receiveItem != null) {
			String name = Utils.getItemName(this.receiveItem);
			return name;
		}
		if (this.receiveMoney != null) {
			return Config.TYPE_MONEY_NAME;
		}
		return null;
	}

	public ItemStack buildItem() {
		if (this.receiveItem != null) {
			return receiveItem.clone();
		}
		if (this.receiveMoney != null) {
			return new ItemBuilder(Material.GOLD_INGOT, this.getDisplay()).getItem();
		}
		return null;
	}

	public String getResultAmount() {
		if (this.receiveItem != null) {
			return String.valueOf(this.receiveItem.getAmount());
		}
		if (this.receiveMoney != null) {
			return String.valueOf(this.receiveMoney.getValue());
		}
		return null;
	}

	/** 給獎/扣除前驗證：物品數量或金額必須有限、正數且不超過上限。 */
	public boolean isValidOption() {
		if (this.receiveItem != null) {
			return !Utils.isNullableItem(this.receiveItem)
					&& Utils.isValidItemAmount(this.receiveItem.getAmount());
		}
		if (this.receiveMoney != null) {
			return Utils.isValidMoneyAmount(this.receiveMoney.getValue())
					&& Hooker.getEconomy() != null;
		}
		return false;
	}

	public void executeGive(Player p) {
		if (!isValidOption()) {
			Bukkit.getLogger().warning("[LotteryItem] 獎品設定不合法（數量/金額超出範圍），未給獎: " + this);
			return;
		}
		if (this.receiveItem != null) {
			// 用 clone 給獎，避免 addItem 變動設定物件本身的數量
			Map<Integer, ItemStack> map = p.getInventory().addItem(this.receiveItem.clone());
			if (map.size() > 0) {
				Utils.sendPluginMessage(p, Config.INVENTORY_FULL);
				for (ItemStack is : map.values())
					p.getWorld().dropItemNaturally(p.getLocation(), is);
			}
			return;
		}
		if (this.receiveMoney != null) {
			net.milkbowl.vault.economy.EconomyResponse resp = Hooker.getEconomy().depositPlayer(p,
					this.receiveMoney.getValue());
			if (resp == null || !resp.transactionSuccess())
				Bukkit.getLogger().warning("[LotteryItem] 金錢獎品入帳失敗: " + p.getName() + " " + this);
		}
	}

	public boolean hasContain(Player p) {
		if (!isValidOption())
			return false;
		if (this.receiveItem != null)
			return p.getInventory().containsAtLeast(this.receiveItem, this.receiveItem.getAmount());
		if (this.receiveMoney != null) {
			double balance = Hooker.getEconomy().getBalance(p);
			return Double.isFinite(balance) && balance >= this.receiveMoney.getValue();
		}
		return false;
	}

	/** 成功扣除才回傳 true；物品用 removeItem 剩餘量確認，金錢用 Vault 回應確認。 */
	public boolean executeRemove(Player p) {
		if (!hasContain(p))
			return false;
		if (this.receiveItem != null) {
			ItemStack need = this.receiveItem.clone();
			Map<Integer, ItemStack> leftover = p.getInventory().removeItem(need);
			if (leftover.isEmpty())
				return true;
			// 部分扣除：把已扣的部分退回，視為扣除失敗
			int left = 0;
			for (ItemStack is : leftover.values())
				left += is.getAmount();
			int removed = need.getAmount() - left;
			if (removed > 0) {
				ItemStack refund = need.clone();
				refund.setAmount(removed);
				giveOrDrop(p, refund);
			}
			return false;
		}
		if (this.receiveMoney != null) {
			net.milkbowl.vault.economy.EconomyResponse resp = Hooker.getEconomy().withdrawPlayer(p,
					this.receiveMoney.getValue());
			return resp != null && resp.transactionSuccess();
		}
		return false;
	}

	/** 退回 executeRemove 已扣除的鑰匙（兌換後續步驟失敗時用）。 */
	public void refundRemove(Player p) {
		if (this.receiveItem != null && Utils.isValidItemAmount(this.receiveItem.getAmount())) {
			giveOrDrop(p, this.receiveItem.clone());
			return;
		}
		if (this.receiveMoney != null && Utils.isValidMoneyAmount(this.receiveMoney.getValue())
				&& Hooker.getEconomy() != null) {
			Hooker.getEconomy().depositPlayer(p, this.receiveMoney.getValue());
		}
	}

	protected static void giveOrDrop(Player p, ItemStack item) {
		Map<Integer, ItemStack> map = p.getInventory().addItem(item);
		for (ItemStack is : map.values())
			p.getWorld().dropItemNaturally(p.getLocation(), is);
	}

	@Override
	public String toString() {
		StringBuilder sb = new StringBuilder();
		sb.append("item=");
		sb.append(receiveItem != null ? receiveItem.toString() : "null");
		sb.append(",money=");
		sb.append(receiveMoney != null ? receiveMoney.toString() : "null");

		return sb.toString();
	}

}
