package me.old.li;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import me.old.li.Utilss.LIApi;
import me.old.li.Utilss.LotteryExecuter;
import me.old.li.Utilss.SelectableLotteryExecuter;
import me.old.li.Utilss.Utils;
import me.old.li.files.Saves;
import me.old.li.ui.Page;

public class ServerEvent implements Listener {

	@EventHandler(priority = EventPriority.HIGH)
	public void onLotteryItemInteract(PlayerInteractEvent e) {
		// 已被其他插件取消（保護區等）就不觸發抽獎
		if (e.isCancelled() || e.useItemInHand() == org.bukkit.event.Event.Result.DENY)
			return;
		// Check is main hand
		if (e.getHand() != EquipmentSlot.HAND)
			return;
		// Check is right click item
		if (!e.getAction().toString().toLowerCase().startsWith("right"))
			return;
		Player p = e.getPlayer();
		ItemStack oriItem = e.getItem();
		// Check item not null
		if (Utils.isNullableItem(oriItem))
			return;
		ItemStack handItem = oriItem.clone();
		handItem.setAmount(1);
		// Check item is a lottery item
		if (!LIApi.isLotteryItem(handItem))
			return;
		e.setCancelled(true);
		// 已有 GUI session 或可選獎品 pending session 時拒絕再觸發（防競態重複領獎）
		if (Main.getInstance().getInvManager().getPlayerSession(p) != null
				|| SelectableLotteryExecuter.hasPending(p))
			return;
		// Check if key lottery item not exsits
		String liKey = Utils.getLiKey(handItem);
		Object saved = liKey == null ? null : Saves.getConfig().get(liKey);
		if (!(saved instanceof LotteryItem)) {
			Utils.sendPluginMessage(p, Config.LOTTERYITEM_NOT_AVAILABLE);
			return;
		}
		LotteryItem li = (LotteryItem) saved;
		if (li.isSelectable()) {
			SelectableLotteryExecuter sle = new SelectableLotteryExecuter(p, li);
			sle.execute();
			return;
		}
		// 檢查是否蹲下全開（扣除由 executer 原子處理，失敗即停止）
		int openCount = 1;
		if (p.isSneaking() && Config.SETTINGS_BATCH_OPEN)
			openCount = Math.min(oriItem.getAmount(), 64);
		for (int i = 1; i <= openCount; i++) {
			LotteryExecuter le = new LotteryExecuter(p, li);
			if (!le.execute())
				break;
		}
	}

	@EventHandler
	public void onCommandPro(PlayerCommandPreprocessEvent e) {
		if (e.isCancelled())
			return;
		Player p = e.getPlayer();

		Page page = Main.getInstance().getInvManager().getPlayerSession(p);
		if (page != null && page.isInputing()) {
			Utils.sendPluginMessage(p, Config.MESSAGE_INPUT_BLOCKING);
			e.setCancelled(true);
		}
	}
}
