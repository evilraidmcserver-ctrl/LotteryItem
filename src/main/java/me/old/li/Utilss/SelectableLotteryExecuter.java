package me.old.li.Utilss;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.bukkit.entity.Player;

import me.old.li.Config;
import me.old.li.LotteryItem;
import me.old.li.Main;
import me.old.li.optionObjects.Gift;
import me.old.li.optionObjects.OptionObject;
import me.old.li.ui.SelectGiftPage;

/**
 * 可選獎品抽獎：開啟 GUI 時註冊一次性 pending session（UUID token），
 * 兌換時原子消耗 token 並重驗 session、抽獎物 PDC 扣除、鑰匙扣除、冷卻與期限。
 * 已有 pending session 的玩家不可再次觸發；token 逾時或已用過一律拒絕給獎。
 */
public class SelectableLotteryExecuter extends LotteryExecuter {

	private static final long PENDING_TIMEOUT_MS = 120_000L;
	private static final Map<UUID, SelectableLotteryExecuter> PENDING = new ConcurrentHashMap<>();

	private final UUID token = UUID.randomUUID();
	private final long createdAt = System.currentTimeMillis();

	public SelectableLotteryExecuter(Player p, LotteryItem li) {
		super(p, li);
	}

	public UUID getToken() {
		return token;
	}

	private boolean isExpired() {
		return System.currentTimeMillis() - createdAt > PENDING_TIMEOUT_MS;
	}

	public static boolean hasPending(Player p) {
		SelectableLotteryExecuter pending = PENDING.get(p.getUniqueId());
		if (pending == null)
			return false;
		if (pending.isExpired()) {
			PENDING.remove(p.getUniqueId(), pending);
			return false;
		}
		return true;
	}

	public static void clearPending(Player p) {
		PENDING.remove(p.getUniqueId());
	}

	/** 關閉 GUI 未兌換時取消 pending（token 不符則不動）。 */
	public void cancelPending(UUID token) {
		if (this.token.equals(token))
			PENDING.remove(p.getUniqueId(), this);
	}

	@Override
	public boolean execute() {
		if (consumed)
			return false;
		// 已有 pending session 或 GUI session 時拒絕再觸發
		if (hasPending(p))
			return false;
		if (Main.getInstance().getInvManager().getPlayerSession(p) != null)
			return false;
		if (!refreshFromConfig())
			return false;
		if (!li.isSelectable())
			return false;
		if (li.getGifts().isEmpty()) {
			Utils.sendPluginMessage(p, Config.LOTTERYITEM_NOT_AVAILABLE);
			return false;
		}
		for (Gift g : li.getGifts()) {
			if (g == null || !g.isAmountConfigValid() || g.buildItem() == null) {
				Utils.sendPluginMessage(p, Config.LOTTERYITEM_NOT_AVAILABLE);
				return false;
			}
		}
		if (checkFirst())
			return false;
		// 原子註冊 pending；同時已有別人註冊（競態）則拒絕
		if (PENDING.putIfAbsent(p.getUniqueId(), this) != null)
			return false;
		try {
			int size = Math.min(6, ((li.getGifts().size() - 1) / 9) + 1);
			SelectGiftPage sgp = new SelectGiftPage(Config.GUI_SELECTABLE_GIFT_TITLE, size, li, this, token);
			sgp.open(p);
			return true;
		} catch (Throwable t) {
			PENDING.remove(p.getUniqueId(), this);
			throw t;
		}
	}

	/**
	 * 兌換選定的獎品。先原子消耗一次性 token（重複點擊只會成功一次），
	 * 再重載設定核對獎品未被竄改，最後走 redeem 原子扣除與給獎。
	 */
	public boolean redeemSelected(int index, Gift expected, UUID token) {
		if (!this.token.equals(token))
			return false;
		if (!PENDING.remove(p.getUniqueId(), this))
			return false; // token 已用過或已被取消
		if (isExpired() || consumed)
			return false;
		if (p == null || !p.isOnline())
			return false;
		if (!refreshFromConfig())
			return false;
		if (!li.isSelectable())
			return false;
		List<Gift> gifts = li.getGifts();
		if (index < 0 || index >= gifts.size())
			return false;
		Gift current = gifts.get(index);
		// 設定在開啟期間被改過（獎品內容不同）則拒絕，避免領到非展示的獎品
		if (expected != null && !current.toString().equals(expected.toString())) {
			Utils.sendPluginMessage(p, Config.LOTTERYITEM_NOT_AVAILABLE);
			return false;
		}
		Gift drawn;
		try {
			drawn = current.draw();
		} catch (Throwable t) {
			Utils.sendPluginMessage(p, Config.LOTTERYITEM_NOT_AVAILABLE);
			return false;
		}
		List<OptionObject> prizes = new ArrayList<>();
		prizes.add(drawn);
		return redeem(prizes);
	}

}
