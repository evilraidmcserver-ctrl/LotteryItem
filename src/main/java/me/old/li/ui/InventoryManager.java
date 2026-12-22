package me.old.li.ui;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.plugin.PluginManager;

import me.old.li.Config;
import me.old.li.Main;
import me.old.li.Utilss.Utils;

/**
 * GUI session 管理：session 以玩家 UUID 對應 Page，Page 綁定 inventory 實例
 * 與一次性 session UUID。點擊/拖曳/關閉都核對 top inventory 是該 session 的
 * inventory 實例才處理，避免競態下拿走展示物或用舊 session 觸發按鈕。
 */
public class InventoryManager {

	private final Main plugin;
	private final PluginManager manager;

	private final Map<UUID, Page> playerSession;

	public InventoryManager(Main plugin) {
		this.plugin = plugin;
		this.manager = Bukkit.getPluginManager();
		this.playerSession = new ConcurrentHashMap<>();
	}

	public void enable() {
		manager.registerEvents(new invListener(), plugin);
	}

	public Page getPlayerSession(Player p) {
		return p == null ? null : playerSession.get(p.getUniqueId());
	}

	public void setPlayerSession(Player p, Page page) {
		if (p == null)
			return;
		if (page == null)
			this.playerSession.remove(p.getUniqueId());
		else
			this.playerSession.put(p.getUniqueId(), page);
	}

	class invListener implements Listener {

		@EventHandler(priority = EventPriority.NORMAL)
		void onClick(InventoryClickEvent e) {
			if (!(e.getWhoClicked() instanceof Player))
				return;
			Player p = (Player) e.getWhoClicked();
			Page page = playerSession.get(p.getUniqueId());
			if (page == null)
				return;
			// 已被其他插件取消的事件不觸發按鈕（下方仍會鎖定取消保護展示物）
			boolean alreadyCancelled = e.isCancelled();

			Inventory top = e.getView().getTopInventory();
			boolean sessionInventory = page.isSessionFor(p, top);

			if (!sessionInventory) {
				// 不是本 session 的 inventory：不觸發任何按鈕。
				// 輸入模式中（GUI 已關閉等聊天輸入）鎖定點擊，避免競態操作。
				if (page.inputing)
					e.setCancelled(true);
				return;
			}

			// 本 session 的 GUI：top inventory 全面鎖定，展示物不可拿/放/交換
			int rawSlot = e.getRawSlot();
			boolean topClick = rawSlot >= 0 && rawSlot < top.getSize();
			if (topClick || page.allCancel)
				e.setCancelled(true);
			// 從背包 shift-click 或雙擊收集都可能把物品移入/移出 GUI，一律取消
			if (e.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY
					|| e.getAction() == InventoryAction.COLLECT_TO_CURSOR)
				e.setCancelled(true);

			if (!topClick)
				return;
			// 權限重驗：開啟後權限被撤銷就關閉並清除 session
			if (page.requiredPermission != null && !p.hasPermission(page.requiredPermission)) {
				e.setCancelled(true);
				playerSession.remove(p.getUniqueId(), page);
				p.closeInventory();
				Utils.sendPluginMessage(p, Config.MESSAGE_NO_PERMISSION);
				return;
			}
			if (alreadyCancelled)
				return;
			Page.Button button = page.buttons.get(rawSlot);
			if (button != null) {
				e.setCancelled(true);
				button.execute(p, e);
			}
		}

		/** HIGH 階段再次鎖定，防止其他插件在 NORMAL 之後解除取消拿走展示物。 */
		@EventHandler(priority = EventPriority.HIGH)
		void onClickLock(InventoryClickEvent e) {
			if (!(e.getWhoClicked() instanceof Player))
				return;
			Player p = (Player) e.getWhoClicked();
			Page page = playerSession.get(p.getUniqueId());
			if (page == null)
				return;
			Inventory top = e.getView().getTopInventory();
			if (!page.isSessionFor(p, top)) {
				if (page.inputing)
					e.setCancelled(true);
				return;
			}
			int rawSlot = e.getRawSlot();
			if ((rawSlot >= 0 && rawSlot < top.getSize()) || page.allCancel
					|| e.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY
					|| e.getAction() == InventoryAction.COLLECT_TO_CURSOR)
				e.setCancelled(true);
		}

		@EventHandler(priority = EventPriority.HIGH)
		void onDrag(InventoryDragEvent e) {
			if (!(e.getWhoClicked() instanceof Player))
				return;
			Player p = (Player) e.getWhoClicked();
			Page page = playerSession.get(p.getUniqueId());
			if (page == null)
				return;
			Inventory top = e.getView().getTopInventory();
			if (!page.isSessionFor(p, top)) {
				if (page.inputing)
					e.setCancelled(true);
				return;
			}
			// 拖曳只要碰到 top inventory（或 allCancel 頁面）就取消，防止拖入/拖出展示物
			if (page.allCancel) {
				e.setCancelled(true);
				return;
			}
			for (int rawSlot : e.getRawSlots()) {
				if (rawSlot >= 0 && rawSlot < top.getSize()) {
					e.setCancelled(true);
					return;
				}
			}
		}

		@EventHandler(priority = EventPriority.HIGH)
		void onClose(InventoryCloseEvent e) {
			if (!(e.getPlayer() instanceof Player))
				return;
			Player p = (Player) e.getPlayer();
			Page page = playerSession.get(p.getUniqueId());
			if (page == null)
				return;
			// 只處理本 session inventory 的關閉；舊頁面的 close 事件不影響新 session
			if (e.getInventory() != page.inv)
				return;
			if (page.inputing)
				return;
			page.onClose(e);
		}

		@EventHandler
		void onQuit(PlayerQuitEvent e) {
			Player p = e.getPlayer();
			Page page = playerSession.remove(p.getUniqueId());
			if (page != null && page.it != null)
				page.it.shutDownWithoutOpenPage();
			me.old.li.Utilss.SelectableLotteryExecuter.clearPending(p);
		}
	}

}
