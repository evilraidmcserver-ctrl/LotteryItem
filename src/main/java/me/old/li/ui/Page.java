package me.old.li.ui;

import java.util.HashMap;
import java.util.UUID;
import java.util.List;
import java.util.Map;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import me.old.li.Config;
import me.old.li.InputType;
import me.old.li.LotteryItem;
import me.old.li.Main;

public class Page {

	protected Player p;

	protected String title;
	protected int size;
	protected Map<Integer, Button> buttons;

	protected boolean goNextPage;
	protected Page previousPage;

	protected InputTask it;
	protected boolean inputing;

	protected Inventory inv;

	protected LotteryItem lotteryItem;

	protected boolean realClose;
	protected boolean allCancel;

	/** 本次開啟的一次性 session id，與 inventory 實例一起核對點擊/關閉事件。 */
	protected UUID sessionId;
	/** 開啟此頁面所需的權限（null = 不檢查）；點擊時重驗，權限被撤銷立即失效。 */
	protected String requiredPermission;

	public Page(String title, int size) {
		this.previousPage = null;
		this.goNextPage = false;
		this.realClose = true;
		this.inputing = false;
		this.allCancel = false;
		this.buttons = new HashMap<>();

		inv = Bukkit.createInventory(null, this.size = size * 9, this.title = title);
	}

	protected void init() {
		this.buttons.forEach((k, v) -> {
			if (v.getDisplayItem() != null)
				this.inv.setItem(k, v.getDisplayItem());
		});
	}

	public void open() {
		if (p != null && p.isOnline())
			p.openInventory(inv);
	}

	public void open(Player p) {
		this.p = p;
		this.sessionId = UUID.randomUUID();
		final UUID sid = this.sessionId;
		Main.getInstance().getInvManager().setPlayerSession(p, this);
		this.init();
		// 延遲開啟時核對 session 仍是本次開啟，避免舊的排程蓋掉新 GUI（競態）
		Bukkit.getScheduler().runTask(Main.getInstance(), () -> {
			if (sid.equals(this.sessionId)
					&& Main.getInstance().getInvManager().getPlayerSession(p) == this)
				this.open();
		});
	}

	public void openWithoudInit() {
		this.sessionId = UUID.randomUUID();
		final UUID sid = this.sessionId;
		Main.getInstance().getInvManager().setPlayerSession(p, this);
		Bukkit.getScheduler().runTask(Main.getInstance(), () -> {
			if (sid.equals(this.sessionId)
					&& Main.getInstance().getInvManager().getPlayerSession(p) == this)
				this.open();
		});
	}

	public UUID getSessionId() {
		return sessionId;
	}

	public Inventory getInventory() {
		return inv;
	}

	public void setRequiredPermission(String requiredPermission) {
		this.requiredPermission = requiredPermission;
	}

	public String getRequiredPermission() {
		return requiredPermission;
	}

	/** 事件的 top inventory 必須是本 session 的 inventory 實例，且 session 仍為目前 session。 */
	public boolean isSessionFor(Player player, Inventory top) {
		return player != null && player.equals(this.p) && top != null && top == this.inv
				&& Main.getInstance().getInvManager().getPlayerSession(player) == this;
	}

	public void openNextPage(Page page, Player p) {
		this.goNextPage = true;
		this.realClose = false;
		page.previousPage = this;
		if (page.requiredPermission == null)
			page.requiredPermission = this.requiredPermission;
		p.closeInventory();
		page.open(p);
	}

	public void openPrevioudPage(Player p) {
		if (this.previousPage == null) {
			if (Main.getInstance().getInvManager().getPlayerSession(p) == this)
				Main.getInstance().getInvManager().setPlayerSession(p, null);
			return;
		}
		this.previousPage.goNextPage = false;
		this.previousPage.realClose = true;
		this.previousPage.open(p);
	}

	public void setLotteryItem(LotteryItem li) {
		this.lotteryItem = li;
	}

	public LotteryItem getLotteryItem() {
		return lotteryItem;
	}

	public boolean isInputing() {
		return this.inputing;
	}

	public void refreshPage() {
		this.buttons.values().forEach(btn -> btn.refresh());
	}

	public void onClose(InventoryCloseEvent e) {
		// 只清掉自己的 session，避免舊頁面的 close 事件清掉新頁面 session
		if (Main.getInstance().getInvManager().getPlayerSession(this.p) == this)
			Main.getInstance().getInvManager().setPlayerSession(this.p, null);
	}

	abstract class Button {

		private int slot;
		protected ItemStack display;

		public Button(int slot) {
			this.slot = slot;
			buttons.put(slot, this);
		}

		public Button(int slot, boolean inputButton) {
			this.slot = slot;
		}

		public ItemStack getDisplayItem() {
			return display == null ? null : display.clone();
		}

		public int getSlot() {
			return slot;
		}

		public void refresh() {
			this.setDisplayItem();
			if (slot >= 0 && slot < inv.getSize())
				inv.setItem(slot, display);
		}

		public void inputButton() {
			buttons.put(this.slot, this);
		}

		protected abstract void execute(Player p, InventoryClickEvent e);

		protected abstract void setDisplayItem();
	}

	enum Selects {
		ITEM() {

			@Override
			Material getMaterial() {
				return Material.CHEST_MINECART;
			}

			@Override
			List<String> getConsoPrizeLore() {
				return Config.BUTTON_SET_CONSOPRIZE_LORE;
			}

			@Override
			List<String> getKeyLore() {
				return Config.BUTTON_SET_KEY_LORE;
			}

			@Override
			List<String> getGiftLore() {
				return Config.BUTTON_SET_GIFT_TYPE_LORE;
			}

			@Override
			InputType getInputType() {
				return InputType.INTEGER_AMOUNT;
			}

		},
		MONEY {

			@Override
			Material getMaterial() {
				return Material.GOLD_INGOT;
			}

			@Override
			List<String> getConsoPrizeLore() {
				return Config.BUTTON_SET_CONSOPRIZE_LORE2;
			}

			@Override
			List<String> getKeyLore() {
				return Config.BUTTON_SET_KEY_LORE2;
			}

			@Override
			List<String> getGiftLore() {
				return Config.BUTTON_SET_GIFT_TYPE_LORE2;
			}

			@Override
			InputType getInputType() {
				return InputType.DOUBLE_AMOUNT;
			}

		};

		private static Selects[] vals = values();

		public Selects next() {
			return vals[(this.ordinal() + 1) % vals.length];
		}

		abstract Material getMaterial();

		abstract List<String> getConsoPrizeLore();

		abstract List<String> getKeyLore();

		abstract List<String> getGiftLore();

		abstract InputType getInputType();

	}

}
