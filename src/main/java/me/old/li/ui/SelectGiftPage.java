package me.old.li.ui;

import java.util.List;
import java.util.UUID;

import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.ItemStack;

import me.old.li.LotteryItem;
import me.old.li.Utilss.ItemBuilder;
import me.old.li.Utilss.SelectableLotteryExecuter;
import me.old.li.optionObjects.Gift;

public class SelectGiftPage extends Page {

	private final SelectableLotteryExecuter sle;
	private final UUID token;

	public SelectGiftPage(String title, int size, LotteryItem li, SelectableLotteryExecuter sle, UUID token) {
		super(title, size);
		this.lotteryItem = li;
		this.sle = sle;
		this.token = token;
		this.allCancel = true;
	}

	@Override
	public void init() {
		List<Gift> gifts = lotteryItem.getGifts();
		int limit = Math.min(gifts.size(), this.inv.getSize());
		for (int i = 0; i < limit; i++) {
			final Gift gift = gifts.get(i);
			new Button(i) {

				@Override
				protected void execute(Player p, InventoryClickEvent e) {
					e.setCancelled(true);
					// 原子兌換：重驗 session token、抽獎物/鑰匙扣除、冷卻與期限，任一失敗不給獎
					sle.redeemSelected(this.getSlot(), gift, token);
					p.closeInventory();
				}

				@Override
				protected void setDisplayItem() {
					ItemStack built = gift.buildItem();
					ItemBuilder ib = new ItemBuilder(
							built == null ? new ItemStack(org.bukkit.Material.BARRIER) : built);
					if (!gift.isSingleAmount())
						ib.setName(gift.getDisplayName());
					ItemStack dis = ib.getItem();
					this.display = dis;
				}

			};
		}

		this.buttons.forEach((k, v) -> v.refresh());
	}

	@Override
	public void onClose(InventoryCloseEvent e) {
		// 未兌換就關閉：取消 pending session，避免之後用舊 session 領獎
		sle.cancelPending(token);
		super.onClose(e);
	}

}
