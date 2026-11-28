package com.shirizhongyan.reverbs;

/**
 * 回响数据模型。
 * 每个回响拥有：ID、名称、类型（瞬时/持续）、基础理智消耗、每秒理智消耗、描述、冷却（仅瞬时回响，tick）。
 */
public class Reverb {
	public enum Type {
		INSTANT,   // 瞬时回响：O 键一次性触发，只扣基础理智
		SUSTAINED  // 持续回响：O 键切换开/关，开启后每秒扣理智
	}

	public final String id;
	public final String name;
	public final Type type;
	public final int baseCost;      // 触发/开启时扣除的基础理智
	public final int perSecondCost; // 每秒消耗（仅持续回响）
	public final int cooldownTicks; // 冷却时长（tick，仅瞬时回响；0=无冷却）
	public final String description;

	public Reverb(String id, String name, Type type, int baseCost, int perSecondCost, String description) {
		this(id, name, type, baseCost, perSecondCost, 0, description);
	}

	public Reverb(String id, String name, Type type, int baseCost, int perSecondCost, int cooldownTicks, String description) {
		this.id = id;
		this.name = name;
		this.type = type;
		this.baseCost = baseCost;
		this.perSecondCost = perSecondCost;
		this.cooldownTicks = cooldownTicks;
		this.description = description;
	}
}
