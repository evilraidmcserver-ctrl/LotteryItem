package me.old.li.Utilss;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 冷卻紀錄：以到期時間（epoch millis）儲存，不再用非同步任務遞減，
 * 避免 HashMap 競態與 getCountDown 在移除後 NPE。
 * tryClaim 為原子操作：冷卻中回傳 false，否則設定冷卻並回傳 true。
 */
public class LICds {

	private final Map<String, Long> expiryById = new ConcurrentHashMap<>();

	public boolean hasLotteryItem(String key) {
		Long expiry = expiryById.get(key);
		if (expiry == null)
			return false;
		if (System.currentTimeMillis() >= expiry) {
			expiryById.remove(key, expiry);
			return false;
		}
		return true;
	}

	/** 原子搶占冷卻：已在冷卻中回傳 false 且不更動；成功設定回傳 true。 */
	public synchronized boolean tryClaim(String id, int cdsSeconds) {
		if (cdsSeconds <= 0 || cdsSeconds > Utils.MAX_COOLDOWN_SECONDS)
			return false;
		if (hasLotteryItem(id))
			return false;
		expiryById.put(id, System.currentTimeMillis() + cdsSeconds * 1000L);
		return true;
	}

	public void addLotteryItem(String id, int cds) {
		if (cds <= 0 || cds > Utils.MAX_COOLDOWN_SECONDS)
			return;
		expiryById.put(id, System.currentTimeMillis() + cds * 1000L);
	}

	public int getCountDown(String key) {
		Long expiry = expiryById.get(key);
		if (expiry == null)
			return 0;
		long remainMs = expiry - System.currentTimeMillis();
		if (remainMs <= 0) {
			expiryById.remove(key, expiry);
			return 0;
		}
		return (int) Math.ceil(remainMs / 1000.0);
	}

	public void removeLotteryItem(String key) {
		expiryById.remove(key);
	}

}
