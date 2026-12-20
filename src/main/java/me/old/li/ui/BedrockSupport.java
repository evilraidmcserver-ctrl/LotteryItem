package me.old.li.ui;

import java.lang.reflect.Method;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import me.old.li.LotteryItem;
import me.old.li.Utilss.SelectableLotteryExecuter;

/**
 * 基岩版偵測與表單入口。
 * 全部用反射呼叫 Floodgate / BedrockForms：伺服器沒裝 floodgate 時
 * 不會載入 Cumulus 相關類別，Java 版 GUI 照常運作。
 */
public final class BedrockSupport {

	private BedrockSupport() {
	}

	public static boolean isBedrock(Player p) {
		if (p == null || Bukkit.getPluginManager().getPlugin("floodgate") == null)
			return false;
		try {
			Class<?> apiClass = Class.forName("org.geysermc.floodgate.api.FloodgateApi");
			Object api = apiClass.getMethod("getInstance").invoke(null);
			if (api == null)
				return false;
			Object result = apiClass.getMethod("isFloodgatePlayer", java.util.UUID.class)
					.invoke(api, p.getUniqueId());
			return Boolean.TRUE.equals(result);
		} catch (Throwable ignored) {
			return false;
		}
	}

	private static boolean dispatch(String method, Player p, Object... extra) {
		if (!isBedrock(p))
			return false;
		try {
			Class<?> forms = Class.forName("me.old.li.ui.BedrockForms");
			Class<?>[] types = new Class<?>[extra.length + 1];
			types[0] = Player.class;
			Object[] args = new Object[extra.length + 1];
			args[0] = p;
			for (int i = 0; i < extra.length; i++) {
				types[i + 1] = extra[i].getClass();
				args[i + 1] = extra[i];
			}
			Method m = forms.getMethod(method, types);
			m.invoke(null, args);
			return true;
		} catch (Throwable t) {
			Bukkit.getLogger().warning("[LotteryItem] 基岩版表單開啟失敗，改用 Java GUI: " + t);
			return false;
		}
	}

	/** /li manager：基岩版開管理表單，成功回 true。 */
	public static boolean openManager(Player p) {
		return dispatch("showManager", p);
	}

	/** /li edit、/li create：基岩版開編輯表單，成功回 true。 */
	public static boolean openEdit(Player p, LotteryItem li) {
		return dispatch("showEdit", p, li);
	}

	/** 可選獎品抽獎：基岩版開選獎表單，成功回 true。 */
	public static boolean openSelectGift(Player p, LotteryItem li, SelectableLotteryExecuter sle) {
		return dispatch("showSelectGift", p, li, sle);
	}
}
