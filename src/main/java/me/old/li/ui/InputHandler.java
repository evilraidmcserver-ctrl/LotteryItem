package me.old.li.ui;

import java.util.List;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;

import me.old.li.Config;
import me.old.li.InputType;
import me.old.li.LotteryItem;
import me.old.li.Main;
import me.old.li.ServerLotteryItems;
import me.old.li.Utilss.Utils;

public abstract class InputHandler {

	private Player p;
	private Page page;
	private InputType inputType;
	private int runTime;

	public InputHandler(Player p, Page page, InputType inputType) {
		this.p = p;
		this.page = page;
		this.inputType = inputType;
		this.runTime = Config.SETTINGS_INPUT_TIME;
	}

	public InputHandler enable() {
		page.it = new InputTask(page, new InputListener(), runTime);
		page.it.runTaskTimer(Main.getInstance(), 0L, 20L);
		Utils.sendPluginMessage(p, Config.MESSAGE_INPUT_NOTICE.replace("{seconds}", String.valueOf(runTime)));
		return this;
	}

	abstract boolean setValue(String msg);

	class InputListener implements Listener {
		@EventHandler
		void inputing(AsyncPlayerChatEvent e) {
			Player player = e.getPlayer();
			if (!player.equals(p))
				return;

			e.setCancelled(true);
			String message = e.getMessage();
			// 聊天事件是非同步的；所有背包/GUI/設定操作改到主執行緒，避免競態
			Bukkit.getScheduler().runTask(Main.getInstance(), () -> process(player, message));
		}

		private void process(Player player, String message) {
			// session 已失效（逾時/關閉/被新頁面取代）就忽略舊輸入
			if (!page.inputing || Main.getInstance().getInvManager().getPlayerSession(player) != page)
				return;
			if (page.requiredPermission != null && !player.hasPermission(page.requiredPermission)) {
				Utils.sendPluginMessage(player, Config.MESSAGE_NO_PERMISSION);
				page.it.shutDownWithoutOpenPage();
				Main.getInstance().getInvManager().setPlayerSession(player, null);
				return;
			}

			if (message.equalsIgnoreCase("cancel")) {
				Utils.sendPluginMessage(player, Config.MESSAGE_INPUT_CANCEL);
				page.it.shutDown();
				return;
			}

			if (!message.matches(inputType.getReg())) {
				Utils.sendPluginMessage(player, Config.MESSAGE_INPUT_WRONG);
				return;
			}

			boolean accepted;
			try {
				accepted = setValue(message);
			} catch (RuntimeException ex) {
				// 超大數字等解析例外：視為輸入錯誤，不讓例外中斷流程
				Utils.sendPluginMessage(player, Config.MESSAGE_INPUT_WRONG);
				return;
			}
			if (!accepted)
				return;

			if (page instanceof ManagerPage) {
				// manager 新增抽獎物：送出時重驗 create 權限
				if (!player.hasPermission("lotteryitem.commands.create")) {
					Utils.sendPluginMessage(player, Config.MESSAGE_NO_PERMISSION);
					page.it.shutDown();
					return;
				}
				page.it.shutDownWithoutOpenPage();

				ServerLotteryItems sli = Main.getInstance().getServerLotteryItems();
				List<LotteryItem> liList = sli.getLotteryItems();
				liList.add(new LotteryItem(message));

				LotteryItem li = sli.getLotteryItem(message);

				EditLIPage editPage = new EditLIPage(Config.GUI_CREATE_TITLE, 6, li);
				editPage.setRequiredPermission("lotteryitem.commands.create");
				page.openNextPage(editPage, player);
				return;
			}

			page.it.shutDown();
		}
	}

}
